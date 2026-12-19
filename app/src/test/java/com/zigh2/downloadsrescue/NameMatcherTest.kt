package com.zigh2.downloadsrescue

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NameMatcherTest {
    private val names = setOf("RDT_20261217_143750.mp4", "photo.jpg", "RDT_20261218_105728.mp4")

    @Test
    fun exactMatch() {
        assertTrue(NameMatcher.existsIn("photo.jpg", names))
        assertFalse(NameMatcher.existsIn("other.jpg", names))
    }

    @Test
    fun truncatedMatchUsesPrefixAndSuffix() {
        assertTrue(NameMatcher.existsIn("RDT_2026\u20265728.mp4", names))
        assertFalse(NameMatcher.existsIn("RDT_2026\u20269999.mp4", names))
    }

    @Test
    fun tooShortEllipsisIsNotTruncation() {
        assertNull(NameMatcher.truncatedParts("a\u2026b"))
    }

    @Test
    fun likePatternEscapesWildcards() {
        assertEquals("RDT\\_2026%5728.mp4", NameMatcher.likePattern("RDT_2026\u20265728.mp4"))
        assertNull(NameMatcher.likePattern("photo.jpg"))
    }
}
