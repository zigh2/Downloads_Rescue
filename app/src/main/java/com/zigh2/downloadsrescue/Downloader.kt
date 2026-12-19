package com.zigh2.downloadsrescue

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** محمّل HTTP بسيط يدعم الإكمال (Range) والتحويلات. يُستدعى من خيط الإدخال/الإخراج. */
object Downloader {
    sealed class Result {
        object Ok : Result()
        object Stopped : Result()
        data class Retry(val msg: String) : Result()
        data class Fail(val msg: String) : Result()
    }

    private const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Mobile Safari/537.36"

    private fun open(startUrl: String, offset: Long): HttpURLConnection {
        var current = startUrl
        var redirects = 0
        while (true) {
            val c = URL(current).openConnection() as HttpURLConnection
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", UA)
            c.setRequestProperty("Accept-Encoding", "identity")
            if (offset > 0) c.setRequestProperty("Range", "bytes=$offset-")
            val code = c.responseCode
            if (code in 300..399 && redirects < 6) {
                val loc = c.getHeaderField("Location")
                c.disconnect()
                if (loc == null) throw IOException("redirect without Location")
                current = URL(URL(current), loc).toString()
                redirects++
                continue
            }
            return c
        }
    }

    fun fetch(
        url: String,
        target: File,
        isActive: () -> Boolean,
        onProgress: (Long, Long) -> Unit
    ): Result {
        val part = File(target.path + ".part")
        part.parentFile?.mkdirs()
        val offset = if (part.exists()) part.length() else 0L
        var conn: HttpURLConnection? = null
        try {
            val c = open(url, offset)
            conn = c
            val code = c.responseCode
            when {
                code == 200 || code == 206 -> Unit
                code == 416 -> {
                    part.delete()
                    return Result.Retry("HTTP 416")
                }
                code == 408 || code == 429 || code in 500..599 -> return Result.Retry("HTTP $code")
                else -> return Result.Fail("HTTP $code")
            }
            val append = code == 206 && offset > 0
            val base = if (append) offset else 0L
            val len = c.contentLengthLong
            val total = if (len >= 0) base + len else -1L

            c.inputStream.use { input ->
                FileOutputStream(part, append).use { out ->
                    val buf = ByteArray(64 * 1024)
                    var written = base
                    var last = 0L
                    while (true) {
                        if (!isActive()) return Result.Stopped
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        written += n
                        val now = System.nanoTime()
                        if (now - last > 400_000_000L) {
                            onProgress(written, total)
                            last = now
                        }
                    }
                    onProgress(written, total)
                    if (total > 0 && written != total) return Result.Retry("incomplete $written/$total")
                }
            }
            if (target.exists()) target.delete()
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
            return Result.Ok
        } catch (e: IOException) {
            return Result.Retry(e.javaClass.simpleName + ": " + (e.message ?: ""))
        } finally {
            conn?.disconnect()
        }
    }
}
