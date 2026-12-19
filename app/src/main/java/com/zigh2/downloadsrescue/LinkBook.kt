package com.zigh2.downloadsrescue

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** اللقطة الدائمة للروابط: حفظ في links.json ومزامنة مع قاعدة الوسائط. */
object LinkBook {
    private fun file(ctx: Context) = File(ctx.filesDir, "links.json")

    @Synchronized
    fun load(ctx: Context): List<Link> {
        return try {
            val f = file(ctx)
            if (!f.exists()) {
                emptyList()
            } else {
                val arr = JSONArray(f.readText())
                (0 until arr.length()).map { k ->
                    val o = arr.getJSONObject(k)
                    val st = runCatching { LinkStatus.valueOf(o.getString("s")) }.getOrDefault(LinkStatus.NEEDED)
                    Link(
                        name = o.getString("n"),
                        url = o.getString("u"),
                        path = o.optString("p", ""),
                        owner = o.optString("o", ""),
                        size = o.optLong("z", 0L),
                        // ما كان جارياً عند إغلاق التطبيق يعود إلى الانتظار
                        status = if (st == LinkStatus.DOWNLOADING) LinkStatus.NEEDED else st,
                        attempts = o.optInt("a", 0),
                        note = o.optString("t", "")
                    )
                }
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun save(ctx: Context, links: List<Link>) {
        try {
            val arr = JSONArray()
            for (l in links) {
                arr.put(
                    JSONObject()
                        .put("n", l.name).put("u", l.url).put("p", l.path).put("o", l.owner)
                        .put("z", l.size).put("s", l.status.name).put("a", l.attempts).put("t", l.note)
                )
            }
            val f = file(ctx)
            val tmp = File(f.path + ".tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(f)) f.writeText(arr.toString())
        } catch (e: Exception) {
            // الحفظ اختياري
        }
    }

    fun fileExists(l: Link, names: Set<String>): Boolean {
        if (l.path.isNotBlank()) {
            val f = File(l.path)
            return f.isFile && f.length() > 0
        }
        return l.name in names
    }

    fun syncWith(ctx: Context, recs: List<DownloadRecord>, names: Set<String>): List<Link> {
        RescueHub.update { s -> s.copy(links = LinkLogic.merge(s.links, recs) { fileExists(it, names) }) }
        val links = RescueHub.state.value.links
        save(ctx, links)
        return links
    }

    /** مزامنة كاملة (قد ترمي SecurityException إن غابت صلاحية الملفات). */
    fun sync(ctx: Context): List<Link> {
        val m = MediaIndex(ctx)
        return syncWith(ctx, m.records(), m.existingNames())
    }
}
