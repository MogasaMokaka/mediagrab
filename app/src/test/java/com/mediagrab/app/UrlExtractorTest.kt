package com.mediagrab.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UrlExtractorTest {

    @Test
    fun captionWithTextBeforeLink() {
        assertEquals(
            "https://example.com/clip/123?x=1",
            UrlExtractor.firstUrl("Some caption - View now in the app - https://example.com/clip/123?x=1"),
        )
    }

    @Test
    fun noUrlReturnsNull() {
        assertNull(UrlExtractor.firstUrl("Just some words, no link here at all."))
        assertNull(UrlExtractor.firstUrl(""))
        assertNull(UrlExtractor.firstUrl("   "))
        assertNull(UrlExtractor.firstUrl(null))
        assertNull(UrlExtractor.firstUrl("ftp://example.com/file and www.example.com"))
        assertNull(UrlExtractor.firstUrl("broken https:// nothing"))
    }

    @Test
    fun bareUrl() {
        assertEquals(
            "https://www.tiktok.com/@nasa/video/7710449624397450509",
            UrlExtractor.firstUrl("https://www.tiktok.com/@nasa/video/7710449624397450509"),
        )
    }

    @Test
    fun returnsFirstOfSeveral() {
        assertEquals(
            "http://a.example/1",
            UrlExtractor.firstUrl("first http://a.example/1 then https://b.example/2"),
        )
    }

    @Test
    fun stripsTrailingPunctuation() {
        assertEquals("https://vm.tiktok.com/ZMabc123/", UrlExtractor.firstUrl("Watch this: https://vm.tiktok.com/ZMabc123/."))
        assertEquals("https://example.com/x", UrlExtractor.firstUrl("(see https://example.com/x)"))
        assertEquals("https://example.com/a", UrlExtractor.firstUrl("link https://example.com/a, ok"))
    }

    @Test
    fun keepsBalancedParentheses() {
        assertEquals(
            "https://en.wikipedia.org/wiki/Foo_(bar)",
            UrlExtractor.firstUrl("read https://en.wikipedia.org/wiki/Foo_(bar)"),
        )
    }

    @Test
    fun multilineSharedTextAndUppercaseScheme() {
        val shared = "Check out this video!\n\nHTTPS://www.instagram.com/reel/AbC123/?igsh=xyz\nSent from app"
        assertEquals("HTTPS://www.instagram.com/reel/AbC123/?igsh=xyz", UrlExtractor.firstUrl(shared))
    }

    @Test
    fun linkGluedToNonAsciiText() {
        assertEquals("https://example.com/v/1", UrlExtractor.firstUrl("🔥🔥 https://example.com/v/1 🔥"))
        assertEquals("https://example.com/v/2", UrlExtractor.firstUrl("Video:https://example.com/v/2"))
    }
}
