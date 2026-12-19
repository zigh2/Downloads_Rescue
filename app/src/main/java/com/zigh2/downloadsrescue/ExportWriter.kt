package com.zigh2.downloadsrescue

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** يكتب ملفات التصدير في Documents/DownloadsRescue. */
object ExportWriter {
    @Suppress("DEPRECATION")
    private fun dir(): File {
        val d = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "DownloadsRescue")
        d.mkdirs()
        return d
    }

    private fun stamp(): String = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    private fun json(rows: List<ExportRow>): String {
        val arr = JSONArray()
        for (r in rows) {
            arr.put(
                JSONObject()
                    .put("name", r.name)
                    .put("status", r.status)
                    .put("url", r.url)
                    .put("owner", r.owner)
                    .put("path", r.path)
                    .put("size_bytes", r.size)
            )
        }
        return arr.toString(2)
    }

    /** يكتب csv وtxt وjson ويعيد وصف المكان. */
    fun writeAll(ctx: Context, rows: List<ExportRow>): String {
        val d = dir()
        val base = "downloads_export_" + stamp()
        val files = listOf(
            File(d, "$base.csv") to Exporter.csv(rows),
            File(d, "$base.txt") to Exporter.txt(rows),
            File(d, "$base.json") to json(rows)
        )
        for ((f, text) in files) f.writeText(text, Charsets.UTF_8)
        MediaScannerConnection.scanFile(ctx, files.map { it.first.absolutePath }.toTypedArray(), null, null)
        return d.absolutePath + "/" + base + ".(csv|txt|json)"
    }

    fun writeText(ctx: Context, name: String, text: String): String {
        val f = File(dir(), name)
        f.writeText(text, Charsets.UTF_8)
        MediaScannerConnection.scanFile(ctx, arrayOf(f.absolutePath), null, null)
        return f.absolutePath
    }

    fun nowStamp(): String = stamp()
}
