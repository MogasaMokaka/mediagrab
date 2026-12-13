package com.mediagrab.app

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class UiState(
    val input: String = "",
    val busy: Boolean = false,
    val stage: String = "",
    val info: MediaInfo? = null,
    val showProgress: Boolean = false,
    val fraction: Float? = null,
    val progressText: String = "",
    val error: String? = null,
    val success: String? = null,
    val log: List<String> = emptyList(),
)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val engine = Engine(app)
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    init {
        // Start Python in the background so the first Download press is fast.
        viewModelScope.launch {
            try {
                val ms = engine.warmUp()
                log("Engine cold start: $ms ms")
                log("Versions: ${engine.versions()}")
            } catch (e: Throwable) {
                log("Engine failed to start: ${e.stackTraceToString()}")
            }
        }
    }

    fun onInputChange(text: String) = _state.update { it.copy(input = text) }

    fun download() {
        if (_state.value.busy) return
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
                busy = true, error = null, success = null, info = null,
                showProgress = false, fraction = null, progressText = "", stage = "Reading link…",
            )
        }
        log("URL: $url")
        viewModelScope.launch {
            val workDir = File(getApplication<Application>().cacheDir, "downloads/${System.currentTimeMillis()}")
            try {
                val info = engine.getInfo(url)
                log("Info: title=\"${info.title}\" extractor=${info.extractor} uploader=${info.uploader}")
                _state.update { it.copy(info = info, stage = "Downloading…", showProgress = true) }

                val t0 = SystemClock.elapsedRealtime()
                val result = engine.download(url, workDir, object : EngineCallback {
                    override fun onProgress(downloaded: Long, total: Long, speed: Double, eta: Long) {
                        val f = Formatters.fraction(downloaded, total)
                        val text = listOf(
                            Formatters.percent(f),
                            Formatters.speed(speed),
                            if (total > 0) "${Formatters.bytes(downloaded)} / ${Formatters.bytes(total)}"
                            else Formatters.bytes(downloaded),
                        ).filter { it.isNotBlank() }.joinToString("  ·  ")
                        _state.update { it.copy(fraction = f, progressText = text) }
                    }

                    override fun onLog(line: String) = log(line)
                })
                val wallSec = (SystemClock.elapsedRealtime() - t0) / 1000.0
                val avg = result.bytes / (result.elapsedSec?.takeIf { it > 0 } ?: wallSec)
                log("Downloaded ${Formatters.bytes(result.bytes)} in ${"%.1f".format(Locale.US, wallSec)} s " +
                    "(transfer avg ${Formatters.speed(avg)}) ${result.summary}")

                _state.update { it.copy(stage = "Saving to gallery…", fraction = 1f) }
                val uri = withContext(Dispatchers.IO) {
                    MediaStoreSaver.saveVideo(
                        getApplication(), result.file, result.file.name, Formatters.videoMime(result.ext)
                    )
                }
                log("Saved to Movies/${MediaStoreSaver.RELATIVE_DIR}: ${result.file.name} -> $uri")
                _state.update {
                    it.copy(
                        busy = false, stage = "", showProgress = false,
                        success = "Saved to Movies/${MediaStoreSaver.RELATIVE_DIR}",
                    )
                }
            } catch (e: EngineException) {
                e.log.forEach { log(it) }
                log("Engine error: ${e.raw}")
                fail(ErrorClassifier.classify(e.raw))
            } catch (e: Throwable) {
                log("Error: ${e.stackTraceToString()}")
                fail(ErrorClassifier.classify(e.message))
            } finally {
                withContext(Dispatchers.IO) { workDir.deleteRecursively() }
            }
        }
    }

    private fun fail(kind: ErrorKind) {
        _state.update { it.copy(busy = false, stage = "", showProgress = false, error = kind.message) }
    }

    private fun log(line: String) {
        Log.i(Engine.TAG, line)
        val stamped = "${timeFmt.format(Date())} $line"
        _state.update { it.copy(log = (it.log + stamped).takeLast(MAX_LOG)) }
    }

    private fun isOnline(): Boolean {
        val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private companion object {
        const val MAX_LOG = 500
    }
}
