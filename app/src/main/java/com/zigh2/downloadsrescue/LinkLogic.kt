package com.zigh2.downloadsrescue

import java.net.URLDecoder

/** منطق اللقطة والاستيراد (بلا اعتماد على أندرويد لتسهيل الاختبار). */
object LinkLogic {
    private val badChars = Regex("""[\\/:*?"<>|\u0000-\u001F]""")
    private val urlRe = Regex("""^https?://\S+$""", RegexOption.IGNORE_CASE)
    private val hasExt = Regex("""\.[A-Za-z0-9]{1,6}$""")

    fun safeName(s: String): String {
        val t = s.replace(badChars, "_").trim().trim('.')
        return if (t.isBlank()) "file" else t.take(150)
    }

    fun nameFromUrl(url: String): String {
        val noQuery = url.substringBefore('#').substringBefore('?')
        var seg = noQuery.trimEnd('/').substringAfterLast('/')
        seg = try {
            URLDecoder.decode(seg, "UTF-8")
        } catch (e: Exception) {
            seg
        }
        val name = safeName(if (seg.isBlank()) "download" else seg)
        return if (hasExt.containsMatchIn(name)) name else "$name.bin"
    }

    /** «a.mp4» مع 2 تصبح «a (2).mp4». */
    fun withSuffix(name: String, n: Int): String {
        val dot = name.lastIndexOf('.')
        return if (dot > 0) name.substring(0, dot) + " ($n)" + name.substring(dot) else "$name ($n)"
    }

    fun parseCsvLine(line: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < line.length && line[i + 1] == '"') {
                        sb.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    sb.append(c)
                }
            } else if (c == '"') {
                inQuotes = true
            } else if (c == ',') {
                out.add(sb.toString())
                sb.setLength(0)
            } else {
                sb.append(c)
            }
            i++
        }
        out.add(sb.toString())
        return out
    }

    /** يقرأ TXT (رابط في كل سطر) أو CSV (مثل ملف التصدير: name,status,url,...). */
    fun parseImport(text: String): List<ImportEntry> {
        val out = ArrayList<ImportEntry>()
        for (raw in text.removePrefix("\uFEFF").lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            if (urlRe.matches(line)) {
                out.add(ImportEntry(nameFromUrl(line), line))
                continue
            }
            val fields = parseCsvLine(line).map { it.trim() }
            val idx = fields.indexOfFirst { urlRe.matches(it) }
            if (idx < 0) continue
            val url = fields[idx]
            val first = fields[0]
            val name = if (idx != 0 && first.isNotBlank() && first.lowercase() != "name") {
                safeName(first)
            } else {
                nameFromUrl(url)
            }
            out.add(ImportEntry(name, url))
        }
        return out
    }

    /** يضيف المستورد كروابط «مفقودة» بأسماء فريدة، ويتخطى الروابط المكررة. */
    fun addImported(existing: List<Link>, entries: List<ImportEntry>): Pair<List<Link>, Int> {
        val urls = existing.map { it.url }.toHashSet()
        val used = existing.map { it.name.lowercase() }.toHashSet()
        val out = ArrayList<Link>(existing)
        var added = 0
        for (e in entries) {
            if (!urls.add(e.url)) continue
            val base = safeName(e.name)
            var name = base
            var n = 2
            while (!used.add(name.lowercase())) {
                name = withSuffix(base, n)
                n++
            }
            out.add(Link(name = name, url = e.url, status = LinkStatus.NEEDED))
            added++
        }
        return out to added
    }

    /**
     * يدمج سجلات قاعدة الوسائط في اللقطة (المفتاح: الرابط)، ثم يحدّث الحالة:
     * الموجود → PRESENT، غير الموجود → NEEDED (إلا الجاري والفاشل).
     */
    fun merge(existing: List<Link>, records: List<DownloadRecord>, exists: (Link) -> Boolean): List<Link> {
        val byUrl = LinkedHashMap<String, Link>()
        for (l in existing) byUrl[l.url] = l
        for (r in records) {
            if (r.url.isBlank()) continue
            val old = byUrl[r.url]
            byUrl[r.url] = if (old == null) {
                Link(name = r.name, url = r.url, path = r.path, owner = r.owner, size = r.size)
            } else {
                old.copy(
                    name = r.name.ifBlank { old.name },
                    path = r.path.ifBlank { old.path },
                    owner = r.owner.ifBlank { old.owner },
                    size = if (r.size > 0) r.size else old.size
                )
            }
        }
        return byUrl.values.map { l ->
            when {
                l.status == LinkStatus.DOWNLOADING -> l
                exists(l) -> l.copy(status = LinkStatus.PRESENT, note = "")
                l.status == LinkStatus.FAILED -> l
                else -> l.copy(status = LinkStatus.NEEDED)
            }
        }
    }
}
