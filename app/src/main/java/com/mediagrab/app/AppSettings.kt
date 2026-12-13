package com.mediagrab.app

import android.content.Context
import androidx.core.content.edit
import java.io.File

enum class MaxQuality(val label: String, val cap: Int) {
    P720("720p", 720), P1080("1080p", 1080), P1440("1440p", 1440), BEST("Best", 0)
}

/** User settings, plus the Instagram session, which lives only in the app's private storage. */
class AppSettings(context: Context) {

    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val dir = File(context.filesDir, "instagram")
    private val cookieFile = File(dir, "cookies.txt")
    private val agentFile = File(dir, "user_agent.txt")

    var maxQuality: MaxQuality
        get() = MaxQuality.entries.firstOrNull { it.name == prefs.getString("max_quality", null) } ?: MaxQuality.P1080
        set(value) = prefs.edit(commit = true) { putString("max_quality", value.name) }

    var galleryConsent: GalleryConsent
        get() = GalleryConsent.of(prefs.getString("gallery_dl_consent", null))
        set(value) = prefs.edit(commit = true) { putString("gallery_dl_consent", value.name) }

    /** When each daily check last finished, in milliseconds; 0 means never. */
    var lastAppCheck: Long
        get() = prefs.getLong("last_app_check", 0)
        set(value) = prefs.edit { putLong("last_app_check", value) }

    var lastEngineCheck: Long
        get() = prefs.getLong("last_engine_check", 0)
        set(value) = prefs.edit { putLong("last_engine_check", value) }

    val instagramLoggedIn: Boolean get() = cookieFile.exists()
    val instagramCookies: String? get() = if (cookieFile.exists()) cookieFile.readText() else null
    val instagramUserAgent: String? get() = if (agentFile.exists()) agentFile.readText() else null

    /** [userAgent] is the browser the login was made with; null for an imported file. */
    fun saveInstagram(cookies: String, userAgent: String?) {
        dir.mkdirs()
        cookieFile.writeText(cookies)
        if (userAgent != null) agentFile.writeText(userAgent) else agentFile.delete()
    }

    fun clearInstagram() {
        dir.deleteRecursively()
    }
}
