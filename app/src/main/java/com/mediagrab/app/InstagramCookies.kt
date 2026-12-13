package com.mediagrab.app

/** Builds and filters cookies.txt (Netscape format) content. Pure Kotlin for unit tests. */
object InstagramCookies {

    private const val HEADER = "# Netscape HTTP Cookie File"
    private const val DOMAIN = ".instagram.com"

    /** From a WebView cookie header ("a=1; b=2"). Null until the user is logged in. */
    fun fromHeader(header: String?, nowSec: Long): String? {
        val pairs = header.orEmpty().split(";").mapNotNull { part ->
            val name = part.substringBefore("=", "").trim()
            val value = part.substringAfter("=", "").trim()
            if (name.isEmpty() || value.isEmpty() || '\t' in part || '\n' in part) null else name to value
        }
        if (pairs.none { it.first == "sessionid" }) return null
        val expires = nowSec + 365L * 24 * 3600
        return pairs.joinToString("\n", "$HEADER\n", "\n") { (name, value) ->
            listOf(DOMAIN, "TRUE", "/", "TRUE", expires, name, value).joinToString("\t")
        }
    }

    /** Keeps only instagram.com cookies from a cookies.txt file. Null when it has no Instagram login. */
    fun fromFile(text: String): String? {
        val lines = text.lineSequence().map { it.trimEnd('\r') }.filter { line ->
            val parts = line.split("\t")
            val domain = parts[0].removePrefix("#HttpOnly_").removePrefix(".")
            parts.size == 7 && (domain == "instagram.com" || domain.endsWith(".instagram.com"))
        }.toList()
        if (lines.none { it.split("\t").let { p -> p[5] == "sessionid" && p[6].isNotBlank() } }) return null
        return lines.joinToString("\n", "$HEADER\n", "\n")
    }
}
