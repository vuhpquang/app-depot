package com.vuhpquang.appdepot.android

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import kotlin.concurrent.thread

class ApkDownloaderTest {
    private val apk = ByteArray(300_000) { (it * 31 + it / 251).toByte() }
    private val dir = File.createTempFile("downloads", "").apply { delete(); mkdirs() }
    private val dest = File(dir, "app.apk")
    private val server = Server()

    @After fun tearDown() {
        server.close()
        dir.deleteRecursively()
    }

    private fun download(size: Long = apk.size.toLong(), onPercent: (Int) -> Unit = {}) = runBlocking {
        withTimeout(20_000) { ApkDownloader("test", retryWaits = listOf(10L, 10L, 10L)).download(server.url("/apk"), dest, size, onPercent = onPercent) }
    }

    /** The whole file, or the part from the asked byte on, as GitHub's download host answers. */
    private fun file(from: Int?, cutAfter: Int? = null) =
        if (from == null) Reply(200, body = apk, cutAfter = cutAfter)
        else Reply(206, mapOf("Content-Range" to "bytes $from-${apk.size - 1}/${apk.size}"), apk.copyOfRange(from, apk.size), cutAfter)

    @Test fun downloadsTheWholeFile() {
        server.answer = { _, from -> file(from) }
        val seen = mutableListOf<Int>()
        download { seen += it }
        assertArrayEquals(apk, dest.readBytes())
        assertEquals(100, seen.last())
        assertEquals(seen.sorted().distinct(), seen)
    }

    @Test fun aCutConnectionGoesOnFromWhereItStopped() {
        server.answer = { n, from -> file(from, cutAfter = if (n == 1) 100_000 else null) }
        val seen = mutableListOf<Int>()
        download { seen += it }
        assertArrayEquals(apk, dest.readBytes())
        assertEquals(listOf(null, 100_000), server.ranges)
        assertEquals("progress never goes back", seen.sorted(), seen)
    }

    @Test fun aFileLeftByAnEarlierProcessIsContinuedAndStartsAtItsOwnPercent() {
        dest.writeBytes(apk.copyOf(150_000))
        server.answer = { _, from -> file(from) }
        val seen = mutableListOf<Int>()
        download { seen += it }
        assertArrayEquals(apk, dest.readBytes())
        assertEquals(listOf<Int?>(150_000), server.ranges)
        assertEquals(50, seen.first())
    }

    @Test fun aFinishedFileIsNotAskedForAgain() {
        dest.writeBytes(apk)
        server.answer = { _, _ -> Reply(500) }
        download()
        assertEquals(emptyList<Int?>(), server.ranges)
    }

    @Test fun aServerWithoutRangesSendsTheFileFromTheStart() {
        server.answer = { n, _ -> file(null, cutAfter = if (n == 1) 100_000 else null) }
        download()
        assertArrayEquals(apk, dest.readBytes())
    }

    /** GitHub redirects to a signed address that stops working: every try asks the first address again. */
    @Test fun anExpiredSignedAddressIsAskedForAgain() {
        var signed = 0
        server.route = { path, n, from ->
            when {
                path == "/apk" -> Reply(302, mapOf("Location" to server.url("/signed?${++signed}")))
                path != "/signed?$signed" || n == 4 -> Reply(403)
                else -> file(from, cutAfter = if (signed == 1) 100_000 else null)
            }
        }
        download()
        assertArrayEquals(apk, dest.readBytes())
        assertEquals(3, signed)
    }

    @Test fun aServerThatKeepsFailingGivesUp() {
        server.answer = { _, _ -> Reply(503) }
        try { download(); fail("should have failed") } catch (e: java.io.IOException) { assertTrue(e !is DamagedDownloadException) }
        assertEquals(4, server.ranges.size)
    }

    @Test fun aMissingFileFailsAtOnce() {
        server.answer = { _, _ -> Reply(404) }
        try { download(); fail("should have failed") } catch (e: java.io.IOException) { assertTrue(e !is DamagedDownloadException) }
        assertEquals(1, server.ranges.size)
    }

    @Test fun aFileOfAnotherSizeIsDamaged() {
        server.answer = { _, from -> file(from) }
        for (size in listOf(apk.size - 1L, apk.size + 1L)) {
            try { download(size); fail("should have failed") } catch (_: DamagedDownloadException) { }
            dest.delete()
        }
    }

    @Test fun progressResetsTheTries() {
        // Nine connections that each bring a little: far more than the tries allowed without any progress.
        server.answer = { n, from -> file(from, cutAfter = if (n < 10) 30_000 else null) }
        download()
        assertArrayEquals(apk, dest.readBytes())
        assertEquals(10, server.ranges.size)
    }

    @Test fun waitingForTheNetworkIsNotATry() {
        var online = false
        var waits = 0
        server.answer = { _, from -> if (online) file(from) else Reply(503) }
        runBlocking {
            withTimeout(20_000) {
                ApkDownloader("test", retryWaits = listOf(10L)).download(
                    server.url("/apk"), dest, apk.size.toLong(),
                    awaitNetwork = { if (++waits == 5) online = true; true },
                ) { }
            }
        }
        assertArrayEquals(apk, dest.readBytes())
        assertEquals(5, waits)
    }

    data class Reply(val status: Int, val headers: Map<String, String> = emptyMap(), val body: ByteArray = ByteArray(0), val cutAfter: Int? = null)

    /** A tiny HTTP server that can cut a connection in the middle of a file. */
    private class Server : AutoCloseable {
        private val socket = ServerSocket(0)
        private val open = Collections.synchronizedList(mutableListOf<Socket>())
        /** The first byte each request asked for; null = the whole file. */
        val ranges: MutableList<Int?> = Collections.synchronizedList(mutableListOf<Int?>())
        @Volatile var route: (path: String, n: Int, from: Int?) -> Reply = { _, _, _ -> Reply(404) }
        var answer: (n: Int, from: Int?) -> Reply
            get() = { n, from -> route("", n, from) }
            set(v) { route = { _, n, from -> v(n, from) } }

        fun url(path: String) = "http://127.0.0.1:${socket.localPort}$path"

        init {
            thread(isDaemon = true) { while (true) { val c = runCatching { socket.accept() }.getOrNull() ?: break; open += c; thread(isDaemon = true) { runCatching { serve(c) } } } }
        }

        private fun serve(c: Socket) {
            val lines = c.getInputStream().bufferedReader().let { r -> generateSequence { r.readLine()?.takeIf(String::isNotEmpty) }.toList() }
            val from = lines.firstOrNull { it.startsWith("Range:", true) }?.substringAfter("bytes=")?.substringBefore('-')?.trim()?.toInt()
            ranges += from
            val r = route(lines.first().split(' ')[1], ranges.size, from)
            val out = c.getOutputStream()
            out.write(("HTTP/1.1 ${r.status} X\r\nContent-Length: ${r.body.size}\r\nConnection: close\r\n" + r.headers.entries.joinToString("") { "${it.key}: ${it.value}\r\n" } + "\r\n").toByteArray())
            out.write(r.body, 0, minOf(r.cutAfter ?: r.body.size, r.body.size))
            out.flush()
            c.close()
        }

        override fun close() {
            socket.close()
            synchronized(open) { open.forEach { runCatching { it.close() } } }
        }
    }
}
