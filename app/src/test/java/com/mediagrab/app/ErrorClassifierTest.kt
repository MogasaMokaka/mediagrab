package com.mediagrab.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ErrorClassifierTest {

    @Test
    fun unsupported() {
        assertEquals(ErrorKind.UNSUPPORTED, ErrorClassifier.classify("ERROR: Unsupported URL: https://example.com/clip/123"))
    }

    @Test
    fun noInternet() {
        assertEquals(
            ErrorKind.NO_INTERNET,
            ErrorClassifier.classify("Unable to download webpage: <urlopen error [Errno 7] No address associated with hostname>"),
        )
        assertEquals(ErrorKind.NO_INTERNET, ErrorClassifier.classify("Read timed out."))
    }

    @Test
    fun loginOrPrivate() {
        assertEquals(ErrorKind.LOGIN_REQUIRED, ErrorClassifier.classify("[TikTok] 123: This post may not be comfortable for some audiences. Log in for access"))
        assertEquals(ErrorKind.LOGIN_REQUIRED, ErrorClassifier.classify("This video is private"))
        assertEquals(ErrorKind.LOGIN_REQUIRED, ErrorClassifier.classify("Use --cookies-from-browser or --cookies for the authentication"))
    }

    @Test
    fun blocked() {
        assertEquals(ErrorKind.BLOCKED, ErrorClassifier.classify("[TikTok] 77: Your IP address is blocked from accessing this post"))
        assertEquals(ErrorKind.BLOCKED, ErrorClassifier.classify("HTTP Error 429: Too Many Requests"))
    }

    @Test
    fun fallbackIsEngineFailure() {
        assertEquals(ErrorKind.ENGINE_FAILURE, ErrorClassifier.classify("KeyError: 'formats'"))
        assertEquals(ErrorKind.ENGINE_FAILURE, ErrorClassifier.classify(null))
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
    fun fractionAndPercent() {
        assertNull(Formatters.fraction(10, -1))
        assertEquals(0.5f, Formatters.fraction(50, 100)!!, 0.0001f)
        assertEquals("50%", Formatters.percent(0.5f))
        assertEquals("", Formatters.percent(null))
        assertEquals(1f, Formatters.fraction(200, 100)!!, 0.0001f)
    }

    @Test
    fun mimeTypes() {
        assertEquals("video/mp4", Formatters.videoMime("mp4"))
        assertEquals("video/webm", Formatters.videoMime("WEBM"))
        assertEquals("video/mp4", Formatters.videoMime(null))
    }
}
