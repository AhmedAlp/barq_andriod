package app.barq.engine

import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.net.URI
import java.net.URLDecoder

/**
 * Watch any web page: remember its links and hand back the new ones that match a filter.
 * Same rules as the desktop app (dlm/core/watch.py).
 */
object Watch {
    data class Link(val url: String, var text: String) {
        val isFile: Boolean get() = Naming.extension(path(url).substringAfterLast('/')) in FILE_EXTS
        val title: String
            get() = text.ifBlank {
                decode(path(url).trimEnd('/').substringAfterLast('/')).replace(Regex("[-_]+"), " ").trim().ifEmpty { url }
            }
    }

    class WatchException(msg: String) : Exception(msg)

    val FILE_EXTS: Set<String> = Naming.CATEGORIES.values.flatten().toSet() + setOf("m3u8", "torrent")
    private val SKIP = listOf("javascript:", "mailto:", "tel:", "data:", "#", "about:")
    private val JUNK = Regex(
        "/(login|signin|sign-in|register|signup|account|privacy|terms|contact|about|faq|help|dmca|" +
            "tag|tags|category|categories|search|cart|feed)(/|$)|/wp-(admin|login)|\\.(css|js|png|jpe?g|gif|" +
            "svg|ico|webp|woff2?)(\\?|$)", RegexOption.IGNORE_CASE
    )
    private val MEDIA = Regex(
        "((?:https?:)?//[^\"'\\s<>()\\\\]+?\\.(mp4|m4v|webm|mkv|mov|flv|m3u8|mpd)(?:\\?[^\"'\\s<>()\\\\]*)?)(?=[\"'\\s<>)\\\\]|$)",
        RegexOption.IGNORE_CASE
    )

    private fun decode(s: String) = try {
        URLDecoder.decode(s.replace("+", "%2B"), "UTF-8")
    } catch (e: Exception) {
        s
    }

    private fun path(url: String) = try {
        URI(url).rawPath ?: ""
    } catch (e: Exception) {
        url.substringBefore('?').substringAfter("://").substringAfter('/', "")
    }

    fun host(url: String): String {
        val h = try {
            URI(url).host ?: ""
        } catch (e: Exception) {
            ""
        }.lowercase()
        return h.removePrefix("www.")
    }

    /** Same link, same key: no #fragment, no trailing slash, lower-case host. */
    fun normalize(url: String): String = try {
        val u = URI(url.substringBefore('#'))
        val p = (u.rawPath ?: "").trimEnd('/').ifEmpty { "/" }
        val q = u.rawQuery?.let { "?$it" } ?: ""
        "${u.scheme?.lowercase()}://${u.rawAuthority?.lowercase()}$p$q"
    } catch (e: Exception) {
        url.substringBefore('#').trimEnd('/')
    }

    fun pageTitle(html: String): String = Jsoup.parse(html).title().trim().take(120)

    /** Every <a href> on the page plus video files named in its scripts, in page order, once each. */
    fun extractLinks(html: String, base: String): List<Link> {
        val doc = Jsoup.parse(html, base)
        val out = LinkedHashMap<String, Link>()
        for (a in doc.select("a[href]")) {
            val raw = a.attr("href").trim()
            if (raw.isEmpty() || SKIP.any { raw.lowercase().startsWith(it) }) continue
            val url = a.absUrl("href")
            if (url.isEmpty()) continue
            if (!url.startsWith("http://") && !url.startsWith("https://")) continue
            val text = a.text().replace(Regex("\\s+"), " ").trim().take(200)
            val key = normalize(url)
            val ex = out[key]
            if (ex == null) out[key] = Link(url.substringBefore('#'), text)
            else if (text.isNotEmpty() && ex.text.isEmpty()) ex.text = text
        }
        for (m in MEDIA.findAll(html.replace("\\/", "/"))) {
            var u = m.groupValues[1].replace("\\/", "/")
            if (u.startsWith("//")) u = (if (base.startsWith("http:")) "http:" else "https:") + u
            out.putIfAbsent(normalize(u), Link(u, ""))
        }
        val pageKey = normalize(base)
        return out.filterKeys { it != pageKey }.values.toList()
    }

    /** "episode, s02" = any of these words; "-trailer" leaves out; "/regex/" = regular expression. */
    fun parsePattern(pattern: String): (String) -> Boolean {
        val p = pattern.trim()
        if (p.length > 2 && p.startsWith("/") && p.endsWith("/")) {
            val rx = try {
                Regex(p.substring(1, p.length - 1), RegexOption.IGNORE_CASE)
            } catch (e: Exception) {
                throw WatchException("That filter isn't a valid regular expression")
            }
            return { rx.containsMatchIn(it) }
        }
        val words = p.split(Regex("[,\\n]+")).map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        val want = words.filter { !it.startsWith("-") }
        val skip = words.filter { it.startsWith("-") && it.length > 1 }.map { it.substring(1).trim() }
        return { text ->
            val t = text.lowercase()
            (want.isEmpty() || want.any { it in t }) && skip.none { it in t }
        }
    }

    private fun shape(url: String): List<Any> {
        val parts = path(url).split('/').filter { it.isNotEmpty() }
        val q = try {
            URI(url).rawQuery != null
        } catch (e: Exception) {
            false
        }
        return listOf(host(url), parts.size, if (parts.size > 1) parts[0].lowercase() else "", q)
    }

    /**
     * The links worth watching. With a filter: those that match it (address or link text).
     * Without one: files, plus the biggest group of look-alike links on the same site (the
     * episode / film list), so menus, ads and footers don't count as "new".
     */
    fun select(links: List<Link>, pageUrl: String, pattern: String = ""): List<Link> {
        if (pattern.isNotBlank()) {
            val match = parsePattern(pattern)
            return links.filter { match("${decode(it.url)} ${it.text}") }
        }
        val site = host(pageUrl)
        val files = links.filter { it.isFile }
        val pages = links.filter {
            !it.isFile && host(it.url) == site && !JUNK.containsMatchIn(it.url) && path(it.url).trim('/').isNotEmpty()
        }
        val groups = pages.groupingBy { shape(it.url) }.eachCount()
        val best = groups.entries.filter { it.value >= 3 && (it.key[1] as Int) >= 1 }
            .maxByOrNull { it.value }?.key
        val chosen = if (best != null) pages.filter { shape(it.url) == best } else emptyList()
        val seen = chosen.map { normalize(it.url) }.toSet()
        return chosen + files.filter { normalize(it.url) !in seen }
    }

    // ------------------------------------------------------------------ feeds
    data class FeedEntry(val id: String, val url: String, val title: String, val published: String, val mediaUrl: String?)

    /** RSS 2.0 / Atom / podcast feed entries, newest first as the feed lists them. */
    fun parseFeed(xml: String): Pair<String, List<FeedEntry>> {
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())
        val title = (doc.selectFirst("channel > title") ?: doc.selectFirst("feed > title"))?.text()?.trim() ?: ""
        val items = doc.select("item").ifEmpty { doc.select("entry") }
        val list = items.map { e ->
            val link = e.selectFirst("link[href]")?.attr("href") ?: e.selectFirst("link")?.text() ?: ""
            val media = e.selectFirst("enclosure[url]")?.attr("url") ?: e.selectFirst("media|content[url]")?.attr("url")
            val id = e.selectFirst("guid")?.text() ?: e.selectFirst("id")?.text() ?: media ?: link
            val pub = e.selectFirst("pubDate")?.text() ?: e.selectFirst("published")?.text() ?: e.selectFirst("updated")?.text() ?: ""
            FeedEntry(id.trim(), link.trim(), e.selectFirst("title")?.text()?.trim() ?: "", pub.trim(), media?.trim())
        }
        return title to list
    }

    fun looksLikeFeed(text: String): Boolean {
        val head = text.trimStart().take(600).lowercase()
        return head.startsWith("<?xml") && ("<rss" in head || "<feed" in head) || head.startsWith("<rss") || head.startsWith("<feed")
    }
}
