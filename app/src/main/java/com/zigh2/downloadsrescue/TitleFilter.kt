package com.zigh2.downloadsrescue

/**
 * يميّز عناوين الملفات عن بقية نصوص واجهة Downloads
 * (Open، Downloaded، "9.56 MB | 12/18/26"، "887 items"...).
 */
object TitleFilter {
    private val ignored = setOf(
        "open", "downloaded", "downloads", "downloading", "view more", "clear",
        "empty", "delete", "try again", "cancel", "pause", "resume", "retry"
    )
    private val sizeAndDate = Regex("""^\s*[\d.,]+\s*(B|KB|MB|GB|TB|bytes)\b.*$""", RegexOption.IGNORE_CASE)
    private val itemsCount = Regex("""^\s*[\d.,]+\s*items?\s*$""", RegexOption.IGNORE_CASE)
    private val hasExtension = Regex("""\.[A-Za-z0-9]{1,6}$""")

    fun isTitle(raw: String): Boolean {
        val t = raw.trim()
        if (t.isEmpty() || t.length > 300) return false
        if (t.lowercase() in ignored) return false
        if (sizeAndDate.matches(t)) return false
        if (itemsCount.matches(t)) return false
        return hasExtension.containsMatchIn(t)
    }
}
