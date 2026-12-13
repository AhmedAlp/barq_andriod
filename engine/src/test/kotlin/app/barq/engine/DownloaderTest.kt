package app.barq.engine

import com.sun.net.httpserver.HttpServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import kotlin.random.Random

class DownloaderTest {
    private lateinit var server: HttpServer
    private val data = Random(42).nextBytes(5 * 1024 * 1024 + 123)
    private var ranges = true
    private var slow = false
    private lateinit var dir: File
    private val client = OkHttpClient()

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("barq").toFile()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = java.util.concurrent.Executors.newCachedThreadPool()
        server.createContext("/file.bin") { ex ->
            val range = ex.requestHeaders.getFirst("Range")
            ex.responseHeaders.add("ETag", "\"abc\"")
            if (range != null && ranges) {
                val (a, b) = range.removePrefix("bytes=").split("-")
                val start = a.toInt()
                val end = if (b.isEmpty()) data.size - 1 else minOf(b.toInt(), data.size - 1)
                ex.responseHeaders.add("Content-Range", "bytes $start-$end/${data.size}")
                ex.sendResponseHeaders(206, (end - start + 1).toLong())
                ex.responseBody.use { out ->
                    var p = start
                    while (p <= end) {
                        val n = minOf(32 * 1024, end - p + 1)
                        try { out.write(data, p, n) } catch (e: Exception) { return@use }
                        p += n
                        if (slow) Thread.sleep(20)
                    }
                }
            } else {
                ex.sendResponseHeaders(200, data.size.toLong())
                ex.responseBody.use { it.write(data) }
            }
        }
        server.start()
    }

    @After
    fun tearDown() { server.stop(0); dir.deleteRecursively() }

    private fun url() = "http://127.0.0.1:${server.address.port}/file.bin"

    private fun dl(conns: Int = 8) = Downloader(url(), client, File(dir, "state.json"),
        destResolver = { name, _ -> File(dir, name) }, connections = conns)

    @Test
    fun multiConnection() {
        val d = dl()
        assertEquals(Downloader.Result.COMPLETED, d.run())
        val f = File(dir, "file.bin")
        assertArrayEquals(data, f.readBytes())
        assertTrue(!File(dir, "state.json").exists())
        assertTrue(d.state!!.segments.size >= 8)
    }

    @Test
    fun noRanges() {
        ranges = false
        assertEquals(Downloader.Result.COMPLETED, dl().run())
        assertArrayEquals(data, File(dir, "file.bin").readBytes())
    }

    @Test
    fun pauseAndResume() {
        slow = true
        val d = dl(4)
        val t = Thread { Thread.sleep(400); d.pause() }
        t.start()
        assertEquals(Downloader.Result.PAUSED, d.run())
        t.join()
        assertTrue(File(dir, "state.json").exists())
        val done = d.state!!.downloaded
        assertTrue("some progress: $done", done > 0 && done < data.size)
        slow = false
        val d2 = dl(4)
        assertEquals(done, d2.state!!.downloaded)
        assertEquals(Downloader.Result.COMPLETED, d2.run())
        assertArrayEquals(data, File(dir, "file.bin").readBytes())
    }

    @Test
    fun uniqueName() {
        File(dir, "file.bin").writeText("x")
        dl().run()
        assertArrayEquals(data, File(dir, "file (1).bin").readBytes())
    }
}
