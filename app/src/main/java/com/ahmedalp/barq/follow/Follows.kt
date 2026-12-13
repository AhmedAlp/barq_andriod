package com.ahmedalp.barq.follow

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.barq.engine.USER_AGENT
import app.barq.engine.Watch
import com.ahmedalp.barq.barq
import com.ahmedalp.barq.core.Http
import com.ahmedalp.barq.core.Notifier
import com.ahmedalp.barq.core.Video
import com.ahmedalp.barq.data.Follow
import com.ahmedalp.barq.data.FollowKind
import com.ahmedalp.barq.data.Kind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import org.json.JSONTokener
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/** One thing found by a check: a link to download. */
data class Found(val key: String, val url: String, val title: String, val isFile: Boolean)

/**
 * Auto-follow: YouTube channels and playlists, podcasts and RSS feeds, and any web page
 * ("Watch any page"). New items download by themselves; the first check only remembers what's there.
 */
object Follows {
    private lateinit var appContext: Context
    private val _list = MutableStateFlow<List<Follow>>(emptyList())
    val list: StateFlow<List<Follow>> = _list.asStateFlow()
    private val _checking = MutableStateFlow<Set<String>>(emptySet())
    val checking: StateFlow<Set<String>> = _checking.asStateFlow()

    fun init(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
        _list.value = context.barq.store.loadFollows()
    }

    private fun save() = appContext.barq.store.saveFollows(_list.value)

    fun guessKind(url: String): FollowKind {
        val u = url.lowercase()
        return when {
            Regex("youtube\\.com/(@|channel/|c/|user/|playlist)|youtu\\.be/|vimeo\\.com/(channels|showcase)|" +
                "dailymotion\\.com/(playlist|[a-z0-9_]+$)|twitch\\.tv/[^/]+/videos|soundcloud\\.com/[^/]+/?(sets|tracks)?").containsMatchIn(u) -> FollowKind.CHANNEL
            Regex("(\\.rss|\\.xml|/feed/?|/rss/?|\\.atom|format=rss|feeds\\.)").containsMatchIn(u) -> FollowKind.FEED
            else -> FollowKind.PAGE
        }
    }

    fun add(url: String, kind: FollowKind, filter: String, audio: Boolean, everyHours: Int, height: Int): Follow {
        val f = Follow(UUID.randomUUID().toString(), url.trim(), kind, filter = filter.trim(), audio = audio, everyHours = everyHours, height = height)
        _list.update { it + f }
        save()
        return f
    }

    fun update(id: String, f: (Follow) -> Follow) {
        _list.update { l -> l.map { if (it.id == id) f(it) else it } }
        save()
    }

    fun remove(id: String) {
        _list.update { l -> l.filter { it.id != id } }
        save()
    }

    // ------------------------------------------------------------------ checking
    private fun channelUrl(url: String): String {
        // A YouTube channel page lists tabs; its uploads are on /videos.
        val m = Regex("^(https?://(www\\.|m\\.)?youtube\\.com/(@[^/?#]+|channel/[^/?#]+|c/[^/?#]+|user/[^/?#]+))/?$").find(url.trim())
        return if (m != null) m.groupValues[1] + "/videos" else url
    }

    private fun fetch(url: String): String {
        val b = Request.Builder().url(url).header("User-Agent", USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
        Http.cookiesFor(url)?.let { b.header("Cookie", it) }
        Http.client.newCall(b.build()).execute().use { r ->
            if (r.code >= 400) throw Watch.WatchException("The site answered HTTP ${r.code}")
            return r.body?.string() ?: ""
        }
    }

    /** (title, links) for a follow, without remembering anything. */
    suspend fun look(context: Context, f: Follow): Pair<String, List<Found>> = withContext(Dispatchers.IO) {
        when (f.kind) {
            FollowKind.CHANNEL -> {
                val info = Video.info(context, channelUrl(f.url), playlistLimit = 30)
                val entries = if (info.isPlaylist) info.entries else listOf(Video.Entry(info.url, info.title, info.url))
                info.title to entries.map { Found(it.id, it.url, it.title, false) }.filterBy(f.filter)
            }
            FollowKind.FEED -> {
                val (title, entries) = Watch.parseFeed(fetch(f.url))
                title to entries.map {
                    val media = it.mediaUrl
                    Found(it.id, media ?: it.url, it.title, media != null)
                }.filter { it.url.startsWith("http") }.filterBy(f.filter)
            }
            FollowKind.PAGE -> {
                var html = if (f.render) "" else fetch(f.url)
                var links = if (html.isEmpty()) emptyList() else Watch.select(Watch.extractLinks(html, f.url), f.url, f.filter)
                if (links.isEmpty()) {
                    // Pages that build their list with scripts: read them in a hidden browser.
                    val rendered = PageRenderer.render(context, f.url)
                    if (rendered != null) {
                        html = rendered
                        links = Watch.select(Watch.extractLinks(html, f.url), f.url, f.filter)
                        if (links.isNotEmpty() && !f.render) update(f.id) { it.copy(render = true) }
                    }
                }
                Watch.pageTitle(html) to links.map { Found(Watch.normalize(it.url), it.url, it.title, it.isFile) }
            }
        }
    }

    private fun List<Found>.filterBy(filter: String): List<Found> {
        if (filter.isBlank()) return this
        val m = Watch.parsePattern(filter)
        return this.filter { m("${it.url} ${it.title}") }
    }

    /** Check one follow; new links go to the download list. Returns how many were new. */
    suspend fun check(context: Context, id: String): Int {
        val f0 = _list.value.firstOrNull { it.id == id } ?: return 0
        _checking.update { it + id }
        try {
            val (title, found) = try {
                look(context, f0)
            } catch (e: Throwable) {
                update(id) { it.copy(lastCheck = System.currentTimeMillis(), lastError = e.message?.lines()?.lastOrNull { l -> l.isNotBlank() }?.take(200) ?: "Error") }
                return 0
            }
            val f = _list.value.firstOrNull { it.id == id } ?: return 0
            val seen = f.seen.toHashSet()
            val fresh = found.filter { it.key !in seen }
            var added = 0
            if (f.primed) {
                val m = context.barq.manager
                for (n in fresh.reversed()) { // oldest first
                    if (m.findInList(n.url) != null) continue
                    m.add(
                        url = n.url, kind = if (n.isFile) Kind.FILE else Kind.VIDEO, title = n.title,
                        height = f.height, audio = if (f.audio && !n.isFile) "mp3" else "",
                        headers = if (f.kind == FollowKind.PAGE) mapOf("Referer" to f.url) else emptyMap(),
                        followId = f.id, pageUrl = if (f.kind == FollowKind.PAGE) f.url else null,
                    )
                    added++
                }
            }
            val allKeys = (found.map { it.key } + f.seen).distinct().take(800)
            update(id) {
                it.copy(
                    name = it.name.ifBlank { title.ifBlank { Watch.host(it.url) } },
                    lastCheck = System.currentTimeMillis(), lastError = null, seen = allKeys, primed = true,
                    newCount = it.newCount + added,
                )
            }
            if (added > 0) Notifier.followFound(context, f.name.ifBlank { title }, added)
            return added
        } finally {
            _checking.update { it - id }
        }
    }

    suspend fun checkDue(context: Context) {
        val now = System.currentTimeMillis()
        _list.value.filter { it.enabled && now - it.lastCheck >= it.everyHours * 3600_000L - 5 * 60_000L }.forEach {
            check(context, it.id)
        }
    }
}

/** Runs due follow checks every 15 minutes or so (Android decides the exact time). */
class FollowWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Follows.init(applicationContext)
        Follows.checkDue(applicationContext)
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            Follows.init(context)
            val net = if (context.barq.settings.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
            val req = PeriodicWorkRequestBuilder<FollowWorker>(30, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(net).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("follow", ExistingPeriodicWorkPolicy.UPDATE, req)
        }
    }
}

/** A hidden web view that opens a page, lets its scripts run, and returns the finished HTML. */
object PageRenderer {
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun render(context: Context, url: String, waitMs: Long = 6000): String? = withContext(Dispatchers.Main) {
        withTimeoutOrNull(45_000) {
            suspendCancellableCoroutine { cont ->
                val wv = WebView(context.applicationContext)
                val handler = Handler(Looper.getMainLooper())
                var done = false
                fun finish(html: String?) {
                    if (done) return
                    done = true
                    handler.post { try { wv.stopLoading(); wv.destroy() } catch (_: Throwable) {} }
                    if (cont.isActive) cont.resume(html)
                }
                wv.settings.javaScriptEnabled = true
                wv.settings.domStorageEnabled = true
                wv.settings.userAgentString = USER_AGENT
                wv.settings.blockNetworkImage = true
                wv.settings.mediaPlaybackRequiresUserGesture = true
                wv.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, u: String) {
                        handler.postDelayed({
                            if (done) return@postDelayed
                            view.evaluateJavascript("document.documentElement.outerHTML") { v ->
                                val html = try {
                                    JSONTokener(v).nextValue() as? String
                                } catch (e: Exception) {
                                    null
                                }
                                finish(html)
                            }
                        }, waitMs)
                    }
                }
                cont.invokeOnCancellation { handler.post { finish(null) } }
                wv.loadUrl(url)
            }
        }
    }
}
