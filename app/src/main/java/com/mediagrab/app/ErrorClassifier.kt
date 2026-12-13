package com.mediagrab.app

/** The short, user-facing error categories shown on the main screen. */
enum class ErrorKind(val message: String) {
    NO_URL("No link found. Paste a link that starts with http:// or https://."),
    UNSUPPORTED("This link is not supported."),
    NO_INTERNET("No internet connection. Check Wi-Fi or mobile data and try again."),
    LOGIN_REQUIRED("This post needs a login or is private."),
    BLOCKED("The site blocked this request. Wait a moment and try again."),
    ENGINE_FAILURE("The download engine failed. See Details for the full log."),
}

/** Maps raw yt-dlp / Python error text to an [ErrorKind]. Pure Kotlin for unit tests. */
object ErrorClassifier {

    private val unsupported = listOf(
        "unsupported url",
        "no suitable extractor",
        "is not a valid url",
    )

    private val blocked = listOf(
        "ip address is blocked",
        "http error 429",
        "too many requests",
    )

    private val network = listOf(
        "getaddrinfo failed",
        "name or service not known",
        "no address associated with hostname",
        "temporary failure in name resolution",
        "failed to resolve",
        "network is unreachable",
        "connection refused",
        "connection reset",
        "timed out",
        "urlopen error",
        "unable to connect",
        "failed to establish a new connection",
        "nodename nor servname",
    )

    private val login = listOf(
        "login required",
        "log in",
        "login to",
        "sign in",
        "--cookies",
        "cookies",
        "private",
        "authentication",
        "age-restricted",
        "age restricted",
        "confirm your age",
        "members-only",
        "not available in your country",
        "requested content is not available",
    )

    fun classify(raw: String?): ErrorKind {
        val text = raw?.lowercase().orEmpty()
        return when {
            unsupported.any { it in text } -> ErrorKind.UNSUPPORTED
            blocked.any { it in text } -> ErrorKind.BLOCKED
            network.any { it in text } -> ErrorKind.NO_INTERNET
            login.any { it in text } -> ErrorKind.LOGIN_REQUIRED
            else -> ErrorKind.ENGINE_FAILURE
        }
    }
}
