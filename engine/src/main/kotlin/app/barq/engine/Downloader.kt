package app.barq.engine

import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) " +
    "Chrome/131.0.0.0 Mobile Safari/537.36"

/**
 * Multi-connection, resumable HTTP(S) downloader (same design as the desktop engine).
 *
 * * The server is probed with a 1-byte range request for size and range support.
 * * The file is split into segments, each fetched by its own connection and written at its offset
 *   in a preallocated `.part` file.
 * * A connection that finishes early takes half of the biggest remaining segment (dynamic
 *   splitting), so every connection stays busy until the end.
 * * Progress is saved to [stateFile] every second, so pause, crash or reboot resume where it stopped.
 * * Failed connections retry with backoff. If the file changed on the server (ETag/Last-Modified),
 *   it restarts cleanly instead of mixing two files.
 * * Only after the size (and optional checksum) are verified is `.part` renamed to the real name.
 *
 * [run] blocks; call it from a background thread. [pause] makes it return with [Result.PAUSED].
 */
class Downloader(
    val url: String,
    private val client: OkHttpClient,
    private val stateFile: File,
    /** Picks the final file once its name is known (e.g. Download/Barq/Video/name.mp4). */
    private val destResolver: (suggestedName: String, contentType: String?) -> File,
    connections: Int = 8,
    private val headers: Map<String, String> = emptyMap(),
    private val maxRetries: Int = 10,
    private val checksum: String? = null,
    val limiter: RateLimiter = RateLimiter(),
    private val globalLimiter: RateLimiter? = null,
    private val onProgress: (Progress) -> Unit = {},
    private val onNamed: (File) -> Unit = {},
) {
    enum class Result { COMPLETED, PAUSED }

    private val connections = connections.coerceIn(1, 32)
    var state: DownloadState? = DownloadState.load(stateFile)?.takeIf { it.url == url }
        private set
    private val paused = AtomicBoolean(false)
    private val active = mutableSetOf<Int>()
    private val calls = mutableSetOf<Call>()
    private var channel: FileChannel? = null
    private var raf: RandomAccessFile? = null
    @Volatile private var speed = 0.0
    @Volatile private var dirty = false

    fun pause() {
        paused.set(true)
        synchronized(calls) { calls.forEach { it.cancel() } }
    }

    val isPaused get() = paused.get()

    fun run(): Result {
        paused.set(false)
        try {
            prepare()
            if (paused.get()) return Result.PAUSED.also { save() }
            downloadAll()
            if (paused.get() && !allFinished()) {
                save(); return Result.PAUSED
            }
            finish()
            return Result.COMPLETED
        } catch (e: FileChangedException) {
            reset()
            return run()
        } finally {
            closeFile()
        }
    }

    // ------------------------------------------------------------------ prepare
    private fun newCall(req: Request): Call {
        val b = req.newBuilder().header("User-Agent", headers["User-Agent"] ?: USER_AGENT)
        headers.forEach { (k, v) -> if (!k.equals("User-Agent", true)) b.header(k, v) }
        val c = client.newCall(b.build())
        synchronized(calls) { calls.add(c) }
        if (paused.get()) c.cancel()
        return c
    }

    private fun forget(c: Call) = synchronized(calls) { calls.remove(c) }

    private fun probe(): Response {
        var attempt = 0
        while (true) {
            val call = newCall(Request.Builder().url(url).header("Range", "bytes=0-0").build())
            try {
                val r = call.execute()
                if (r.isSuccessful) return r
                val code = r.code
                r.close()
                if (code < 500 && code != 408 && code != 429) {
                    throw DownloadException(
                        if (code in listOf(401, 403, 404, 410)) "HTTP $code (the link may have expired)"
                        else "The server refused the download: HTTP $code"
                    )
                }
                if (attempt >= maxRetries) throw HttpStatusException(code)
            } catch (e: IOException) {
                if (paused.get()) throw DownloadException("Paused")
                if (attempt >= maxRetries) throw DownloadException("Could not reach the server: ${e.message}", e)
            } finally {
                forget(call)
            }
            sleepUnlessPaused(minOf(1000L shl attempt, 30_000L))
            if (paused.get()) throw DownloadException("Paused")
            attempt++
        }
    }

    private fun prepare() {
        val st0 = state
        if (st0 != null && st0.dest.isNotEmpty() && st0.partFile.exists() && st0.segments.isNotEmpty()) {
            openFile(preallocate = false)
            onNamed(File(st0.dest))
            return
        }
        val r = try {
            probe()
        } catch (e: DownloadException) {
            if (paused.get()) return
            throw e
        }
        val st = st0?.apply { segments.clear() } ?: DownloadState(url)
        r.use {
            var total = -1L
            val cr = r.header("Content-Range")
            if (r.code == 206 && cr != null) {
                st.acceptsRanges = true
                total = cr.substringAfterLast('/').toLongOrNull() ?: -1
            } else {
                total = r.header("Content-Length")?.toLongOrNull() ?: -1
            }
            st.totalSize = total
            st.etag = r.header("ETag")
            st.lastModified = r.header("Last-Modified")
            st.contentType = r.header("Content-Type")
            if (st.dest.isEmpty()) {
                val name = Naming.fromResponse(r.request.url.toString(), r.header("Content-Disposition"), st.contentType)
                val f = Naming.unique(destResolver(name, st.contentType))
                f.parentFile?.mkdirs()
                st.dest = f.path
            }
        }
        st.segments = plan(st.totalSize, st.acceptsRanges)
        state = st
        openFile(preallocate = true)
        onNamed(File(st.dest))
        save()
    }

    private fun plan(total: Long, ranges: Boolean): MutableList<Segment> {
        if (!ranges || total <= 0) return mutableListOf(Segment(0, if (total > 0) total - 1 else -1))
        val n = maxOf(1, minOf(connections.toLong(), maxOf(1, total / MIN_SPLIT))).toInt()
        val size = total / n
        return MutableList(n) { i ->
            val start = i * size
            Segment(start, if (i == n - 1) total - 1 else start + size - 1)
        }
    }

    private fun reset() {
        closeFile()
        state?.let { st ->
            st.partFile.delete()
            st.segments.clear()
            st.etag = null; st.lastModified = null
        }
        stateFile.delete()
    }

    // ------------------------------------------------------------------ file I/O
    private fun openFile(preallocate: Boolean) {
        val st = state!!
        val p = st.partFile
        p.parentFile?.mkdirs()
        if (preallocate || !p.exists()) {
            RandomAccessFile(p, "rw").use { if (st.totalSize > 0) it.setLength(st.totalSize) else it.setLength(0) }
        }
        raf = RandomAccessFile(p, "rw")
        channel = raf!!.channel
    }

    private fun closeFile() {
        try {
            channel?.force(false)
        } catch (_: Exception) {
        }
        try {
            raf?.close()
        } catch (_: Exception) {
        }
        channel = null; raf = null
    }

    private fun write(offset: Long, data: ByteArray, len: Int) {
        val buf = ByteBuffer.wrap(data, 0, len)
        var pos = offset
        while (buf.hasRemaining()) pos += channel!!.write(buf, pos)
    }

    @Synchronized
    private fun save() {
        val st = state ?: return
        try {
            channel?.force(false)
        } catch (_: Exception) {
        }
        st.save(stateFile)
        dirty = false
    }

    // ------------------------------------------------------------------ download
    private fun allFinished(): Boolean {
        val st = state ?: return false
        return synchronized(st.segments) {
            if (st.totalSize <= 0) st.segments.isNotEmpty() && st.segments.all { it.end >= 0 && it.finished }
            else st.segments.sumOf { it.done } >= st.totalSize
        }
    }

    /** The next segment to fetch, splitting the biggest active one when none is waiting. */
    private fun nextSegment(): Int? {
        val st = state!!
        synchronized(st.segments) {
            val segs = st.segments
            for (i in segs.indices) if (i !in active && !segs[i].finished) {
                active.add(i); return i
            }
            if (!st.acceptsRanges) return null
            var best = -1
            var bestRem = 0L
            for (i in active) {
                val s = segs[i]
                val rem = s.end - s.position + 1
                if (rem > bestRem) {
                    best = i; bestRem = rem
                }
            }
            if (best < 0 || bestRem < 2 * MIN_SPLIT) return null
            val s = segs[best]
            val mid = s.position + bestRem / 2
            segs.add(Segment(mid, s.end))
            s.end = mid - 1
            active.add(segs.size - 1)
            return segs.size - 1
        }
    }

    private fun downloadAll() {
        val st = state!!
        if (!st.acceptsRanges) {
            synchronized(st.segments) {
                st.segments.clear()
                st.segments.add(Segment(0, if (st.totalSize > 0) st.totalSize - 1 else -1))
            }
        }
        val workers = if (st.acceptsRanges) connections else 1
        val pool = Executors.newFixedThreadPool(workers + 1)
        val errors = java.util.Collections.synchronizedList(mutableListOf<Throwable>())
        val done = AtomicBoolean(false)
        pool.execute { reporter(done) }
        val futures = (0 until workers).map {
            pool.submit {
                try {
                    worker()
                } catch (e: Throwable) {
                    errors.add(e)
                    if (e is FileChangedException || e is FatalHttp) pause()
                }
            }
        }
        futures.forEach { it.get() }
        done.set(true)
        pool.shutdown()
        pool.awaitTermination(5, TimeUnit.SECONDS)
        save()
        errors.firstOrNull { it is FileChangedException }?.let { throw it }
        errors.firstOrNull { it is FatalHttp }?.let { paused.set(false); throw DownloadException(it.message ?: "HTTP error") }
        if (!paused.get() && !allFinished()) {
            val e = errors.firstOrNull()
            throw if (e is DownloadException) e else DownloadException(e?.message ?: "The download stopped before the end", e)
        }
    }

    private class FatalHttp(msg: String) : DownloadException(msg)

    private fun worker() {
        while (!paused.get()) {
            val idx = nextSegment() ?: return
            try {
                fetchSegment(idx)
            } finally {
                synchronized(state!!.segments) { active.remove(idx) }
            }
        }
    }

    private fun fetchSegment(idx: Int) {
        val st = state!!
        val seg = synchronized(st.segments) { st.segments[idx] }
        var failures = 0
        while (!seg.finished && !paused.get()) {
            val before = seg.done
            try {
                streamSegment(seg)
                if (seg.end < 0) { // unknown length: a normal end of stream means done
                    synchronized(st.segments) {
                        seg.end = seg.start + seg.done - 1
                        st.totalSize = seg.done
                    }
                    return
                }
                if (!seg.finished && !paused.get()) throw IOException("Connection closed early")
            } catch (e: FileChangedException) {
                throw e
            } catch (e: HttpStatusException) {
                if (e.code in listOf(401, 403, 404, 410)) throw FatalHttp("HTTP ${e.code} (the link may have expired)")
                failures = retryOrThrow(seg, before, failures, e)
            } catch (e: IOException) {
                if (paused.get()) return
                failures = retryOrThrow(seg, before, failures, e)
            } catch (e: DownloadException) {
                if (paused.get()) return
                failures = retryOrThrow(seg, before, failures, e)
            }
        }
    }

    private fun retryOrThrow(seg: Segment, before: Long, failuresIn: Int, e: Exception): Int {
        var failures = if (seg.done > before) 0 else failuresIn
        failures++
        if (failures > maxRetries) throw DownloadException("Gave up after $maxRetries retries: ${e.message}", e)
        if (state?.acceptsRanges != true) seg.done = 0
        sleepUnlessPaused(minOf(500L shl (failures - 1), 30_000L))
        return failures
    }

    private fun sleepUnlessPaused(ms: Long) {
        val end = System.currentTimeMillis() + ms
        while (!paused.get() && System.currentTimeMillis() < end) Thread.sleep(100)
    }

    private fun streamSegment(seg: Segment) {
        val st = state!!
        val rb = Request.Builder().url(url)
        if (st.acceptsRanges) {
            rb.header("Range", "bytes=${seg.position}-${seg.end}")
            val validator = st.etag?.takeIf { !it.startsWith("W/") } ?: st.lastModified
            if (validator != null) rb.header("If-Range", validator)
        }
        val call = newCall(rb.build())
        try {
            call.execute().use { r ->
                if (!r.isSuccessful) throw HttpStatusException(r.code)
                if (st.acceptsRanges) {
                    if (r.code == 200) throw FileChangedException()
                    val cr = r.header("Content-Range") ?: ""
                    if (!cr.startsWith("bytes ${seg.position}-")) throw DownloadException("Unexpected Content-Range: $cr")
                }
                val input = r.body!!.byteStream()
                val chunk = ByteArray(64 * 1024)
                val buf = ByteArray(WRITE_BUFFER)
                var bufLen = 0
                var bufStart = seg.position
                while (!paused.get()) {
                    var n = input.read(chunk)
                    if (n < 0) break
                    val end = synchronized(st.segments) { seg.end }
                    if (end >= 0) {
                        val remaining = end - (bufStart + bufLen) + 1
                        if (remaining <= 0) break // shortened by a dynamic split
                        if (n > remaining) n = remaining.toInt()
                    }
                    limiter.acquire(n)
                    globalLimiter?.acquire(n)
                    if (bufLen + n > buf.size) {
                        flush(seg, bufStart, buf, bufLen)
                        bufStart += bufLen; bufLen = 0
                    }
                    System.arraycopy(chunk, 0, buf, bufLen, n)
                    bufLen += n
                    if (end >= 0 && bufStart + bufLen > end) break
                }
                if (bufLen > 0) flush(seg, bufStart, buf, bufLen)
            }
        } finally {
            forget(call)
        }
    }

    private fun flush(seg: Segment, offset: Long, buf: ByteArray, len: Int) {
        write(offset, buf, len)
        synchronized(state!!.segments) { seg.done = offset + len - seg.start }
        dirty = true
    }

    private fun reporter(done: AtomicBoolean) {
        var lastT = System.nanoTime()
        var lastB = state!!.downloaded
        var lastSave = lastT
        while (!done.get()) {
            Thread.sleep(500)
            val now = System.nanoTime()
            val b = state!!.downloaded
            val inst = (b - lastB) / maxOf((now - lastT) / 1e9, 1e-6)
            speed = if (speed == 0.0) inst else 0.7 * speed + 0.3 * inst
            lastT = now; lastB = b
            if (dirty && now - lastSave >= 1_000_000_000L) {
                save(); lastSave = now
            }
            emit()
        }
    }

    private fun emit() {
        val st = state ?: return
        onProgress(Progress(st.downloaded, st.totalSize, speed, synchronized(st.segments) { active.size }))
    }

    // ------------------------------------------------------------------ finish
    private fun finish() {
        val st = state!!
        save()
        closeFile()
        val size = st.partFile.length()
        if (st.totalSize > 0 && size != st.totalSize) throw DownloadException("Size mismatch: expected ${st.totalSize}, got $size")
        if (st.totalSize > 0 && st.downloaded != st.totalSize) throw DownloadException("Not every byte was downloaded")
        if (st.totalSize <= 0 && size != st.downloaded) RandomAccessFile(st.partFile, "rw").use { it.setLength(st.downloaded) }
        checksum?.takeIf { it.contains(':') }?.let {
            val algo = it.substringBefore(':')
            val expected = it.substringAfter(':')
            val actual = fileHash(st.partFile, algo)
            if (!actual.equals(expected.trim(), true)) throw DownloadException("Checksum mismatch ($algo)")
        }
        var final = File(st.dest)
        if (final.exists()) {
            final = Naming.unique(final); st.dest = final.path
        }
        if (!st.partFile.renameTo(final)) throw DownloadException("Couldn't rename the finished file")
        stateFile.delete()
        speed = 0.0
        emit()
    }

    companion object {
        const val MIN_SPLIT = 512L * 1024
        const val WRITE_BUFFER = 256 * 1024

        fun fileHash(file: File, algo: String = "sha256"): String {
            val name = when (algo.lowercase().replace("-", "")) {
                "md5" -> "MD5"; "sha1" -> "SHA-1"; "sha512" -> "SHA-512"; else -> "SHA-256"
            }
            val md = MessageDigest.getInstance(name)
            file.inputStream().use { s ->
                val b = ByteArray(1 shl 20)
                while (true) {
                    val n = s.read(b); if (n < 0) break; md.update(b, 0, n)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}

data class RemoteInfo(val url: String, val filename: String, val size: Long, val resumable: Boolean, val contentType: String)

/** File name, size and resume support without downloading (for the Add sheet). */
fun probeUrl(client: OkHttpClient, url: String, headers: Map<String, String> = emptyMap()): RemoteInfo {
    val b = Request.Builder().url(url).header("Range", "bytes=0-0").header("User-Agent", USER_AGENT)
    headers.forEach { (k, v) -> b.header(k, v) }
    client.newCall(b.build()).execute().use { r ->
        if (!r.isSuccessful) throw HttpStatusException(r.code)
        var size = -1L
        var resumable = false
        val cr = r.header("Content-Range")
        if (r.code == 206 && cr != null) {
            resumable = true; size = cr.substringAfterLast('/').toLongOrNull() ?: -1
        } else size = r.header("Content-Length")?.toLongOrNull() ?: -1
        val type = r.header("Content-Type") ?: ""
        return RemoteInfo(r.request.url.toString(), Naming.fromResponse(r.request.url.toString(), r.header("Content-Disposition"), type), size, resumable, type)
    }
}
