package com.mediagrab.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorKindTest {

    @Test
    fun knownAndUnknownKinds() {
        assertEquals(ErrorKind.DELETED, ErrorKind.of("deleted"))
        assertEquals(ErrorKind.ENGINE_FAILURE, ErrorKind.of("something new"))
        assertEquals(ErrorKind.ENGINE_FAILURE, ErrorKind.of(null))
    }

    @Test
    fun instagramLoginSaysWhatToDo() {
        assertTrue("log in to Instagram" in ErrorKind.messageFor("login", "https://www.instagram.com/p/x/"))
        assertEquals(ErrorKind.LOGIN_REQUIRED.message, ErrorKind.messageFor("login", "https://x.com/a/status/1"))
        assertEquals(
            "Instagram login expired, log in again.",
            ErrorKind.messageFor("login_expired", "https://www.instagram.com/p/x/"),
        )
    }
}

class InstagramCookiesTest {

    @Test
    fun headerNeedsSession() {
        assertNull(InstagramCookies.fromHeader(null, 0))
        assertNull(InstagramCookies.fromHeader("csrftoken=a; mid=b", 0))
        assertNull(InstagramCookies.fromHeader("sessionid=; mid=b", 0))
    }

    @Test
    fun headerBecomesCookiesTxt() {
        val text = InstagramCookies.fromHeader("csrftoken=a; sessionid=1%3Ab=c", 100)!!
        assertTrue(text.startsWith("# Netscape HTTP Cookie File\n"))
        assertTrue(".instagram.com\tTRUE\t/\tTRUE\t31536100\tsessionid\t1%3Ab=c\n" in text)
    }

    @Test
    fun importKeepsOnlyInstagram() {
        val file = "# Netscape HTTP Cookie File\r\n" +
            "#HttpOnly_.instagram.com\tTRUE\t/\tTRUE\t1\tsessionid\tsecret\r\n" +
            ".bank.example\tTRUE\t/\tTRUE\t1\tsid\tprivate\r\n" +
            "notinstagram.com\tTRUE\t/\tTRUE\t1\tx\tprivate\r\n"
        val kept = InstagramCookies.fromFile(file)!!
        assertTrue("sessionid\tsecret" in kept)
        assertFalse("private" in kept)
        assertNull(InstagramCookies.fromFile("hello"))
    }
}

class FormattersTest {

    @Test
    fun bytesAndSpeed() {
        assertEquals("512 B", Formatters.bytes(512))
        assertEquals("1.5 KB", Formatters.bytes(1536))
        assertEquals("2.6 MB", Formatters.bytes(2774289))
        assertEquals("1.0 MB/s", Formatters.speed(1048576.0))
        assertEquals("", Formatters.speed(-1.0))
    }

    @Test
    fun overallProgress() {
        assertEquals(0f, Formatters.overall(1, 8, 0.0), 0.0001f)
        assertEquals(0.3125f, Formatters.overall(3, 8, 0.5), 0.0001f)
        assertEquals(0.25f, Formatters.overall(3, 8, -1.0), 0.0001f)
        assertEquals(1f, Formatters.overall(8, 8, 1.0), 0.0001f)
        assertEquals("31%", Formatters.percent(0.3125f))
    }

    @Test
    fun itemCounts() {
        assertEquals("6 photos, 2 videos", Formatters.counts(6, 2))
        assertEquals("1 photo", Formatters.counts(1, 0))
        assertEquals("1 video", Formatters.counts(0, 1))
    }

    @Test
    fun mimeTypes() {
        assertEquals("image/jpeg", Formatters.mime("jpg"))
        assertEquals("image/webp", Formatters.mime("webp"))
        assertEquals("video/mp4", Formatters.mime("mp4"))
        assertEquals("video/webm", Formatters.mime("WEBM"))
    }
}

class VersionsTest {

    @Test
    fun newerVersions() {
        assertTrue(Versions.isNewer("0.3.1", "0.3.0"))
        assertTrue(Versions.isNewer("v0.10.0", "0.9.9"))
        assertTrue(Versions.isNewer("1.0", "0.9.9"))
        assertFalse(Versions.isNewer("0.3.0", "0.3.0"))
        assertFalse(Versions.isNewer("0.2.9", "0.3.0"))
        assertFalse(Versions.isNewer("0.3", "0.3.0"))
        assertFalse(Versions.isNewer("nightly", "0.3.0"))
    }

    @Test
    fun checksumFile() {
        val hash = "ab".repeat(32)
        assertEquals(hash, Versions.parseSha256("${hash.uppercase()}  MediaGrab-0.3.1.apk\n"))
        assertNull(Versions.parseSha256("<html>not found</html>"))
        assertNull(Versions.parseSha256(""))
    }
}

class GalleryConsentTest {

    @Test
    fun nothingIsAllowedUntilTheUserAgrees() {
        assertEquals(GalleryConsent.NOT_ASKED, GalleryConsent.of(null))
        assertEquals(GalleryConsent.NOT_ASKED, GalleryConsent.of("damaged"))
        assertEquals(listOf(GalleryConsent.ACCEPTED), GalleryConsent.entries.filter { it.mayDownload })
        assertEquals(listOf("ask", "yes", "skip"), GalleryConsent.entries.map { it.mode })
    }

    @Test
    fun answersAreReadBackFromSettings() {
        GalleryConsent.entries.forEach { assertEquals(it, GalleryConsent.of(it.name)) }
    }

    @Test
    fun onlyATapOnDownloadIsAgreement() {
        for (before in listOf(GalleryConsent.NOT_ASKED, GalleryConsent.DECLINED)) {
            for (reason in ConsentReason.entries) {
                for (answer in ConsentAnswer.entries) {
                    val agreed = before.after(answer, reason) == GalleryConsent.ACCEPTED
                    assertEquals("$before $reason $answer", answer == ConsentAnswer.DOWNLOAD_TAPPED, agreed)
                }
            }
        }
    }

    @Test
    fun backOrTappingOutsideSavesNothing() {
        for (before in GalleryConsent.entries) {
            for (reason in ConsentReason.entries) assertEquals(before, before.after(ConsentAnswer.DISMISSED, reason))
        }
    }

    @Test
    fun cancelIsRememberedForLinksOnly() {
        val start = GalleryConsent.NOT_ASKED
        assertEquals(GalleryConsent.DECLINED, start.after(ConsentAnswer.CANCEL_TAPPED, ConsentReason.LINK))
        assertEquals(start, start.after(ConsentAnswer.CANCEL_TAPPED, ConsentReason.UPDATE))
    }

    @Test
    fun noQuestionIsOpenAndNothingIsAgreedByDefault() {
        assertNull(UiState().consent)
        assertFalse(GalleryConsent.of(null).mayDownload)
    }
}
