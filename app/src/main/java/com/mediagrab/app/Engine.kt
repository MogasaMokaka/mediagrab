package com.mediagrab.app

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/** Called from Python (engine.py) on the download thread. */
interface EngineCallback {
    fun onLog(line: String)
    fun onStage(text: String)

    /** [index] counts from 1; [fraction] is -1 when the size is unknown. */
    fun onProgress(index: Int, count: Int, fraction: Double, done: Long, total: Long, speed: Double)

    /** One finished file as JSON. Returns false when it could not be saved. */
    fun onItem(json: String): Boolean
}

data class PostInfo(
    val platform: String,
    val title: String,
    val author: String,
    val thumbnail: String?,
    val photos: Int,
    val videos: Int,
    /** gallery-dl was needed but not allowed, so photos in this post may be missing. */
    val videosOnly: Boolean = false,
)

data class DownloadResult(val saved: Int, val count: Int, val failed: List<Int>)

data class EnginePackage(val name: String, val version: String?, val source: String)

/** The link is a whole playlist; the user has to choose before anything is downloaded. */
class PlaylistFound(val title: String, val count: Int) : Exception("Playlist")

/** The link needs gallery-dl, and the user has not been asked yet. */
class ConsentNeeded : Exception("gallery-dl")

class EngineException(val kind: String, val raw: String, val log: List<String>) : Exception(raw)

/** Thin Kotlin wrapper around app/src/main/python/engine.py. Every call runs on Dispatchers.IO. */
class Engine(private val context: Context) {

    private val startLock = Mutex()
    @Volatile private var module: PyObject? = null

    /** Starts Python and the engine loader. Returns cold-start time in ms (0 if already warm). */
    suspend fun warmUp(): Long = withContext(Dispatchers.IO) {
        startLock.withLock {
            if (module != null) return@withLock 0L
            val t0 = SystemClock.elapsedRealtime()
            if (!Python.isStarted()) Python.start(AndroidPlatform(context.applicationContext))
            val engine = Python.getInstance().getModule("engine")
            engine.callAttr("init", context.filesDir.absolutePath, context.applicationInfo.nativeLibraryDir)
            module = engine
            val ms = SystemClock.elapsedRealtime() - t0
            Log.i(TAG, "Engine cold start: $ms ms")
            ms
        }
    }

    private suspend fun call(name: String, vararg args: Any?): JSONObject = withContext(Dispatchers.IO) {
        warmUp()
        JSONObject(module!!.callAttr(name, *args).toString())
    }

    private fun JSONObject.orThrow(): JSONObject {
        if (optBoolean("ok")) return this
        val log = buildList {
            optJSONArray("log")?.let { arr -> for (i in 0 until arr.length()) add(arr.getString(i)) }
            optString("trace").takeIf { it.isNotBlank() }?.let { add(it) }
        }
        throw EngineException(optString("kind", "engine"), optString("error", "Unknown engine error"), log)
    }

    suspend fun versions(): JSONObject = call("versions")

    suspend fun packages(): List<EnginePackage> {
        val json = versions().getJSONObject("packages")
        return json.keys().asSequence().map { name ->
            val p = json.getJSONObject(name)
            EnginePackage(name, if (p.isNull("version")) null else p.getString("version"), p.getString("source"))
        }.toList()
    }

    /** Package name to a short result, e.g. "1.2 is up to date". */
    suspend fun update(callback: EngineCallback, consent: GalleryConsent): Map<String, String> {
        val json = call("update_engine", callback, consent.mayDownload).orThrow().getJSONObject("result")
        return json.keys().asSequence().associateWith { json.getString(it) }
    }

    suspend fun removeGalleryDl() {
        call("remove_gallery").orThrow()
    }

    /** [playlist] is the answer to [PlaylistFound]: "all" or "first". */
    suspend fun analyze(
        url: String, settings: AppSettings, callback: EngineCallback, playlist: String? = null,
    ): PostInfo {
        val opts = JSONObject().put("cap", settings.maxQuality.cap).put("gallery", settings.galleryConsent.mode)
        if (playlist != null) opts.put("playlist", playlist)
        if ("instagr" in url.lowercase()) {
            settings.instagramCookies?.let { opts.put("cookies", it) }
            settings.instagramUserAgent?.let { opts.put("user_agent", it) }
        }
        val json = call("analyze", url, opts.toString(), callback).orThrow()
        if (json.optBoolean("consent")) throw ConsentNeeded()
        json.optJSONObject("playlist")?.let { throw PlaylistFound(it.getString("title"), it.getInt("count")) }
        val items = json.getJSONArray("items")
        val types = List(items.length()) { items.getJSONObject(it).getString("type") }
        return PostInfo(
            platform = json.getString("platform"),
            title = json.getString("title"),
            author = json.optString("author"),
            thumbnail = if (json.isNull("thumbnail")) null else json.getString("thumbnail"),
            photos = types.count { it == "image" },
            videos = types.count { it == "video" },
            videosOnly = json.optBoolean("videos_only"),
        )
    }

    /** Downloads the post found by the last [analyze]. */
    suspend fun download(outDir: File, callback: EngineCallback): DownloadResult {
        val json = call("download", outDir.absolutePath, callback).orThrow()
        val failed = json.getJSONArray("failed")
        return DownloadResult(json.getInt("saved"), json.getInt("count"), List(failed.length()) { failed.getInt(it) })
    }

    companion object {
        const val TAG = "MediaGrab"
    }
}
