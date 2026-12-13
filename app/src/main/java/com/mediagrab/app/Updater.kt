package com.mediagrab.app

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.IntentCompat
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.net.toUri
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class Release(val version: String, val notes: String, val apkUrl: String, val apkName: String, val shaUrl: String)

class UpdateException(message: String) : Exception(message)

/** Finds, checks and installs new versions from this project's GitHub releases. All calls block. */
class Updater(private val context: Context) {

    /** The latest release, or null when the installed version is already the newest. */
    fun check(): Release? {
        val json = JSONObject(read(LATEST))
        val version = json.getString("tag_name").removePrefix("v")
        if (!Versions.isNewer(version, BuildConfig.VERSION_NAME)) return null
        val assets = json.getJSONArray("assets")
        val files = (0 until assets.length()).map { assets.getJSONObject(it) }
            .associate { it.getString("name") to it.getString("browser_download_url") }
        val apk = files.keys.firstOrNull { it.endsWith(".apk") } ?: return null
        val sha = files["$apk.sha256"] ?: throw UpdateException("The release has no checksum file, so it was not used.")
        return Release(version, json.optString("body").trim(), files.getValue(apk), apk, sha)
    }

    /** Downloads the APK and returns it only if its checksum, app id, version and signature are all right. */
    fun download(release: Release, onProgress: (done: Long, total: Long) -> Unit): File {
        val expected = Versions.parseSha256(read(release.shaUrl))
            ?: throw UpdateException("The checksum file is not readable. The update was not installed.")
        val file = File(context.cacheDir, "update.apk")
        val digest = MessageDigest.getInstance("SHA-256")
        val conn = open(release.apkUrl)
        try {
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buffer = ByteArray(128 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        done += n
                        onProgress(done, total)
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        try {
            if (digest.digest().toHex() != expected) {
                throw UpdateException("The downloaded file does not match its checksum. The update was not installed.")
            }
            checkPackage(file)
        } catch (e: UpdateException) {
            file.delete()
            throw e
        }
        return file
    }

    private fun checkPackage(file: File) {
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val new = pm.getPackageArchiveInfo(file.path, flags) ?: throw UpdateException("The update file is damaged.")
        val mine = pm.getPackageInfo(context.packageName, flags)
        if (new.packageName != mine.packageName) throw UpdateException("The update is for a different app.")
        if (PackageInfoCompat.getLongVersionCode(new) <= PackageInfoCompat.getLongVersionCode(mine)) {
            throw UpdateException("The update is not newer than this version.")
        }
        val certs = certificates(new)
        if (certs.isEmpty() || certs != certificates(mine)) {
            throw UpdateException("The update is not signed with this app's key. It was not installed.")
        }
    }

    private fun certificates(info: PackageInfo): Set<String> =
        info.signingInfo?.apkContentsSigners.orEmpty()
            .map { MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).toHex() }.toSet()

    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun openInstallPermission() = context.startActivity(
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )

    /** Hands the checked APK to Android, which then asks the user to confirm. */
    fun install(file: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        params.setSize(file.length())
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("base.apk", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out, 128 * 1024) }
                session.fsync(out)
            }
            // Mutable, because Android adds the result and the confirmation screen to this intent.
            val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val intent = Intent(context, InstallReceiver::class.java)
            val pending = PendingIntent.getBroadcast(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or mutable)
            session.commit(pending.intentSender)
        }
        file.delete()
    }

    private fun open(url: String): HttpURLConnection {
        if (Uri.parse(url).scheme != "https") throw UpdateException("The update address is not secure.")
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        conn.setRequestProperty("User-Agent", "MediaGrab-Android")
        if (conn.responseCode != HttpURLConnection.HTTP_OK) {
            val code = conn.responseCode
            conn.disconnect()
            throw IOException("GitHub answered with HTTP $code")
        }
        return conn
    }

    private fun read(url: String): String {
        val conn = open(url)
        try {
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }

    companion object {
        const val REPO = "https://github.com/MogasaMokaka/mediagrab"
        private const val LATEST = "https://api.github.com/repos/MogasaMokaka/mediagrab/releases/latest"

        /** Message from Android after the confirmation screen, if the install did not go through. */
        val installMessage = MutableStateFlow<String?>(null)
    }
}

/** Receives the install status from Android and opens the confirmation screen. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION ->
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                    ?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            PackageInstaller.STATUS_SUCCESS -> Updater.installMessage.value = "Updated."
            PackageInstaller.STATUS_FAILURE_ABORTED -> Updater.installMessage.value = "The update was cancelled."
            else -> Updater.installMessage.value =
                "Android could not install the update: ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}"
        }
    }
}
