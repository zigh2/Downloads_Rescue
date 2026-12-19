package com.zigh2.downloadsrescue

import android.content.Context
import android.net.Uri
import android.provider.MediaStore

/**
 * قراءة قاعدة الوسائط (MediaStore) للمستخدم الحالي:
 * أسماء الملفات الموجودة، وروابط المصدر (download_uri) حيث توجد.
 */
class MediaIndex(private val ctx: Context) {
    private val uri: Uri = MediaStore.Files.getContentUri("external")

    /** كل أسماء الملفات الموجودة. يرمي SecurityException إن غابت الصلاحية. */
    fun existingNames(): Set<String> {
        val out = HashSet<String>()
        ctx.contentResolver.query(uri, arrayOf("_display_name"), null, null, null)?.use { c ->
            while (c.moveToNext()) {
                c.getString(0)?.let { out.add(it) }
            }
        }
        return out
    }

    /** هل الملف موجود فعلاً (وحجمه أكبر من صفر)؟ يدعم العناوين المقتطعة. */
    fun exists(title: String): Boolean {
        val like = NameMatcher.likePattern(title)
        val selection: String
        val args: Array<String>
        if (like != null) {
            selection = "_display_name LIKE ? ESCAPE '\\' AND _size > 0"
            args = arrayOf(like)
        } else {
            selection = "_display_name = ? AND _size > 0"
            args = arrayOf(title)
        }
        ctx.contentResolver.query(uri, arrayOf("_id"), selection, args, null)?.use { return it.count > 0 }
        return false
    }

    /** السجلات التي لها رابط مصدر. */
    fun records(): List<DownloadRecord> {
        val out = ArrayList<DownloadRecord>()
        try {
            val proj = arrayOf("_display_name", "download_uri", "owner_package_name", "_data", "_size")
            ctx.contentResolver.query(uri, proj, "download_uri IS NOT NULL", null, "_display_name ASC")?.use { c ->
                while (c.moveToNext()) {
                    out.add(
                        DownloadRecord(
                            name = c.getString(0) ?: "",
                            url = c.getString(1) ?: "",
                            owner = c.getString(2) ?: "",
                            path = c.getString(3) ?: "",
                            size = c.getLong(4)
                        )
                    )
                }
            }
        } catch (e: SecurityException) {
            throw e
        } catch (e: Exception) {
            // أعمدة غير متاحة في إصدارات قديمة: نعيد ما جمعناه
        }
        return out
    }
}
