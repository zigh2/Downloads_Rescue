package com.zigh2.downloadsrescue

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** حفظ بسيط: عدد التنزيلات المتزامنة في SharedPreferences، والعناصر في ملف JSON. */
class Store(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("rescue", Context.MODE_PRIVATE)
    private val file = File(ctx.filesDir, "items.json")

    var concurrency: Int
        get() = prefs.getInt("concurrency", Const.DEFAULT_CONCURRENCY)
            .coerceIn(Const.MIN_CONCURRENCY, Const.MAX_CONCURRENCY)
        set(v) {
            prefs.edit().putInt("concurrency", v.coerceIn(Const.MIN_CONCURRENCY, Const.MAX_CONCURRENCY)).apply()
        }

    var batchMode: Boolean
        get() = prefs.getBoolean("batchMode", false)
        set(v) {
            prefs.edit().putBoolean("batchMode", v).apply()
        }

    fun saveItems(items: List<Item>) {
        try {
            val arr = JSONArray()
            for (i in items) {
                arr.put(
                    JSONObject()
                        .put("t", i.title)
                        .put("s", i.status.name)
                        .put("a", i.attempts)
                        .put("n", i.note)
                )
            }
            val tmp = File(file.path + ".tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(file)) file.writeText(arr.toString())
        } catch (e: Exception) {
            // الحفظ اختياري: نتجاهل الفشل
        }
    }

    fun loadItems(): List<Item> {
        return try {
            if (!file.exists()) {
                emptyList()
            } else {
                val arr = JSONArray(file.readText())
                (0 until arr.length()).map { k ->
                    val o = arr.getJSONObject(k)
                    val st = runCatching { ItemStatus.valueOf(o.getString("s")) }.getOrDefault(ItemStatus.MISSING)
                    Item(
                        title = o.getString("t"),
                        // ما كان قيد التنزيل عند إغلاق التطبيق يُعاد فحصه
                        status = if (st == ItemStatus.INFLIGHT) ItemStatus.MISSING else st,
                        attempts = o.optInt("a", 0),
                        note = o.optString("n", "")
                    )
                }
            }
        } catch (e: Exception) {
            emptyList()
        }
    }
}
