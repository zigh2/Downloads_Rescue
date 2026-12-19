package com.zigh2.downloadsrescue

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.view.accessibility.AccessibilityNodeInfo

/** غلاف رقيق حول عمليات إمكانية الوصول: قراءة العقد، النقر، التمرير. */
class UiDriver(private val svc: AccessibilityService) {

    data class Cell(val text: String, val node: AccessibilityNodeInfo)

    fun root(): AccessibilityNodeInfo? = svc.rootInActiveWindow

    fun activePackage(): String? = root()?.packageName?.toString()

    /** كل العقد المرئية التي لها نص. */
    fun cells(root: AccessibilityNodeInfo): List<Cell> {
        val out = ArrayList<Cell>()
        fun walk(n: AccessibilityNodeInfo?) {
            if (n == null) return
            val t = n.text?.toString()
            if (!t.isNullOrBlank() && n.isVisibleToUser) out.add(Cell(t.trim(), n))
            for (i in 0 until n.childCount) walk(n.getChild(i))
        }
        walk(root)
        return out
    }

    /** زر نصه يطابق أحد الأسماء (دون حساسية لحالة الأحرف). */
    fun findButton(labels: List<String>): AccessibilityNodeInfo? {
        val r = root() ?: return null
        return cells(r).firstOrNull { c -> labels.any { it.equals(c.text, ignoreCase = true) } }?.node
    }

    /** ينقر على أول عنصر قابل للنقر في سلسلة الآباء. */
    fun click(node: AccessibilityNodeInfo): Boolean {
        var cur: AccessibilityNodeInfo? = node
        var depth = 0
        while (cur != null && depth < 8) {
            if (cur.isClickable && cur.isEnabled) {
                return cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            cur = cur.parent
            depth++
        }
        return false
    }

    private fun findScrollable(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (n == null) return null
        if (n.isScrollable) return n
        for (i in 0 until n.childCount) {
            val f = findScrollable(n.getChild(i))
            if (f != null) return f
        }
        return null
    }

    fun scrollForward(): Boolean =
        findScrollable(root())?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) ?: false

    fun scrollBackward(): Boolean =
        findScrollable(root())?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) ?: false

    fun back(): Boolean = svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)

    /** تفريغ نصي لشجرة الواجهة الحالية للتشخيص. */
    fun dump(): String {
        val r = root() ?: return "root=null (النافذة النشطة ليست من الحزم المسموح بها)"
        val sb = StringBuilder()
        sb.append("package=").append(r.packageName).append('\n')
        fun walk(n: AccessibilityNodeInfo?, d: Int) {
            if (n == null) return
            sb.append("  ".repeat(d))
                .append(n.className)
                .append(" id=").append(n.viewIdResourceName)
                .append(" text=").append(n.text)
                .append(" desc=").append(n.contentDescription)
                .append(" click=").append(n.isClickable)
                .append(" scroll=").append(n.isScrollable)
                .append(" visible=").append(n.isVisibleToUser)
                .append('\n')
            for (i in 0 until n.childCount) walk(n.getChild(i), d + 1)
        }
        walk(r, 0)
        return sb.toString()
    }

    companion object {
        /** يفتح تطبيق Downloads. */
        fun launchDownloads(ctx: Context) {
            val base = Intent("android.intent.action.VIEW_DOWNLOADS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                ctx.startActivity(Intent(base).setPackage(Const.DOWNLOADS_UI_PKG))
            } catch (e: Exception) {
                try {
                    ctx.startActivity(base)
                } catch (e2: Exception) {
                    RescueHub.log("تعذّر فتح تطبيق Downloads: ${e2.message}")
                }
            }
        }
    }
}
