package com.zigh2.downloadsrescue

import android.os.PowerManager
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * محرك الفحص والاستعادة. يعمل داخل خدمة إمكانية الوصول:
 *  1) الفحص: أسماء الموجود من قاعدة الوسائط، وأسماء قائمة Downloaded من الواجهة.
 *  2) الاستعادة: يضغط «Try again» على المحذوف فقط، ويُبقي عدد التنزيلات الجارية ضمن الحد.
 */
class Engine(
    private val svc: RescueAccessibilityService,
    private val scope: CoroutineScope
) {
    private enum class Outcome { OK, OPENED, NO_DIALOG }

    private val ui = UiDriver(svc)
    private val media = MediaIndex(svc)
    private val store = Store(svc)
    private val hub = RescueHub

    private var job: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var needTop = true

    // ---------------------------------------------------------------- واجهة عامة

    fun scan() = launchJob { doScan() }

    fun restore() = launchJob {
        if (!doScan()) return@launchJob
        doRestore()
    }

    fun diagnose() = launchJob {
        phase("تشخيص الواجهة: انتقل للشاشة المطلوبة خلال 5 ثوانٍ…")
        if (!ensureUi()) {
            hub.log("لم أصل لتطبيق Downloads")
            return@launchJob
        }
        delay(5000)
        val text = ui.dump()
        val path = withContext(Dispatchers.IO) {
            ExportWriter.writeText(svc, "ui_dump_" + ExportWriter.nowStamp() + ".txt", text)
        }
        hub.log("حُفظ تفريغ الواجهة: $path")
        phase("جاهز")
    }

    fun pause() {
        job?.cancel()
        phase("متوقف مؤقتاً")
    }

    // ---------------------------------------------------------------- إدارة المهمة

    private fun launchJob(block: suspend () -> Unit) {
        if (job?.isActive == true) {
            hub.log("هناك مهمة تعمل بالفعل")
            return
        }
        hub.update { it.copy(running = true) }
        acquireWake()
        job = scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                hub.log("أُوقفت المهمة")
                throw e
            } catch (e: Exception) {
                hub.log("خطأ: ${e.message}")
            } finally {
                releaseWake()
                hub.update { it.copy(running = false) }
                store.saveItems(hub.state.value.items)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun acquireWake() {
        try {
            val pm = svc.getSystemService(PowerManager::class.java)
            val wl = pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ON_AFTER_RELEASE,
                "DownloadsRescue:run"
            )
            wl.acquire(8 * 60 * 60 * 1000L)
            wakeLock = wl
        } catch (e: Exception) {
            hub.log("تعذّر إبقاء الشاشة مضاءة: ${e.message}")
        }
    }

    private fun releaseWake() {
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (e: Exception) {
            // لا شيء
        }
        wakeLock = null
    }

    private fun phase(text: String) {
        hub.update { it.copy(phase = text) }
        Notifier.show(svc, text)
    }

    // ---------------------------------------------------------------- مساعدات الواجهة

    private suspend fun waitFor(timeoutMs: Long, step: Long = 250, cond: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            if (cond()) return true
            delay(step)
        }
        return cond()
    }

    private suspend fun <T : Any> waitNode(timeoutMs: Long, f: () -> T?): T? {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            val v = f()
            if (v != null) return v
            delay(250)
        }
        return f()
    }

    /** يتأكد أن Downloads في الواجهة؛ وإن كنت تنظر لتطبيقنا ينتظر بدل أن يسحبك بعيداً. */
    private suspend fun ensureUi(): Boolean {
        var tries = 0
        while (true) {
            when (ui.activePackage()) {
                Const.DOWNLOADS_UI_PKG -> return true
                svc.packageName -> delay(1500)
                else -> {
                    if (tries++ >= 3) return false
                    UiDriver.launchDownloads(svc)
                    delay(1800)
                }
            }
        }
    }

    private fun readVisible(): List<UiDriver.Cell> {
        val r = ui.root() ?: return emptyList()
        if (r.packageName?.toString() != Const.DOWNLOADS_UI_PKG) return emptyList()
        return ui.cells(r).filter { TitleFilter.isTitle(it.text) }
    }

    /** يصل إلى شاشة Downloaded (بعد «View more» إن لزم). */
    private suspend fun openDownloadedList(): Boolean {
        if (!ensureUi()) return false
        delay(600)
        repeat(4) {
            val more = ui.findButton(Const.VIEW_MORE)
            if (more != null) {
                ui.click(more)
                delay(1000)
            } else if (readVisible().isNotEmpty()) {
                return true
            } else {
                delay(700)
            }
        }
        return ui.findButton(Const.VIEW_MORE) == null && readVisible().isNotEmpty()
    }

    private suspend fun scrollTop() {
        var n = 0
        while (n < 400 && ui.scrollBackward()) {
            n++
            delay(60)
        }
        delay(300)
    }

    // ---------------------------------------------------------------- الفحص

    private suspend fun doScan(): Boolean {
        phase("قراءة قاعدة الوسائط…")
        val pair = try {
            withContext(Dispatchers.IO) { media.existingNames() to media.records() }
        } catch (e: SecurityException) {
            hub.log("تنقص صلاحية الوصول لكل الملفات")
            phase("تنقص صلاحية الملفات")
            return false
        }
        val names = pair.first
        val recs = pair.second
        hub.update { it.copy(existingCount = names.size, records = recs.size) }
        withContext(Dispatchers.IO) { LinkBook.syncWith(svc, recs, names) }

        phase("فتح قائمة Downloaded…")
        if (!openDownloadedList()) {
            hub.log("تعذّر الوصول لقائمة Downloaded (جرّب زر التشخيص)")
            phase("تعذّر فتح القائمة")
            return false
        }
        phase("قراءة القائمة…")
        val titles = readAllTitles()
        if (titles.isEmpty()) {
            hub.log("لم أجد عناوين ملفات (جرّب زر التشخيص)")
            phase("القائمة فارغة")
            return false
        }

        val old = hub.state.value.items.associateBy { it.title }
        val items = titles.map { t ->
            val prev = old[t]
            val exists = NameMatcher.existsIn(t, names)
            val status = when {
                exists && prev != null &&
                    (prev.status == ItemStatus.INFLIGHT || prev.status == ItemStatus.RESTORED) -> ItemStatus.RESTORED
                exists -> ItemStatus.EXISTS
                prev != null && prev.status == ItemStatus.FAILED -> ItemStatus.FAILED
                else -> ItemStatus.MISSING
            }
            Item(title = t, status = status, attempts = prev?.attempts ?: 0, note = prev?.note ?: "")
        }
        hub.update { it.copy(items = items, uiTitles = items.size) }
        store.saveItems(items)
        val missing = items.count { it.status == ItemStatus.MISSING }
        hub.log("الفحص: ${items.size} في القائمة، ${items.size - missing} موجود، $missing محذوف")
        phase("اكتمل الفحص: $missing محذوف من ${items.size}")
        return true
    }

    private suspend fun readAllTitles(): List<String> {
        val seen = LinkedHashSet<String>()
        scrollTop()
        var stable = 0
        var guard = 0
        while (guard < 800 && stable < 3) {
            guard++
            if (!ensureUi()) break
            val before = seen.size
            for (c in readVisible()) seen.add(c.text)
            val moved = ui.scrollForward()
            delay(450)
            if (!moved || seen.size == before) stable++ else stable = 0
            if (guard % 5 == 0) hub.update { it.copy(uiTitles = seen.size) }
        }
        hub.update { it.copy(uiTitles = seen.size) }
        return seen.toList()
    }

    // ---------------------------------------------------------------- الاستعادة

    private fun item(title: String): Item? = hub.state.value.items.firstOrNull { it.title == title }

    private fun setStatus(
        title: String,
        status: ItemStatus,
        attempts: Int? = null,
        note: String? = null,
        started: Long? = null
    ) {
        hub.update { s ->
            s.copy(
                items = s.items.map {
                    if (it.title == title) {
                        it.copy(
                            status = status,
                            attempts = attempts ?: it.attempts,
                            note = note ?: it.note,
                            startedAt = started ?: it.startedAt
                        )
                    } else it
                }
            )
        }
    }

    private fun progress(inflightCount: Int) {
        val items = hub.state.value.items
        val restored = items.count { it.status == ItemStatus.RESTORED }
        val left = items.count { it.status == ItemStatus.MISSING }
        val failed = items.count { it.status == ItemStatus.FAILED }
        phase("استعادة: مستعاد $restored | جارٍ $inflightCount | متبقٍ $left | فشل $failed")
    }

    private suspend fun doRestore() {
        val inflight = LinkedHashMap<String, Long>()
        var idle = 0
        needTop = true
        while (true) {
            reconcile(inflight)
            val state = hub.state.value
            val pending = state.items
                .filter { it.status == ItemStatus.MISSING && it.attempts < Const.MAX_ATTEMPTS }
                .map { it.title }
            progress(inflight.size)
            if (pending.isEmpty() && inflight.isEmpty()) break

            val free = Scheduler.restoreFree(state.batchMode, inflight.size, state.concurrency)
            if (pending.isNotEmpty() && free > 0) {
                val started = restorePass(pending.toMutableSet(), inflight, free)
                if (started == 0 && inflight.isEmpty()) {
                    idle++
                    if (idle >= 2) {
                        markUnreachable()
                        break
                    }
                } else {
                    idle = 0
                }
            }
            delay(2500)
        }
        val items = hub.state.value.items
        val restored = items.count { it.status == ItemStatus.RESTORED }
        val bad = items.count { it.status == ItemStatus.FAILED || it.status == ItemStatus.UNREACHABLE }
        hub.log("انتهت الاستعادة: $restored مستعاد، $bad لم يُستعد")
        phase("انتهت الاستعادة: $restored مستعاد، $bad لم يُستعد")
    }

    /** يحرّر الخانات: ما اكتمل تنزيله أو انتهت مهلته. */
    private suspend fun reconcile(inflight: MutableMap<String, Long>) {
        if (inflight.isEmpty()) return
        val now = System.currentTimeMillis()
        var restoredAny = false
        for ((title, started) in inflight.toList()) {
            val exists = withContext(Dispatchers.IO) { media.exists(title) }
            if (exists) {
                setStatus(title, ItemStatus.RESTORED, note = "")
                inflight.remove(title)
                restoredAny = true
                hub.log("✓ $title")
            } else if (now - started > Const.INFLIGHT_TIMEOUT_MS) {
                val a = item(title)?.attempts ?: Const.MAX_ATTEMPTS
                setStatus(
                    title,
                    if (a >= Const.MAX_ATTEMPTS) ItemStatus.FAILED else ItemStatus.MISSING,
                    note = "انتهت المهلة"
                )
                inflight.remove(title)
                hub.log("✗ مهلة: $title")
            }
        }
        store.saveItems(hub.state.value.items)
        if (restoredAny) {
            // الملف العائد صار له رابط في قاعدة الوسائط: ندخله في اللقطة الدائمة
            withContext(Dispatchers.IO) {
                try {
                    LinkBook.sync(svc)
                } catch (e: Exception) {
                    // نتجاهل: تبقى اللقطة السابقة
                }
            }
        }
    }

    private fun markUnreachable() {
        hub.update { s ->
            s.copy(
                items = s.items.map {
                    if (it.status == ItemStatus.MISSING && it.attempts < Const.MAX_ATTEMPTS) {
                        it.copy(status = ItemStatus.UNREACHABLE, note = "لم يظهر في القائمة")
                    } else it
                }
            )
        }
    }

    /**
     * يمرّ على القائمة ويضغط «Try again» على المحذوف حتى تمتلئ الخانات الحرة.
     * يعيد عدد ما بدأه.
     */
    private suspend fun restorePass(
        pending: MutableSet<String>,
        inflight: MutableMap<String, Long>,
        freeInit: Int
    ): Int {
        var free = freeInit
        var started = 0
        if (!openDownloadedList()) {
            hub.log("تعذّر الوصول لقائمة Downloaded")
            needTop = true
            return 0
        }
        if (needTop) {
            scrollTop()
            needTop = false
        }
        var guard = 0
        var endHits = 0
        while (guard < 3000 && free > 0 && pending.isNotEmpty()) {
            guard++
            if (!ensureUi()) {
                hub.log("فُقد تطبيق Downloads")
                needTop = true
                break
            }
            val target = readVisible().firstOrNull { it.text in pending }
            if (target != null) {
                val title = target.text
                pending.remove(title)
                when (restart(target)) {
                    Outcome.OK -> {
                        val a = (item(title)?.attempts ?: 0) + 1
                        setStatus(title, ItemStatus.INFLIGHT, attempts = a, started = System.currentTimeMillis())
                        inflight[title] = System.currentTimeMillis()
                        free--
                        started++
                        hub.log("↻ $title")
                    }
                    Outcome.OPENED -> {
                        setStatus(title, ItemStatus.EXISTS, note = "كان موجوداً")
                        hub.log("• موجود أصلاً: $title")
                    }
                    Outcome.NO_DIALOG -> {
                        val a = (item(title)?.attempts ?: 0) + 1
                        setStatus(
                            title,
                            if (a >= Const.MAX_ATTEMPTS) ItemStatus.FAILED else ItemStatus.MISSING,
                            attempts = a,
                            note = "لم تظهر نافذة Try again"
                        )
                        hub.log("؟ لا نافذة: $title")
                    }
                }
                store.saveItems(hub.state.value.items)
                endHits = 0
                continue
            }
            val moved = ui.scrollForward()
            delay(450)
            if (!moved) {
                endHits++
                if (endHits >= 2) {
                    needTop = true
                    break
                }
            } else {
                endHits = 0
            }
        }
        return started
    }

    /** ينقر على العنصر؛ إن ظهرت نافذة الملف المحذوف يضغط «Try again» وحدها. */
    private suspend fun restart(cell: UiDriver.Cell): Outcome {
        if (!ui.click(cell.node)) return Outcome.NO_DIALOG
        delay(700)
        val btn = waitNode(3500) { ui.findButton(Const.TRY_AGAIN) }
        if (btn != null) {
            val ok = ui.click(btn)
            delay(900)
            return if (ok) Outcome.OK else Outcome.NO_DIALOG
        }
        if (ui.activePackage() != Const.DOWNLOADS_UI_PKG) {
            // فُتح الملف في تطبيق آخر: كان موجوداً. نعود.
            var n = 0
            while (n < 4 && ui.activePackage() != Const.DOWNLOADS_UI_PKG) {
                ui.back()
                delay(900)
                n++
            }
            needTop = true
            return Outcome.OPENED
        }
        return Outcome.NO_DIALOG
    }
}
