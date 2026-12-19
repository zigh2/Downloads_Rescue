package com.zigh2.downloadsrescue

object Const {
    /** حزمة تطبيق Downloads في شاومي (واجهة مزوّد التنزيلات). */
    const val DOWNLOADS_UI_PKG = "com.android.providers.downloads.ui"

    /** نصوص أزرار الواجهة (الإنجليزية كما تظهر في هاتفك). */
    val VIEW_MORE = listOf("View more")
    val TRY_AGAIN = listOf("Try again")

    const val MAX_ATTEMPTS = 2
    const val INFLIGHT_TIMEOUT_MS = 5 * 60 * 1000L

    const val DEFAULT_CONCURRENCY = 3
    const val MIN_CONCURRENCY = 1
    const val MAX_CONCURRENCY = 10
}
