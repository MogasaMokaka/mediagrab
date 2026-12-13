package com.mediagrab.app

/**
 * The user's answer about gallery-dl, which is GPL-2.0-only and is never downloaded without asking.
 * [mode] is what engine.py gets: "ask" stops and asks, "skip" only uses yt-dlp.
 */
enum class GalleryConsent(val mode: String) {
    NOT_ASKED("ask"), ACCEPTED("yes"), DECLINED("skip");

    val mayDownload: Boolean get() = this == ACCEPTED

    /**
     * What to save after the dialog closes. Only a tap on "Download" ever gives [ACCEPTED].
     * Cancelling "Update engine" is not an answer about links, so those still ask once.
     */
    fun after(answer: ConsentAnswer, reason: ConsentReason): GalleryConsent = when (answer) {
        ConsentAnswer.DOWNLOAD_TAPPED -> ACCEPTED
        ConsentAnswer.CANCEL_TAPPED -> if (reason == ConsentReason.LINK) DECLINED else this
        ConsentAnswer.DISMISSED -> this
    }

    companion object {
        fun of(name: String?): GalleryConsent = entries.firstOrNull { it.name == name } ?: NOT_ASKED
    }
}

/** What the user was doing when the question came up. */
enum class ConsentReason { LINK, UPDATE }

/** How the dialog was closed. [DISMISSED] is the back button or a tap outside it. Turning the phone keeps it open. */
enum class ConsentAnswer { DOWNLOAD_TAPPED, CANCEL_TAPPED, DISMISSED }

const val GALLERY_DL_SOURCE = "https://github.com/mikf/gallery-dl"
const val GALLERY_DL_LICENCE = "https://github.com/mikf/gallery-dl/blob/master/LICENSE"
