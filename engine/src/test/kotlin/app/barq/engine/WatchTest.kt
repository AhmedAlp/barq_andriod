package app.barq.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchTest {
    private val page = """
        <html><head><title>My Show</title></head><body>
        <nav><a href="/">Home</a><a href="/about">About</a><a href="/login">Login</a></nav>
        <ul>
          <li><a href="/show/my-show-episode-1">Episode 1</a></li>
          <li><a href="/show/my-show-episode-2">Episode 2</a></li>
          <li><a href="/show/my-show-episode-3">Episode 3</a></li>
          <li><a href="/show/my-show-trailer">Trailer</a></li>
        </ul>
        <a href="https://cdn.example.com/files/extra.mp4">Extra</a>
        <script>var src = "https:\/\/cdn.example.com\/v\/hidden.m3u8";</script>
        </body></html>
    """.trimIndent()
    private val base = "https://www.example.com/show/my-show"

    @Test
    fun noFilterPicksListAndFiles() {
        val links = Watch.select(Watch.extractLinks(page, base), base)
        val urls = links.map { it.url }
        assertTrue(urls.contains("https://www.example.com/show/my-show-episode-1"))
        assertTrue(urls.none { it.endsWith("/about") || it.endsWith("/login") })
        assertTrue(urls.contains("https://cdn.example.com/files/extra.mp4"))
        assertTrue(urls.contains("https://cdn.example.com/v/hidden.m3u8"))
    }

    @Test
    fun filterWordsAndExclusions() {
        val links = Watch.select(Watch.extractLinks(page, base), base, "episode, -trailer")
        assertEquals(3, links.size)
        val rx = Watch.select(Watch.extractLinks(page, base), base, "/episode-[12]\\b/")
        assertEquals(2, rx.size)
    }

    @Test
    fun title() = assertEquals("My Show", Watch.pageTitle(page))

    @Test
    fun feed() {
        val xml = """<?xml version="1.0"?><rss><channel><title>Pod</title>
            <item><title>Ep 2</title><guid>g2</guid><enclosure url="https://x.com/2.mp3"/></item>
            <item><title>Ep 1</title><guid>g1</guid><link>https://x.com/1</link></item></channel></rss>"""
        val (t, items) = Watch.parseFeed(xml)
        assertEquals("Pod", t)
        assertEquals("https://x.com/2.mp3", items[0].mediaUrl)
        assertEquals("g1", items[1].id)
        assertTrue(Watch.looksLikeFeed(xml))
    }

    @Test
    fun naming() {
        assertEquals("a b.pdf", Naming.fromResponse("https://x.com/a%20b.pdf?x=1", null))
        assertEquals("Ünlü.mp4", Naming.fromResponse("https://x.com/d", "attachment; filename*=UTF-8''%C3%9Cnl%C3%BC.mp4"))
        assertEquals("r.zip", Naming.fromResponse("https://x.com/d", "attachment; filename=\"r.zip\""))
        assertEquals("Video", Naming.category("x.MKV"))
    }
}
