package com.mediagrab.app

import java.util.Locale

/** Small pure formatting helpers for the progress line. */
object Formatters {

    fun bytes(value: Long): String {
        if (value < 0) return "?"
        val units = arrayOf("B", "KB", "MB", "GB")
        var v = value.toDouble()
        var i = 0
        while (v >= 1024 && i < units.lastIndex) {
            v /= 1024
            i++
        }
        return if (i == 0) "$value B" else String.format(Locale.US, "%.1f %s", v, units[i])
    }

    fun speed(bytesPerSecond: Double): String =
        if (bytesPerSecond < 0 || bytesPerSecond.isNaN()) "" else bytes(bytesPerSecond.toLong()) + "/s"

    /** Fraction 0..1, or null when the total size is unknown. */
    fun fraction(downloaded: Long, total: Long): Float? =
        if (total <= 0) null else (downloaded.toFloat() / total).coerceIn(0f, 1f)

    fun percent(fraction: Float?): String =
        if (fraction == null) "" else "${(fraction * 100).toInt()}%"

    /** Lower-case MIME type for a file extension, defaulting to mp4 video. */
    fun videoMime(ext: String?): String = when (ext?.lowercase()) {
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mov" -> "video/quicktime"
        "3gp" -> "video/3gpp"
        else -> "video/mp4"
    }
}
