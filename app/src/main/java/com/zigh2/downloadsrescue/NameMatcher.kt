package com.zigh2.downloadsrescue

/**
 * مطابقة عنوان الواجهة مع أسماء الملفات الموجودة.
 * قد تُقتطع الأسماء الطويلة في الواجهة بنقطة وسطية («RDT_2026…5728.mp4»)،
 * فنطابق عندها البداية والنهاية.
 */
object NameMatcher {
    data class Parts(val prefix: String, val suffix: String)

    private val ellipsis = Regex("""^(.*?)(?:\u2026|\.\.\.)(.*)$""")

    fun truncatedParts(title: String): Parts? {
        val m = ellipsis.find(title) ?: return null
        val p = Parts(m.groupValues[1], m.groupValues[2])
        // حارس: لا نعدّ نصاً قصيراً جداً اقتطاعاً
        return if (p.prefix.length + p.suffix.length >= 4) p else null
    }

    fun existsIn(title: String, names: Set<String>): Boolean {
        if (title in names) return true
        val p = truncatedParts(title) ?: return false
        return names.any {
            it.length >= p.prefix.length + p.suffix.length &&
                it.startsWith(p.prefix) && it.endsWith(p.suffix)
        }
    }

    /** نمط LIKE (مع ESCAPE '\') للأسماء المقتطعة، أو null إن كان الاسم كاملاً. */
    fun likePattern(title: String): String? {
        val p = truncatedParts(title) ?: return null
        return escapeLike(p.prefix) + "%" + escapeLike(p.suffix)
    }

    private fun escapeLike(s: String): String =
        s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
}
