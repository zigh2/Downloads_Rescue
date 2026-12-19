package com.zigh2.downloadsrescue

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.MediaScannerConnection
import android.os.Environment
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/**
 * المحمّل الداخلي: خدمة أمامية تنزّل الروابط «المفقودة» من اللقطة،
 * بعدد متزامن يحدده المستخدم (الافتراضي 3) والباقي بالانتظار.
 * لا تحتاج إبقاء أي شاشة ظاهرة.
 */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var manager: Job? = null
    private var doneThisRun = 0
    private var failedThisRun = 0
    private var totalThisRun = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            if (manager?.isActive == true) manager?.cancel() else stopSelf()
            return START_NOT_STICKY
        }
        startFg("جارٍ التحضير…", 0, 0)
        if (manager?.isActive != true) {
            manager = scope.launch { runQueue() }
        }
        return START_NOT_STICKY
    }

    /** أندرويد 15 يحدّ خدمات dataSync بنحو 6 ساعات: نتوقف بسلام ويمكن الاستئناف بالزر. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        RescueHub.log("بلغ النظام حد وقت الخدمة الأمامية؛ أُوقف التنزيل، اضغط «تنزيل المفقود» للاستئناف")
        manager?.cancel()
    }

    override fun onDestroy() {
        scope.coroutineContext[Job]?.cancel()
        super.onDestroy()
    }

    // ------------------------------------------------------------- الطابور

    private suspend fun runQueue() {
        RescueHub.update { it.copy(dlRunning = true) }
        doneThisRun = 0
        failedThisRun = 0
        totalThisRun = RescueHub.state.value.links.count { it.status == LinkStatus.NEEDED }
        RescueHub.log("بدء التنزيل الداخلي: $totalThisRun ملف")
        try {
            coroutineScope {
                val active = HashMap<String, Job>()
                var batchLaunched = 0
                var lastNotif = 0L
                while (isActive) {
                    active.entries.removeAll { it.value.isCompleted }
                    val st = RescueHub.state.value
                    batchLaunched = Scheduler.nextBatchCount(st.batchMode, active.size, batchLaunched)
                    val next = st.links.firstOrNull { it.status == LinkStatus.NEEDED && it.url !in active }
                    if (next != null && Scheduler.canStartDownload(st.batchMode, active.size, batchLaunched, st.concurrency)) {
                        batchLaunched++
                        setLink(next.url) { it.copy(status = LinkStatus.DOWNLOADING, note = "", attempts = it.attempts + 1) }
                        active[next.url] = launch { download(next) }
                        continue
                    }
                    if (next == null && active.isEmpty()) break
                    val now = SystemClock.uptimeMillis()
                    if (now - lastNotif > 1500) {
                        notifyProgress(active.size)
                        lastNotif = now
                    }
                    delay(400)
                }
            }
        } finally {
            RescueHub.update { s ->
                s.copy(
                    links = s.links.map {
                        if (it.status == LinkStatus.DOWNLOADING) it.copy(status = LinkStatus.NEEDED) else it
                    },
                    dlRunning = false,
                    active = emptyList()
                )
            }
            persist()
            RescueHub.log("انتهى التنزيل الداخلي: مكتمل $doneThisRun، فشل $failedThisRun")
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private suspend fun download(link: Link) {
        val target = targetFile(link)
        try {
            if (target.isFile && target.length() > 0) {
                finish(link, target, "كان موجوداً")
                return
            }
            val ctx = currentCoroutineContext()
            var attempt = 0
            while (true) {
                attempt++
                val r = Downloader.fetch(link.url, target, { ctx.isActive }) { done, total ->
                    RescueHub.setProgress(link.url, link.name, done, total)
                }
                when (r) {
                    is Downloader.Result.Ok -> {
                        finish(link, target, "")
                        return
                    }
                    is Downloader.Result.Stopped -> {
                        setLink(link.url) { it.copy(status = LinkStatus.NEEDED) }
                        return
                    }
                    is Downloader.Result.Fail -> {
                        fail(link, r.msg)
                        return
                    }
                    is Downloader.Result.Retry -> {
                        if (attempt >= 4) {
                            fail(link, r.msg)
                            return
                        }
                        delay(attempt * 3000L)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(link, e.message ?: e.javaClass.simpleName)
        } finally {
            RescueHub.clearProgress(link.url)
        }
    }

    private fun targetFile(link: Link): File {
        if (link.path.isNotBlank()) return File(link.path)
        @Suppress("DEPRECATION")
        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        return File(dir, LinkLogic.safeName(link.name))
    }

    private fun setLink(url: String, f: (Link) -> Link) {
        RescueHub.update { s -> s.copy(links = s.links.map { if (it.url == url) f(it) else it }) }
    }

    private fun finish(link: Link, target: File, note: String) {
        MediaScannerConnection.scanFile(this, arrayOf(target.path), null, null)
        setLink(link.url) {
            it.copy(
                status = LinkStatus.DONE,
                note = note,
                path = if (it.path.isBlank()) target.path else it.path
            )
        }
        doneThisRun++
        RescueHub.log("✓ ${link.name}")
        persist()
    }

    private fun fail(link: Link, msg: String) {
        setLink(link.url) { it.copy(status = LinkStatus.FAILED, note = msg) }
        failedThisRun++
        RescueHub.log("✗ ${link.name}: $msg")
        persist()
    }

    private fun persist() {
        LinkBook.save(this, RescueHub.state.value.links)
    }

    // ------------------------------------------------------------- الإشعار

    private fun buildNotification(text: String, done: Int, total: Int): Notification {
        val stop = PendingIntent.getService(
            this, 1, Intent(this, DownloadService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val b = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("التنزيل الداخلي")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel), "إيقاف", stop
                ).build()
            )
        if (total > 0) b.setProgress(total, done.coerceAtMost(total), false)
        return b.build()
    }

    private fun startFg(text: String, done: Int, total: Int) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "التنزيل الداخلي", NotificationManager.IMPORTANCE_LOW))
        ServiceCompat.startForeground(
            this, NOTIF_ID, buildNotification(text, done, total), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )
    }

    private fun notifyProgress(activeCount: Int) {
        val text = "جارٍ $activeCount | مكتمل $doneThisRun من $totalThisRun | فشل $failedThisRun"
        getSystemService(NotificationManager::class.java)
            .notify(NOTIF_ID, buildNotification(text, doneThisRun + failedThisRun, totalThisRun))
    }

    companion object {
        const val ACTION_STOP = "com.zigh2.downloadsrescue.STOP"
        private const val CHANNEL = "downloads"
        private const val NOTIF_ID = 2

        fun start(ctx: Context) {
            ContextCompat.startForegroundService(ctx, Intent(ctx, DownloadService::class.java))
        }

        fun stop(ctx: Context) {
            try {
                ctx.startService(Intent(ctx, DownloadService::class.java).setAction(ACTION_STOP))
            } catch (e: Exception) {
                // الخدمة غير شغّالة
            }
        }
    }
}
