package com.zigh2.downloadsrescue

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * الخدمة هي «اليد» التي تقرأ تطبيق Downloads وتنقر فيه. لا تفعل شيئاً من تلقاء نفسها:
 * كل عمل يبدأ بزر من التطبيق، وهي لا تنقر إلا نصّ «Try again» وأزرار التنقل (View more).
 */
class RescueAccessibilityService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var engine: Engine? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        engine = Engine(this, scope)
        RescueHub.service = this
        RescueHub.ensureLoaded(applicationContext)
        RescueHub.update { it.copy(serviceConnected = true) }
        RescueHub.log("خدمة إمكانية الوصول تعمل")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // لا نحتاج الأحداث؛ نقرأ الشجرة عند الطلب فقط
    }

    override fun onInterrupt() {
        engine?.pause()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        engine?.pause()
        RescueHub.service = null
        RescueHub.update { it.copy(serviceConnected = false, running = false) }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    fun scan() { engine?.scan() }
    fun restore() { engine?.restore() }
    fun diagnose() { engine?.diagnose() }
    fun pause() { engine?.pause() }
}
