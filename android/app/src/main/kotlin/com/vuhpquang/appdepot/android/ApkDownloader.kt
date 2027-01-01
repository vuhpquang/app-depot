package com.vuhpquang.appdepot.android

import com.vuhpquang.appdepot.core.Answer
import com.vuhpquang.appdepot.core.readAnswer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class DamagedDownloadException : IOException("not the file the catalog describes")

/** The server says no; asking again won't help. */
class RefusedDownloadException(status: Int) : IOException("HTTP $status")

class ApkDownloader(
    private val userAgent: String,
    /** Waits (ms) before the tries after one that brought nothing; after the last one the download fails. */
    private val retryWaits: List<Long> = listOf(1_000, 2_000, 4_000, 8_000, 15_000),
) {
    /**
     * Downloads [url] into [dest], going on from what is already in it, and returns with the whole file there. A
     * connection that breaks is taken up again where it stopped, always through [url] itself: GitHub answers with a
     * redirect to a signed address that expires. The caller checks the file, and deletes it when it isn't needed.
     *
     * [awaitNetwork] runs before every try after the first; it returns once there is a connection, true when it had
     * to wait for one (that doesn't count as a failed try).
     */
    suspend fun download(
        url: String, dest: File, expectedSize: Long, awaitNetwork: suspend () -> Boolean = { false }, onPercent: (Int) -> Unit,
    ) = withContext(Dispatchers.IO) {
        dest.parentFile?.mkdirs()
        if (expectedSize > 0 && dest.length() > expectedSize) dest.delete()
        val percent = Percent(onPercent)
        var failures = 0
        while (true) {
            val before = dest.length()
            val error = try {
                if (transfer(url, dest, expectedSize, percent)) return@withContext
                null // what we had was of no use: from the start, at once
            } catch (e: DamagedDownloadException) {
                throw e
            } catch (e: RefusedDownloadException) {
                throw e
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                e
            } ?: continue
            if (dest.length() > before) failures = 0
            delay(retryWaits.getOrNull(failures++) ?: throw error)
            if (awaitNetwork()) failures = 0
        }
    }

    /** One request. True when [dest] is complete; false when its content was dropped and has to come from the start. */
    private suspend fun transfer(url: String, dest: File, expectedSize: Long, percent: Percent): Boolean = coroutineScope {
        val have = dest.length()
        if (expectedSize > 0) {
            percent.at(have, expectedSize)
            if (have == expectedSize) return@coroutineScope true
        }
        val c = URL(url).openConnection() as HttpURLConnection
        // Cancelling doesn't wake a read that waits for the network; closing the connection does.
        val closer = launch { try { awaitCancellation() } finally { c.disconnect() } }
        try {
            c.setRequestProperty("User-Agent", userAgent)
            c.setRequestProperty("Accept-Encoding", "identity") // sizes and ranges are those of the file itself
            if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
            c.connectTimeout = 20_000
            c.readTimeout = 30_000
            val status = c.responseCode
            val length = c.contentLengthLong
            val append = when (readAnswer(status, have, c.getHeaderField("Content-Range"), length, expectedSize)) {
                Answer.Append -> true
                Answer.FromStart -> false
                Answer.Restart -> {
                    dest.delete()
                    return@coroutineScope false
                }
                Answer.TryAgain -> throw IOException("HTTP $status")
                Answer.Refused -> throw RefusedDownloadException(status)
                Answer.Damaged -> throw DamagedDownloadException()
            }
            var done = if (append) have else 0L
            val total = if (expectedSize > 0) expectedSize else if (length >= 0) done + length else 0L
            c.inputStream.use { input ->
                FileOutputStream(dest, append).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        // More bytes than the catalog promised: it can't verify, stop early.
                        if (expectedSize > 0 && done + n > expectedSize) throw DamagedDownloadException()
                        out.write(buf, 0, n)
                        done += n
                        percent.at(done, total)
                    }
                }
            }
            if (done < total) throw IOException("connection closed at $done of $total bytes")
            true
        } finally {
            closer.cancel()
            c.disconnect()
        }
    }

    /** Passes on each new percentage. */
    private class Percent(private val onPercent: (Int) -> Unit) {
        private var last = -1
        fun at(done: Long, total: Long) {
            if (total <= 0) return
            val p = (done * 100 / total).toInt()
            if (p != last) { last = p; onPercent(p) }
        }
    }
}
