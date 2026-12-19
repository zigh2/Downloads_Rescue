package com.zigh2.downloadsrescue

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SchedulerTest {
    @Test
    fun rollingModeRefillsAsSoonAsOneFinishes() {
        // حد 3، ملف واحد انتهى فبقي 2 جاريان: نبدأ جديداً
        assertTrue(Scheduler.canStartDownload(false, active = 2, batchLaunched = 3, limit = 3))
        assertFalse(Scheduler.canStartDownload(false, active = 3, batchLaunched = 3, limit = 3))
    }

    @Test
    fun batchModeWaitsForWholeBatch() {
        // أُطلقت 3 ملفات، انتهى اثنان وبقي واحد: لا نبدأ شيئاً
        assertFalse(Scheduler.canStartDownload(true, active = 1, batchLaunched = 3, limit = 3))
        // وأثناء إطلاق الدفعة نكمل حتى الحد
        assertTrue(Scheduler.canStartDownload(true, active = 2, batchLaunched = 2, limit = 3))
    }

    @Test
    fun batchCounterResetsOnlyWhenNothingIsRunning() {
        assertEquals(3, Scheduler.nextBatchCount(true, active = 1, batchLaunched = 3))
        assertEquals(0, Scheduler.nextBatchCount(true, active = 0, batchLaunched = 3))
        assertEquals(3, Scheduler.nextBatchCount(false, active = 0, batchLaunched = 3))
    }

    @Test
    fun restoreFreeSlots() {
        assertEquals(1, Scheduler.restoreFree(false, inflight = 2, limit = 3))
        assertEquals(0, Scheduler.restoreFree(true, inflight = 2, limit = 3))
        assertEquals(3, Scheduler.restoreFree(true, inflight = 0, limit = 3))
        assertEquals(0, Scheduler.restoreFree(false, inflight = 5, limit = 3))
    }
}
