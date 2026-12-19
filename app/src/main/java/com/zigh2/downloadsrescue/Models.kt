package com.zigh2.downloadsrescue

enum class ItemStatus(val label: String) {
    MISSING("محذوف"),
    INFLIGHT("قيد التنزيل"),
    RESTORED("مستعاد"),
    FAILED("فشل"),
    EXISTS("موجود"),
    UNREACHABLE("لم يظهر في القائمة")
}

/** عنصر من قائمة Downloaded، يُعرَّف بعنوانه كما يظهر في الواجهة. */
data class Item(
    val title: String,
    val status: ItemStatus,
    val attempts: Int = 0,
    val startedAt: Long = 0L,
    val note: String = ""
)

/** سجل من قاعدة الوسائط فيه رابط المصدر. */
data class DownloadRecord(
    val name: String,
    val url: String,
    val owner: String,
    val path: String,
    val size: Long
)

data class RescueState(
    val serviceConnected: Boolean = false,
    val running: Boolean = false,
    val phase: String = "جاهز",
    val uiTitles: Int = 0,
    val existingCount: Int = 0,
    val records: Int = 0,
    val concurrency: Int = Const.DEFAULT_CONCURRENCY,
    val items: List<Item> = emptyList(),
    val log: List<String> = emptyList(),
    val lastExport: String = ""
)
