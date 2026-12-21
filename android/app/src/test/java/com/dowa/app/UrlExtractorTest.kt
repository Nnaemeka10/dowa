package com.dowa.app

import com.dowa.app.share.UrlExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UrlExtractorTest {

    @Test
    fun `extracts url embedded in caption text`() {
        assertEquals(
            "https://www.instagram.com/reel/Cabc123/",
            UrlExtractor.firstUrl("Check this out 🔥 https://www.instagram.com/reel/Cabc123/ #reels"),
        )
    }

    @Test
    fun `picks the first url when several are present`() {
        assertEquals(
            "https://youtu.be/abc123",
            UrlExtractor.firstUrl("https://youtu.be/abc123 and also https://x.com/p/9"),
        )
    }

    @Test
    fun `preserves query strings but trims trailing punctuation`() {
        assertEquals(
            "https://youtu.be/abc123?si=xYz",
            UrlExtractor.firstUrl("Look: https://youtu.be/abc123?si=xYz. Nice!"),
        )
    }

    @Test
    fun `returns null for text without http urls`() {
        assertNull(UrlExtractor.firstUrl("just some text, ftp://files.example.com/x"))
        assertNull(UrlExtractor.firstUrl(""))
        assertNull(UrlExtractor.firstUrl(null))
    }

    @Test
    fun `handles multiline share text`() {
        val text = "TikTok\n\nhttps://vm.tiktok.com/ZMabc123/\n\nShare via Dowa"
        assertEquals("https://vm.tiktok.com/ZMabc123/", UrlExtractor.firstUrl(text))
    }
}