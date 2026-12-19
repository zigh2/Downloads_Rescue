package com.zigh2.downloadsrescue

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExporterTest {
    private val rows = listOf(
        ExportRow("a \"x\".mp4", "موجود", "https://h/a.mp4?x=1&y=2", "com.app", "/p/a.mp4", 10),
        ExportRow("b.mp4", "محذوف", "", "", "", 0)
    )

    @Test
    fun csvQuotesAndHasBomAndHeader() {
        val csv = Exporter.csv(rows)
        assertTrue(csv.startsWith("\uFEFFname,status,url,owner,path,size_bytes\r\n"))
        assertTrue(csv.contains("\"a \"\"x\"\".mp4\""))
        assertTrue(csv.contains("\"https://h/a.mp4?x=1&y=2\""))
    }

    @Test
    fun txtListsOnlyUrls() {
        assertEquals("https://h/a.mp4?x=1&y=2\n", Exporter.txt(rows))
    }
}
