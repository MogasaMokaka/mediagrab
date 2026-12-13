package com.mediagrab.app

/**
 * The user's answer about gallery-dl, which is GPL-2.0-only and is never downloaded without asking.
 * [mode] is what engine.py gets: "ask" stops and asks, "skip" only uses yt-dlp.
 */
enum class GalleryConsent(val mode: String) {
    NOT_ASKED("ask"), ACCEPTED("yes"), DECLINED("skip");

    val mayDownload: Boolean get() = this == ACCEPTED

    /** The state after "Cancel". Cancelling "Update engine" is not an answer about links, so those still ask once. */
    fun cancelled(reason: ConsentReason): GalleryConsent = if (reason == ConsentReason.LINK) DECLINED else this

    companion object {
        fun of(name: String?): GalleryConsent = entries.firstOrNull { it.name == name } ?: NOT_ASKED
    }
}

/** What the user was doing when the question came up. */
enum class ConsentReason { LINK, UPDATE }

const val GALLERY_DL_SOURCE = "https://github.com/mikf/gallery-dl"
const val GALLERY_DL_LICENCE = "https://github.com/mikf/gallery-dl/blob/master/LICENSE"
