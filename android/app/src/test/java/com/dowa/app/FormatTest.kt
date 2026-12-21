package com.dowa.app

import com.dowa.app.util.Format
import org.junit.Assert.assertEquals
import org.junit.Test

class FormatTest {

    @Test
    fun `formats byte magnitudes`() {
        assertEquals("512 B", Format.bytes(512))
        assertEquals("1.5 KB", Format.bytes(1536))
        assertEquals("27.1 MB", Format.bytes(28_416_409))
        assertEquals("1.50 GB", Format.bytes(1_610_612_736))
    }

    @Test
    fun `progress text with known total`() {
        assertEquals("50% · 5.0 MB / 10.0 MB", Format.progressText(5_242_880, 10_485_760))
    }

    @Test
    fun `progress text with unknown total`() {
        assertEquals("5.0 MB", Format.progressText(5_242_880, null))
    }
}