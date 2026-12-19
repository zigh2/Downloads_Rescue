package com.zigh2.downloadsrescue

data class ExportRow(
    val name: String,
    val status: String,
    val url: String,
    val owner: String,
    val path: String,
    val size: Long
)

/** صيغ التصدير النصية (بلا اعتماد على أندرويد لتسهيل الاختبار). */
object Exporter {
    fun csvField(s: String): String = "\"" + s.replace("\"", "\"\"") + "\""

    fun csv(rows: List<ExportRow>): String {
        val sb = StringBuilder("\uFEFF")
        sb.append("name,status,url,owner,path,size_bytes\r\n")
        for (r in rows) {
            val fields = listOf(r.name, r.status, r.url, r.owner, r.path, r.size.toString())
            sb.append(fields.joinToString(",") { csvField(it) }).append("\r\n")
        }
        return sb.toString()
    }

    /** رابط في كل سطر (يصلح لـ wget -i أو aria2c -i). */
    fun txt(rows: List<ExportRow>): String =
        rows.filter { it.url.isNotBlank() }.joinToString("\n", postfix = "\n") { it.url }
}
