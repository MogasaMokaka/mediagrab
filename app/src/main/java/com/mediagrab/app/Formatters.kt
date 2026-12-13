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

    fun percent(fraction: Float): String = "${(fraction * 100).toInt()}%"

    /** Progress of the whole post, 0..1. Item [index] counts from 1; [itemFraction] < 0 means unknown. */
    fun overall(index: Int, count: Int, itemFraction: Double): Float =
        if (count <= 0) 0f else ((index - 1 + itemFraction.coerceIn(0.0, 1.0)) / count).toFloat().coerceIn(0f, 1f)

    /** "6 photos, 2 videos" */
    fun counts(photos: Int, videos: Int): String = listOfNotNull(
        plural(photos, "photo"),
        plural(videos, "video"),
    ).joinToString(", ")

    private fun plural(n: Int, word: String): String? = when (n) {
        0 -> null
        1 -> "1 $word"
        else -> "$n ${word}s"
    }

    /** MIME type for a file extension, defaulting to mp4 video. */
    fun mime(ext: String?): String = when (ext?.lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "heic" -> "image/heic"
        "avif" -> "image/avif"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mov" -> "video/quicktime"
        else -> "video/mp4"
    }
}
