package com.mediagrab.app

/** Version and checksum parsing for updates. Pure Kotlin for unit tests. */
object Versions {

    private fun parts(version: String): List<Int>? =
        version.removePrefix("v").split(".").map { it.toIntOrNull() ?: return null }

    /** True when [candidate] is a higher X.Y.Z than [current]. Anything unreadable is never newer. */
    fun isNewer(candidate: String, current: String): Boolean {
        val a = parts(candidate) ?: return false
        val b = parts(current) ?: return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** The hash from a "<sha256>  <file name>" file, or null. */
    fun parseSha256(text: String): String? =
        text.trim().split(Regex("\\s+")).first().lowercase().takeIf { Regex("[0-9a-f]{64}").matches(it) }
}
