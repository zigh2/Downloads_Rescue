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

enum class LinkStatus(val label: String) {
    PRESENT("موجود"),
    NEEDED("مفقود"),
    DOWNLOADING("جارٍ"),
    DONE("مكتمل"),
    FAILED("فشل")
}

/** رابط محفوظ في «اللقطة الدائمة»؛ المفتاح هو الرابط نفسه. */
data class Link(
    val name: String,
    val url: String,
    val path: String = "",
    val owner: String = "",
    val size: Long = 0L,
    val status: LinkStatus = LinkStatus.PRESENT,
    val attempts: Int = 0,
    val note: String = ""
)

/** تنزيل جارٍ الآن (للعرض). */
data class ActiveDl(val url: String, val name: String, val done: Long, val total: Long)

/** سطر مستورد من ملف روابط. */
data class ImportEntry(val name: String, val url: String)

data class RescueState(
    val serviceConnected: Boolean = false,
    val running: Boolean = false,
    val phase: String = "جاهز",
    val uiTitles: Int = 0,
    val existingCount: Int = 0,
    val records: Int = 0,
    val concurrency: Int = Const.DEFAULT_CONCURRENCY,
    val batchMode: Boolean = false,
    val items: List<Item> = emptyList(),
    val log: List<String> = emptyList(),
    val lastExport: String = "",
    val links: List<Link> = emptyList(),
    val dlRunning: Boolean = false,
    val active: List<ActiveDl> = emptyList()
)
