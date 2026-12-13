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

/** Called from Python (engine.py) on the download thread. */
interface EngineCallback {
    fun onProgress(downloaded: Long, total: Long, speed: Double, eta: Long)
    fun onLog(line: String)
}

data class MediaInfo(
    val title: String,
    val thumbnail: String?,
    val uploader: String?,
    val extractor: String?,
    val durationSec: Double?,
)

data class DownloadResult(
    val file: java.io.File,
    val title: String,
    val ext: String,
    val bytes: Long,
    val elapsedSec: Double?,
    val summary: String,
)

class EngineException(val raw: String, val log: List<String>) : Exception(raw)

/** Thin Kotlin wrapper around app/src/main/python/engine.py. Every call runs on Dispatchers.IO. */
class Engine(private val context: Context) {

    private val startLock = Mutex()
    @Volatile private var module: PyObject? = null

    /** Starts Python and imports engine (and yt-dlp). Returns cold-start time in ms (0 if already warm). */
    suspend fun warmUp(): Long = withContext(Dispatchers.IO) {
        startLock.withLock {
            if (module != null) return@withLock 0L
            val t0 = SystemClock.elapsedRealtime()
            if (!Python.isStarted()) Python.start(AndroidPlatform(context.applicationContext))
            module = Python.getInstance().getModule("engine")
            val ms = SystemClock.elapsedRealtime() - t0
            Log.i(TAG, "Engine cold start: $ms ms")
            ms
        }
    }

    private suspend fun engine(): PyObject {
        warmUp()
        return module!!
    }

    suspend fun versions(): String = withContext(Dispatchers.IO) {
        engine().callAttr("versions").toString()
    }

    suspend fun getInfo(url: String): MediaInfo = withContext(Dispatchers.IO) {
        val json = JSONObject(engine().callAttr("get_info", url).toString())
        if (!json.optBoolean("ok")) throw json.toEngineException()
        MediaInfo(
            title = json.optString("title").ifBlank { "Untitled" },
            thumbnail = json.optStringOrNull("thumbnail"),
            uploader = json.optStringOrNull("uploader"),
            extractor = json.optStringOrNull("extractor"),
            durationSec = if (json.isNull("duration")) null else json.optDouble("duration"),
        )
    }

    suspend fun download(url: String, outDir: java.io.File, callback: EngineCallback): DownloadResult =
        withContext(Dispatchers.IO) {
            val json = JSONObject(
                engine().callAttr("download", url, outDir.absolutePath, callback).toString()
            )
            if (!json.optBoolean("ok")) throw json.toEngineException()
            val file = java.io.File(json.getString("filepath"))
            DownloadResult(
                file = file,
                title = json.optString("title").ifBlank { file.nameWithoutExtension },
                ext = json.optString("ext").ifBlank { file.extension },
                bytes = json.optLong("bytes", file.length()),
                elapsedSec = if (json.isNull("elapsed")) null else json.optDouble("elapsed"),
                summary = "format=${json.optString("format_id")} " +
                    "${json.optString("width")}x${json.optString("height")} " +
                    "vcodec=${json.optString("vcodec")} acodec=${json.optString("acodec")}",
            )
        }

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (isNull(key)) null else optString(key).ifBlank { null }

    private fun JSONObject.toEngineException(): EngineException {
        val log = buildList {
            optJSONArray("log")?.let { arr -> for (i in 0 until arr.length()) add(arr.getString(i)) }
            optString("trace").takeIf { it.isNotBlank() }?.let { add(it) }
        }
        return EngineException(optString("error", "Unknown engine error"), log)
    }

    companion object {
        const val TAG = "MediaGrab"
    }
}
