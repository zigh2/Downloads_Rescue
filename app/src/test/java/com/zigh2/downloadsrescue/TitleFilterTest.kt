package com.zigh2.downloadsrescue

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleFilterTest {
    @Test
    fun acceptsFileNames() {
        assertTrue(TitleFilter.isTitle("RDT_20261217_143750.mp4"))
        assertTrue(TitleFilter.isTitle("RDT_2026\u20265728.mp4"))
        assertTrue(TitleFilter.isTitle("  Downloadin\u2026wr7qr.jpg "))
    }

    @Test
    fun rejectsInterfaceChrome() {
        val chrome = listOf(
            "Open", "Downloaded", "Downloads", "Downloading", "View more", "Clear",
            "Empty", "887 items", "9.56 MB | 12/18/26", "594 KB | 12/15/26", "Try again", "Delete", ""
        )
        for (c in chrome) assertFalse(c, TitleFilter.isTitle(c))
    }
}
