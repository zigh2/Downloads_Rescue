package com.zigh2.downloadsrescue

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** نقطة اتصال بين الواجهة والخدمة: الحالة المشتركة والسجل. */
object RescueHub {
    val state = MutableStateFlow(RescueState())

    @Volatile
    var service: RescueAccessibilityService? = null

    private var loaded = false

    fun update(f: (RescueState) -> RescueState) {
        state.update(f)
    }

    fun ensureLoaded(ctx: Context) {
        if (loaded) return
        loaded = true
        val store = Store(ctx.applicationContext)
        val items = store.loadItems()
        val links = LinkBook.load(ctx.applicationContext)
        state.update {
            it.copy(
                items = items,
                uiTitles = items.size,
                concurrency = store.concurrency,
                batchMode = store.batchMode,
                links = links
            )
        }
    }

    fun setConcurrency(ctx: Context, n: Int) {
        val v = n.coerceIn(Const.MIN_CONCURRENCY, Const.MAX_CONCURRENCY)
        Store(ctx.applicationContext).concurrency = v
        state.update { it.copy(concurrency = v) }
    }

    fun setBatchMode(ctx: Context, on: Boolean) {
        Store(ctx.applicationContext).batchMode = on
        state.update { it.copy(batchMode = on) }
    }

    fun log(msg: String) {
        val line = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date()) + "  " + msg
        state.update { it.copy(log = (listOf(line) + it.log).take(80)) }
    }

    fun setProgress(url: String, name: String, done: Long, total: Long) {
        state.update { s ->
            val cur = ActiveDl(url, name, done, total)
            val list = if (s.active.any { it.url == url }) s.active.map { if (it.url == url) cur else it } else s.active + cur
            s.copy(active = list)
        }
    }

    fun clearProgress(url: String) {
        state.update { s -> s.copy(active = s.active.filter { it.url != url }) }
    }
}
