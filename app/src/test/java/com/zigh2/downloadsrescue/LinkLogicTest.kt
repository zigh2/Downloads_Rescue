package com.zigh2.downloadsrescue

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkLogicTest {
    private fun rec(name: String, url: String, path: String = "/s/$name") =
        DownloadRecord(name, url, "com.app", path, 100L)

    @Test
    fun mergeAddsNewRecordsAsPresent() {
        val out = LinkLogic.merge(emptyList(), listOf(rec("a.mp4", "https://h/a"))) { true }
        assertEquals(1, out.size)
        assertEquals(LinkStatus.PRESENT, out[0].status)
        assertEquals("/s/a.mp4", out[0].path)
    }

    @Test
    fun mergeMarksDeletedFilesAsNeededButKeepsTheUrl() {
        val first = LinkLogic.merge(emptyList(), listOf(rec("a.mp4", "https://h/a"))) { true }
        // الملف حُذف: لا سجل في قاعدة الوسائط ولا ملف
        val second = LinkLogic.merge(first, emptyList()) { false }
        assertEquals(1, second.size)
        assertEquals(LinkStatus.NEEDED, second[0].status)
        assertEquals("https://h/a", second[0].url)
    }

    @Test
    fun mergeKeepsFailedAndDownloadingStates() {
        val links = listOf(
            Link("f.mp4", "https://h/f", status = LinkStatus.FAILED, note = "HTTP 403"),
            Link("d.mp4", "https://h/d", status = LinkStatus.DOWNLOADING)
        )
        val out = LinkLogic.merge(links, emptyList()) { false }
        assertEquals(LinkStatus.FAILED, out[0].status)
        assertEquals(LinkStatus.DOWNLOADING, out[1].status)
    }

    @Test
    fun mergeTurnsDoneIntoPresentWhenFileExists() {
        val links = listOf(Link("a.mp4", "https://h/a", status = LinkStatus.DONE))
        assertEquals(LinkStatus.PRESENT, LinkLogic.merge(links, emptyList()) { true }[0].status)
        assertEquals(LinkStatus.NEEDED, LinkLogic.merge(links, emptyList()) { false }[0].status)
    }

    @Test
    fun nameFromUrlStripsQueryAndDecodes() {
        assertEquals("m2-res_846p.mp4", LinkLogic.nameFromUrl("https://x.redd.it/id/dl/m2-res_846p.mp4?m=DASH&s=1"))
        assertEquals("a b.jpg", LinkLogic.nameFromUrl("https://h/a%20b.jpg"))
        assertEquals("file.bin", LinkLogic.nameFromUrl("https://h/file"))
    }

    @Test
    fun parseImportReadsTxtLines() {
        val e = LinkLogic.parseImport("# c\nhttps://h/a.mp4\n\nhttps://h/b.jpg?x=1,2\n")
        assertEquals(2, e.size)
        assertEquals("a.mp4", e[0].name)
        assertEquals("https://h/b.jpg?x=1,2", e[1].url)
    }

    @Test
    fun parseImportReadsOwnCsvExport() {
        val csv = Exporter.csv(
            listOf(ExportRow("RDT_1.mp4", "موجود", "https://h/1.mp4?a=1&b=2", "com.app", "/p", 5))
        )
        val e = LinkLogic.parseImport(csv)
        assertEquals(1, e.size)
        assertEquals("RDT_1.mp4", e[0].name)
        assertEquals("https://h/1.mp4?a=1&b=2", e[0].url)
    }

    @Test
    fun addImportedSkipsDuplicateUrlsAndUniquifiesNames() {
        val existing = listOf(Link("a.mp4", "https://h/old"))
        val entries = listOf(
            ImportEntry("a.mp4", "https://h/new1"),
            ImportEntry("a.mp4", "https://h/new2"),
            ImportEntry("z.mp4", "https://h/old")
        )
        val (out, added) = LinkLogic.addImported(existing, entries)
        assertEquals(2, added)
        assertEquals(listOf("a.mp4", "a (2).mp4", "a (3).mp4"), out.map { it.name })
        assertTrue(out.drop(1).all { it.status == LinkStatus.NEEDED })
    }
}
