package com.mediagrab.app

/**
 * Pulls the first http(s) URL out of arbitrary shared text, e.g.
 * "Some caption - View now in the app - https://example.com/clip/123?x=1" -> "https://example.com/clip/123?x=1".
 * Pure Kotlin (no Android APIs) so it is covered by plain JVM unit tests.
 */
object UrlExtractor {

    // Scheme, then any run of non-whitespace characters that are not obvious delimiters.
    private val URL_REGEX = Regex("""(?i)\bhttps?://[^\s<>"'`]+""")

    // Punctuation that commonly trails a link in prose but is almost never part of it.
    private const val TRAILING = ".,;:!?)]}>»”’"

    fun firstUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val match = URL_REGEX.find(text) ?: return null
        var url = match.value
        while (url.isNotEmpty() && url.last() in TRAILING) {
            // Keep a closing bracket when the URL itself contains the matching opener (e.g. Wikipedia links).
            val last = url.last()
            if ((last == ')' && url.count { it == '(' } >= url.count { it == ')' }) ||
                (last == ']' && url.count { it == '[' } >= url.count { it == ']' })
            ) break
            url = url.dropLast(1)
        }
        // Reject a bare scheme like "https://" with nothing after it.
        val afterScheme = url.substringAfter("://", "")
        return if (afterScheme.isEmpty()) null else url
    }
}
