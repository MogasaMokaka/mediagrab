package com.mediagrab.app

import android.app.Application
import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class Screen { MAIN, SETTINGS, INSTAGRAM_LOGIN, ABOUT }

data class UiState(
    val screen: Screen = Screen.MAIN,
    val input: String = "",
    val busy: Boolean = false,
    val stage: String = "",
    val info: PostInfo? = null,
    val playlist: PlaylistFound? = null,
    val consent: ConsentReason? = null,
    val showProgress: Boolean = false,
    val fraction: Float? = null,
    val progressText: String = "",
    val error: String? = null,
    val success: String? = null,
    val log: List<String> = emptyList(),
    val maxQuality: MaxQuality = MaxQuality.P1080,
    val packages: List<EnginePackage> = emptyList(),
    val updating: Boolean = false,
    val updateText: String = "",
    val lastEngineCheck: Long = 0,
    val release: Release? = null,
    val appUpdating: Boolean = false,
    val appUpdateText: String = "",
    val instagramLoggedIn: Boolean = false,
    val instagramText: String = "",
)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val engine = Engine(app)
    private val settings = AppSettings(app)
    private val updater = Updater(app)
    private val _state = MutableStateFlow(
        UiState(
            maxQuality = settings.maxQuality, instagramLoggedIn = settings.instagramLoggedIn,
            lastEngineCheck = settings.lastEngineCheck,
        )
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        // Start Python in the background so the first Download press is fast.
        viewModelScope.launch {
            // Left behind if Android or the user stopped the app during a download.
            withContext(Dispatchers.IO) { File(app.cacheDir, "downloads").deleteRecursively() }
            try {
                val ms = engine.warmUp()
                log("Engine cold start: $ms ms")
                log("Versions: ${engine.versions()}")
            } catch (e: Exception) {
                log("Engine failed to start: ${e.stackTraceToString()}")
            }
            refreshPackages()
            dailyChecks()
        }
        viewModelScope.launch {
            Updater.installMessage.collect { text ->
                if (text != null) _state.update { it.copy(appUpdating = false, appUpdateText = text) }
            }
        }
    }

    /** Once a day, on Wi-Fi only: look for a new app version and update the engine. */
    private fun dailyChecks() {
        if (!isOnline(unmetered = true)) return
        val yesterday = System.currentTimeMillis() - DAY
        if (settings.lastAppCheck < yesterday) checkForUpdate(silent = true)
        if (settings.lastEngineCheck < yesterday) startEngineUpdate()
    }

    // --- app updates -----------------------------------------------------------------------------

    /** [silent] checks say nothing unless there is an update. */
    fun checkForUpdate(silent: Boolean = false) {
        if (_state.value.appUpdating) return
        if (!isOnline()) {
            if (!silent) _state.update { it.copy(appUpdateText = ErrorKind.NO_INTERNET.message) }
            return
        }
        _state.update { it.copy(appUpdating = true, appUpdateText = if (silent) "" else "Checking…") }
        viewModelScope.launch {
            val text = try {
                val release = withContext(Dispatchers.IO) { updater.check() }
                settings.lastAppCheck = System.currentTimeMillis()
                log("App update check: ${release?.version ?: "up to date"}")
                _state.update { it.copy(release = release) }
                if (release == null) "You have the newest version." else ""
            } catch (e: Exception) {
                log("App update check failed: $e")
                updateError(e)
            }
            _state.update { it.copy(appUpdating = false, appUpdateText = if (silent) "" else text) }
        }
    }

    fun installUpdate() {
        val release = _state.value.release ?: return
        if (_state.value.appUpdating || _state.value.busy) return
        if (!updater.canInstall()) {
            _state.update { it.copy(appUpdateText = "Allow MediaGrab to install apps, come back, and tap Update again.") }
            updater.openInstallPermission()
            return
        }
        if (!isOnline()) {
            _state.update { it.copy(appUpdateText = ErrorKind.NO_INTERNET.message) }
            return
        }
        Updater.installMessage.value = null
        _state.update { it.copy(appUpdating = true, appUpdateText = "Downloading the update…") }
        viewModelScope.launch {
            val text = try {
                withContext(Dispatchers.IO) {
                    val file = updater.download(release) { done, total ->
                        val size = if (total > 0) Formatters.percent(done.toFloat() / total) else Formatters.bytes(done)
                        _state.update { it.copy(appUpdateText = "Downloading the update… $size") }
                    }
                    log("Update ${release.version} passed the checksum and signature checks")
                    updater.install(file)
                }
                "Android will now ask you to confirm the update. Tap Update there."
            } catch (e: Exception) {
                log("App update failed: $e")
                updateError(e)
            }
            _state.update { it.copy(appUpdating = false, appUpdateText = text) }
        }
    }

    private fun updateError(e: Exception): String = when (e) {
        is UpdateException -> e.message.orEmpty()
        is java.io.IOException -> "Could not reach GitHub. Check your connection and try again."
        else -> "The update failed: ${e.message}"
    }

    fun onInputChange(text: String) = _state.update { it.copy(input = text) }

    fun open(screen: Screen) = _state.update { it.copy(screen = screen) }

    // --- settings --------------------------------------------------------------------------------

    fun setMaxQuality(value: MaxQuality) {
        settings.maxQuality = value
        _state.update { it.copy(maxQuality = value) }
    }

    private suspend fun refreshPackages() = try {
        val packages = engine.packages()
        _state.update { it.copy(packages = packages) }
    } catch (e: Exception) {
        log("Could not read engine versions: ${e.message}")
    }

    /** The "Update engine" button. Asks about gallery-dl first, unless the user already agreed. */
    fun updateEngine() {
        if (_state.value.busy || _state.value.updating) return
        if (settings.galleryConsent.mayDownload) startEngineUpdate()
        else _state.update { it.copy(consent = ConsentReason.UPDATE) }
    }

    fun acceptGalleryDl() {
        val reason = _state.value.consent ?: return
        settings.galleryConsent = GalleryConsent.ACCEPTED
        log("gallery-dl: the user agreed to the download")
        _state.update { it.copy(consent = null) }
        if (reason == ConsentReason.LINK) download() else startEngineUpdate()
    }

    fun cancelGalleryDl() {
        val reason = _state.value.consent ?: return
        settings.galleryConsent = settings.galleryConsent.cancelled(reason)
        log("gallery-dl: the user cancelled the download")
        _state.update { it.copy(consent = null) }
        if (reason == ConsentReason.LINK) download() // yt-dlp can still get the videos
    }

    fun removeGalleryDl() {
        if (_state.value.busy || _state.value.updating) return
        _state.update { it.copy(updating = true) }
        viewModelScope.launch {
            val text = try {
                settings.galleryConsent = GalleryConsent.NOT_ASKED
                engine.removeGalleryDl()
                "gallery-dl was removed. The app asks again before it downloads it."
            } catch (e: Exception) {
                "gallery-dl could not be removed: ${e.message}"
            }
            log(text)
            refreshPackages()
            _state.update { it.copy(updating = false, updateText = text) }
        }
    }

    private fun startEngineUpdate() {
        if (_state.value.busy || _state.value.updating) return
        _state.update { it.copy(updating = true, updateText = "Checking for updates…") }
        viewModelScope.launch {
            val text = try {
                runEngineUpdate(object : Callback() {
                    override fun onStage(text: String) = _state.update { it.copy(updateText = text) }
                }).entries.joinToString("\n") { "${it.key}: ${it.value}" }
            } catch (e: Exception) {
                "Update failed: ${e.message}"
            }
            refreshPackages()
            _state.update { it.copy(updating = false, updateText = text) }
        }
    }

    private suspend fun runEngineUpdate(callback: EngineCallback): Map<String, String> {
        val result = engine.update(callback, settings.galleryConsent)
        log("Engine update: $result")
        if (result.values.none { it.startsWith("not updated") }) {
            settings.lastEngineCheck = System.currentTimeMillis()
            _state.update { it.copy(lastEngineCheck = settings.lastEngineCheck) }
        }
        return result
    }

    /** After an engine error: true when a newer engine was installed, so trying again makes sense. */
    private suspend fun engineWasUpdated(): Boolean = try {
        _state.update { it.copy(stage = "Checking for a newer engine…") }
        runEngineUpdate(Callback()).values.any { it.startsWith("updated") }
    } catch (e: Exception) {
        log("Engine update failed: ${e.message}")
        false
    }

    /** Never log the cookies themselves. */
    fun saveInstagram(cookies: String, userAgent: String?) {
        settings.saveInstagram(cookies, userAgent)
        log("Instagram login saved")
        _state.update {
            it.copy(instagramLoggedIn = true, instagramText = "Logged in.", screen = Screen.SETTINGS, error = null)
        }
    }

    fun importCookies(uri: Uri) {
        viewModelScope.launch {
            val cookies = withContext(Dispatchers.IO) { readCookies(uri) }
            if (cookies != null) {
                saveInstagram(cookies, null)
            } else {
                _state.update { it.copy(instagramText = "No Instagram login found in that file.") }
            }
        }
    }

    private fun readCookies(uri: Uri): String? = try {
        getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(MAX_COOKIE_FILE)
            var size = 0
            while (size < buffer.size) {
                val n = input.read(buffer, size, buffer.size - size)
                if (n < 0) break
                size += n
            }
            InstagramCookies.fromFile(String(buffer, 0, size))
        }
    } catch (e: Exception) {
        log("Cookie file could not be read: ${e.javaClass.simpleName}")
        null
    }

    fun logOutInstagram() {
        settings.clearInstagram()
        clearWebViewCookies()
        _state.update { it.copy(instagramLoggedIn = false, instagramText = "Logged out on this phone.") }
    }

    // --- download --------------------------------------------------------------------------------

    private open inner class Callback : EngineCallback {
        override fun onLog(line: String) = log(line)
        override fun onStage(text: String) = _state.update { it.copy(stage = text) }
        override fun onProgress(index: Int, count: Int, fraction: Double, done: Long, total: Long, speed: Double) {}
        override fun onItem(json: String): Boolean = false
    }

    private inner class DownloadCallback : Callback() {
        override fun onProgress(index: Int, count: Int, fraction: Double, done: Long, total: Long, speed: Double) {
            val overall = if (count == 1 && fraction < 0) null else Formatters.overall(index, count, fraction)
            val text = listOf(
                if (count > 1) "$index/$count" else "",
                overall?.let { Formatters.percent(it) }.orEmpty(),
                Formatters.speed(speed),
                if (total > 0) "${Formatters.bytes(done)} / ${Formatters.bytes(total)}" else Formatters.bytes(done),
            ).filter { it.isNotBlank() }.joinToString("  ·  ")
            _state.update { it.copy(fraction = overall, progressText = text) }
        }

        override fun onItem(json: String): Boolean = saveItem(JSONObject(json))
    }

    fun dismissPlaylist() = _state.update { it.copy(playlist = null) }

    /** [playlist]: "all" or "first" once the user has answered the playlist question. */
    fun download(playlist: String? = null) = download(playlist, mayUpdateEngine = true)

    private fun download(playlist: String?, mayUpdateEngine: Boolean) {
        if (_state.value.busy || _state.value.updating) return
        val url = UrlExtractor.firstUrl(_state.value.input)
        if (url == null) {
            _state.update { it.copy(error = ErrorKind.NO_URL.message, success = null) }
            return
        }
        if (!isOnline()) {
            _state.update { it.copy(error = ErrorKind.NO_INTERNET.message, success = null) }
            log("No network available")
            return
        }
        _state.update {
            it.copy(
                busy = true, error = null, success = null, info = null, playlist = null,
                showProgress = false, fraction = null, progressText = "", stage = "Reading link…",
            )
        }
        log("URL: $url")
        viewModelScope.launch {
            var retry = false
            val workDir = File(getApplication<Application>().cacheDir, "downloads/${System.currentTimeMillis()}")
            try {
                val info = engine.analyze(url, settings, Callback(), playlist)
                log("Post: ${info.platform} by ${info.author}: ${Formatters.counts(info.photos, info.videos)}")
                _state.update { it.copy(info = info, stage = "Downloading…", showProgress = true, fraction = 0f) }

                val t0 = SystemClock.elapsedRealtime()
                val result = engine.download(workDir, DownloadCallback())
                val seconds = (SystemClock.elapsedRealtime() - t0) / 1000.0
                log("Finished: ${result.saved}/${result.count} in ${"%.1f".format(Locale.US, seconds)} s")
                showResult(result, MediaStoreSaver.album(info.platform), info.videosOnly)
            } catch (e: PlaylistFound) {
                log("Playlist with ${e.count} videos: asking first")
                _state.update { it.copy(busy = false, stage = "", playlist = e) }
            } catch (e: ConsentNeeded) {
                log("This link needs gallery-dl: asking first")
                _state.update { it.copy(busy = false, stage = "", consent = ConsentReason.LINK) }
            } catch (e: EngineException) {
                e.log.forEach { log(it) }
                log("Engine error (${e.kind}): ${e.raw}")
                // Sites change often, and a newer engine is usually the cure.
                retry = mayUpdateEngine && ErrorKind.of(e.kind) == ErrorKind.ENGINE_FAILURE && engineWasUpdated()
                fail(ErrorKind.messageFor(e.kind, url))
            } catch (e: Exception) {
                log("Error: ${e.stackTraceToString()}")
                fail(ErrorKind.ENGINE_FAILURE.message)
            } finally {
                withContext(Dispatchers.IO) { workDir.deleteRecursively() }
            }
            refreshPackages() // gallery-dl may just have been installed
            if (retry) {
                log("Trying again with the updated engine")
                download(playlist, mayUpdateEngine = false)
            }
        }
    }

    private fun showResult(result: DownloadResult, album: String, videosOnly: Boolean) = _state.update {
        it.copy(
            busy = false, stage = "", showProgress = false,
            success = (if (result.count == 1) "Saved to $album" else "Saved ${result.saved} of ${result.count} to $album") +
                if (videosOnly) ". Only videos were saved. Photos need gallery-dl: Settings > Update engine." else "",
            error = if (result.failed.isEmpty()) null
            else "Could not download item ${result.failed.joinToString(", ")}. See Details.",
        )
    }

    /** Runs on the engine's thread: joins sound if needed, then copies the file into the gallery. */
    private fun saveItem(item: JSONObject): Boolean = try {
        var file = File(item.getString("path"))
        var ext = item.getString("ext")
        val audio = if (item.isNull("audio")) null else File(item.getString("audio"))
        if (audio != null || item.getBoolean("remux")) {
            val muxed = VideoMuxer.mux(file, audio, File(file.path + "-joined"))
            file.delete()
            audio?.delete()
            file = muxed
            ext = muxed.extension
        }
        val name = item.getString("name")
        val bytes = file.length()
        val real = realFormat(file, ext)
        val uri = MediaStoreSaver.save(getApplication(), file, name, ext, item.getString("platform"))
        file.delete()
        log("Saved item ${item.getInt("index")}: $name.$ext ($real, ${Formatters.bytes(bytes)}) -> $uri")
        true
    } catch (e: Exception) {
        log("Saving failed: ${e.stackTraceToString()}")
        false
    }

    /** Width, height and codec read from the file itself, so the log shows what was really saved. */
    private fun realFormat(file: File, ext: String): String = try {
        if (Formatters.mime(ext).startsWith("image/")) {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, o)
            "${o.outWidth}x${o.outHeight} ${o.outMimeType}"
        } else {
            val ex = MediaExtractor()
            try {
                ex.setDataSource(file.path)
                (0 until ex.trackCount).map { ex.getTrackFormat(it) }.joinToString(" + ") { f ->
                    val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("video/")) {
                        "${f.getInteger(MediaFormat.KEY_WIDTH)}x${f.getInteger(MediaFormat.KEY_HEIGHT)} $mime"
                    } else {
                        mime
                    }
                }
            } finally {
                ex.release()
            }
        }
    } catch (e: Exception) {
        "format not readable"
    }

    private fun fail(message: String) {
        _state.update { it.copy(busy = false, stage = "", showProgress = false, error = message) }
    }

    private fun log(line: String) {
        Log.i(Engine.TAG, line)
        val stamped = "${SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())} $line"
        _state.update { it.copy(log = (it.log + stamped).takeLast(MAX_LOG)) }
    }

    private fun isOnline(unmetered: Boolean = false): Boolean {
        val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            (!unmetered || caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
    }

    private companion object {
        const val MAX_LOG = 500
        const val DAY = 24L * 60 * 60 * 1000
        const val MAX_COOKIE_FILE = 2 * 1024 * 1024
    }
}
