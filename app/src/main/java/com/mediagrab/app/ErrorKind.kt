package com.mediagrab.app

/** The short, user-facing error categories. [id] is the "kind" that engine.py reports. */
enum class ErrorKind(val id: String, val message: String) {
    NO_URL("no_url", "No link found. Paste a link that starts with http:// or https://."),
    UNSUPPORTED("unsupported", "This link is not supported. Use a link to a single post."),
    REDDIT("reddit", "Reddit is not supported."),
    NO_INTERNET("network", "No internet connection, or the site could not be reached. Check your connection and try again."),
    LOGIN_REQUIRED("login", "This post can only be seen after logging in."),
    LOGIN_EXPIRED("login_expired", "Instagram login expired, log in again."),
    PRIVATE("private", "This post is private."),
    DELETED("deleted", "This post was deleted or does not exist."),
    AGE("age", "This video is age-restricted and needs a login, which the app does not use."),
    MEMBERS("members", "This video is for channel members only."),
    LIVE("live", "This video is live or has not started yet. Try again after it has ended."),
    BOT("bot", "YouTube is asking to confirm you're not a bot. Wait a while, or try another network."),
    REGION("region", "This video is not available in your country."),
    UNAVAILABLE("unavailable", "The site says this post is not available. It may be private, members-only, blocked or removed."),
    BLOCKED("blocked", "The site blocked this request. Wait a while and try again."),
    CONSENT(
        "consent",
        "This post needs gallery-dl, which you have not allowed. To allow it, open Settings and tap Update engine.",
    ),
    ENGINE_FAILURE("engine", "The download engine failed. See Details for the full log.");

    companion object {
        fun of(id: String?): ErrorKind = entries.firstOrNull { it.id == id } ?: ENGINE_FAILURE

        /** The message to show, with the next step for Instagram. */
        fun messageFor(id: String?, url: String): String {
            val kind = of(id)
            return if (kind == LOGIN_REQUIRED && "instagram.com" in url.lowercase()) {
                "Instagram needs a login for this post. Open Settings and log in to Instagram."
            } else {
                kind.message
            }
        }
    }
}
