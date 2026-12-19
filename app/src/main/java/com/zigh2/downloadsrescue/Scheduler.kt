package com.zigh2.downloadsrescue

/**
 * قرارات الجدولة (نقية لتسهيل الاختبار).
 *
 * الوضع المتدرّج (الافتراضي): كلما انتهى ملف يبدأ ملف جديد، فيبقى العدد الجاري = الحد.
 * وضع الدفعات: تبدأ دفعة من N ملفات، ولا تبدأ الدفعة التالية إلا بعد انتهاء **كل** ملفات الدفعة.
 */
object Scheduler {
    /** هل نستطيع بدء ملف جديد الآن في مسار التنزيل الداخلي؟ */
    fun canStartDownload(batchMode: Boolean, active: Int, batchLaunched: Int, limit: Int): Boolean =
        if (batchMode) batchLaunched < limit else active < limit

    /** عداد الدفعة: يُصفَّر عندما ينتهي كل ما في الدفعة (لا شيء جارٍ). */
    fun nextBatchCount(batchMode: Boolean, active: Int, batchLaunched: Int): Int =
        if (batchMode && active == 0) 0 else batchLaunched

    /** عدد الخانات المتاحة لمسار «Try again» (الاستعادة). */
    fun restoreFree(batchMode: Boolean, inflight: Int, limit: Int): Int =
        if (batchMode) (if (inflight == 0) limit else 0) else (limit - inflight).coerceAtLeast(0)
}
