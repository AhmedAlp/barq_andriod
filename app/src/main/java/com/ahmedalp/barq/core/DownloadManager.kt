package com.ahmedalp.barq.core

import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.util.Log
import androidx.core.content.ContextCompat
import app.barq.engine.Downloader
import app.barq.engine.Naming
import app.barq.engine.RateLimiter
import app.barq.engine.USER_AGENT
import app.barq.engine.Watch
import com.ahmedalp.barq.BarqApp
import com.ahmedalp.barq.data.HistoryEntry
import com.ahmedalp.barq.data.Item
import com.ahmedalp.barq.data.Kind
import com.ahmedalp.barq.data.Live
import com.ahmedalp.barq.data.Status
import com.ahmedalp.barq.ui.BarqWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.Request
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * The queue: starts downloads (several at once, in list order), pauses them when Wi-Fi or the
 * charger goes away, and keeps the list, history and notifications up to date.
 */
class DownloadManager(private val app: BarqApp) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val store = app.store
    private val settings = app.settings

    private val _items = MutableStateFlow(store.loadItems().map {
        // After a restart nothing is running yet: running ones go back in the queue.
        if (it.status == Status.RUNNING || it.status == Status.PROCESSING) it.copy(status = Status.QUEUED) else it
    })
    val items: StateFlow<List<Item>> = _items.asStateFlow()
    private val _live = MutableStateFlow<Map<String, Live>>(emptyMap())
    val live: StateFlow<Map<String, Live>> = _live.asStateFlow()
    private val _history = MutableStateFlow(store.loadHistory())
    val history: StateFlow<List<HistoryEntry>> = _history.asStateFlow()
    /** Why queued downloads are waiting: null, "wifi", "charging" or "offline". */
    private val _blocked = MutableStateFlow<String?>(null)
    val blocked: StateFlow<String?> = _blocked.asStateFlow()

    private val jobs = ConcurrentHashMap<String, Job>()
    private val downloaders = ConcurrentHashMap<String, Downloader>()
    val globalLimiter = RateLimiter(settings.speedLimit * 1024L)
    @Volatile private var saveDirty = false

    fun start() {
        scope.launch {
            app.conditions.state.collectLatest { schedule() }
        }
        scope.launch {
            settings.version.collectLatest {
                globalLimiter.rate = settings.speedLimit * 1024L
                schedule()
            }
        }
        scope.launch {
            while (true) {
                delay(2000)
                if (saveDirty) {
                    saveDirty = false
                    store.saveItems(_items.value)
                }
            }
        }
        schedule()
    }

    // ------------------------------------------------------------------ list edits
    private fun edit(id: String, persist: Boolean = true, f: (Item) -> Item) {
        _items.update { list -> list.map { if (it.id == id) f(it) else it } }
        if (persist) store.saveItems(_items.value) else saveDirty = true
        BarqWidget.refresh(app)
    }

    fun get(id: String): Item? = _items.value.firstOrNull { it.id == id }

    fun add(
        url: String, kind: Kind, title: String = "", fileName: String = "", height: Int = 0, audio: String = "",
        headers: Map<String, String> = emptyMap(), thumbnail: String? = null, paused: Boolean = false,
        followId: String? = null, pageUrl: String? = null, total: Long = -1, connections: Int = 0,
    ): Item {
        val now = System.currentTimeMillis()
        val item = Item(
            id = UUID.randomUUID().toString(), url = url, kind = kind, title = title,
            fileName = fileName, status = if (paused) Status.PAUSED else Status.QUEUED, created = now,
            order = (_items.value.maxOfOrNull { it.order } ?: now) + 1, height = height, audio = audio,
            headers = headers, thumbnail = thumbnail, site = Watch.host(pageUrl ?: url), followId = followId,
            pageUrl = pageUrl, total = total, connections = connections,
        )
        _items.update { it + item }
        store.saveItems(_items.value)
        schedule()
        return item
    }

    fun pause(id: String) {
        val it = get(id) ?: return
        if (it.status == Status.DONE || it.status == Status.FAILED) return
        stopJob(id)
        edit(id) { i -> i.copy(status = Status.PAUSED) }
        clearLive(id)
        schedule()
    }

    fun resume(id: String) {
        edit(id) { it.copy(status = Status.QUEUED, error = null) }
        schedule()
    }

    fun retry(id: String) = resume(id)

    fun pauseAll() = _items.value.filter { it.active }.forEach { pause(it.id) }
    fun resumeAll() = _items.value.filter { it.status == Status.PAUSED || it.status == Status.FAILED }.forEach { resume(it.id) }

    /** Remove from the list; with [deleteFile] also the file (or the unfinished parts). */
    fun remove(ids: Collection<String>, deleteFile: Boolean) {
        ids.forEach { id ->
            stopJob(id)
            val it = get(id) ?: return@forEach
            if (deleteFile || it.status != Status.DONE) {
                if (it.path.isNotEmpty()) {
                    File(it.path).let { f -> if (deleteFile) f.delete(); File(f.path + ".part").delete() }
                    if (deleteFile) scan(File(it.path))
                }
            }
            Paths.state(app, id).delete()
            clearLive(id)
        }
        _items.update { list -> list.filter { it.id !in ids } }
        store.saveItems(_items.value)
        BarqWidget.refresh(app)
        schedule()
    }

    /** Move to the top (or bottom) of the queue. */
    fun moveTo(id: String, top: Boolean) {
        val orders = _items.value.map { it.order }
        val o = if (top) (orders.minOrNull() ?: 0) - 1 else (orders.maxOrNull() ?: 0) + 1
        edit(id) { it.copy(order = o) }
        schedule()
    }

    fun clearHistory() {
        _history.value = emptyList(); store.saveHistory(emptyList())
    }

    /** History entry for the same link, for the "already downloaded" warning. */
    fun findDuplicate(url: String): HistoryEntry? {
        val key = Watch.normalize(url)
        return _history.value.lastOrNull { Watch.normalize(it.url) == key }
    }

    fun findInList(url: String): Item? {
        val key = Watch.normalize(url)
        return _items.value.lastOrNull { Watch.normalize(it.url) == key }
    }

    // ------------------------------------------------------------------ scheduling
    private fun conditionsBlock(): String? {
        val c = app.conditions.state.value
        return when {
            !c.online -> "offline"
            settings.wifiOnly && !c.unmetered -> "wifi"
            settings.chargingOnly && !c.charging -> "charging"
            else -> null
        }
    }

    @Synchronized
    fun schedule() {
        val block = conditionsBlock()
        _blocked.value = if (_items.value.any { it.active }) block else null
        if (block != null) {
            // Running downloads wait (they continue by themselves once the condition is met).
            _items.value.filter { it.status == Status.RUNNING }.forEach { item ->
                stopJob(item.id)
                edit(item.id) { it.copy(status = Status.WAITING) }
                clearLive(item.id)
            }
        } else {
            _items.value.filter { it.status == Status.WAITING }.forEach { item -> edit(item.id) { it.copy(status = Status.QUEUED) } }
            val running = _items.value.count { it.status == Status.RUNNING || it.status == Status.PROCESSING }
            val free = settings.maxAtOnce - running
            if (free > 0) {
                _items.value.filter { it.status == Status.QUEUED }.sortedBy { it.order }.take(free).forEach { launch(it) }
            }
        }
        val anyActive = _items.value.any { it.active }
        if (anyActive) startService() else DownloadService.refresh(app)
    }

    private fun startService() {
        try {
            ContextCompat.startForegroundService(app, Intent(app, DownloadService::class.java))
        } catch (e: Exception) {
            // Android doesn't let a background app start this: the downloads start next time Barq opens.
            Log.w("Barq", "Couldn't start the download service", e)
            Notifier.waiting(app)
        }
    }

    private fun stopJob(id: String) {
        downloaders[id]?.pause()
        if (get(id)?.kind == Kind.VIDEO) try { Video.cancel(id) } catch (_: Throwable) {}
        jobs[id]?.cancel()
    }

    private fun clearLive(id: String) = _live.update { it - id }
    private fun setLive(id: String, l: Live) = _live.update { it + (id to l) }

    private fun launch(item: Item) {
        val prev = jobs[item.id]
        if (prev != null && prev.isActive && !prev.isCancelled) return
        edit(item.id) { it.copy(status = Status.RUNNING, error = null) }
        lateinit var job: Job
        job = scope.launch(start = CoroutineStart.LAZY) {
            prev?.join() // the paused run must be fully stopped before the same file is opened again
            try {
                val current = get(item.id) ?: return@launch
                if (current.status != Status.RUNNING) return@launch
                val file = if (current.kind == Kind.VIDEO) runVideo(current) else runFile(current)
                if (file != null && get(item.id)?.status == Status.RUNNING) finish(item.id, file)
            } catch (e: Throwable) {
                if (get(item.id)?.status == Status.RUNNING) {
                    Log.w("Barq", "Download failed", e)
                    edit(item.id) { it.copy(status = Status.FAILED, error = shortError(e)) }
                    Notifier.failed(app, get(item.id) ?: item)
                }
            } finally {
                jobs.remove(item.id, job)
                downloaders.remove(item.id)
                clearLive(item.id)
                schedule()
            }
        }
        jobs[item.id] = job
        job.start()
    }

    private fun shortError(e: Throwable): String {
        val msg = e.message ?: e.javaClass.simpleName
        val lines = msg.lines().map { it.trim() }.filter { it.isNotEmpty() }
        // A Python traceback ends with the real reason ("ValueError: …"); the first lines are only the call stack.
        val m = lines.lastOrNull { it.startsWith("ERROR") }
            ?: if ("Traceback (most recent call last)" in msg) lines.lastOrNull() ?: msg else msg
        return m.removePrefix("ERROR: ").trim().take(300)
    }

    /** Direct file. Returns the finished file, or null when paused. */
    private fun runFile(item: Item): File? {
        val headers = item.headers.toMutableMap()
        if (!headers.containsKey("Cookie")) Http.cookiesFor(item.url)?.let { headers["Cookie"] = it }
        val d = Downloader(
            url = item.url,
            client = Http.client,
            stateFile = Paths.state(app, item.id),
            destResolver = { name, _ ->
                val n = item.fileName.ifBlank { name }
                File(Paths.folderFor(settings, n), Naming.sanitize(n))
            },
            connections = if (item.connections > 0) item.connections else settings.connections,
            headers = headers,
            globalLimiter = globalLimiter,
            onNamed = { f -> edit(item.id) { it.copy(path = f.path, fileName = f.name) } },
            onProgress = { p ->
                edit(item.id, persist = false) { it.copy(done = p.downloaded, total = p.total) }
                setLive(item.id, Live(p.speed, p.etaSeconds, p.connections))
            },
        )
        downloaders[item.id] = d
        if (get(item.id)?.status != Status.RUNNING) return null
        val r = d.run()
        if (r == Downloader.Result.PAUSED) return null
        return File(d.state!!.dest)
    }

    /** Video site through yt-dlp; unknown sites fall back to finding the video file on the page. */
    private fun runVideo(item: Item): File? {
        val dir = Paths.videoFolder(settings, item.audio.isNotEmpty())
        return try {
            val f = Video.download(app, item.id, item.url, dir, item.height, item.audio, item.headers, item.title) { t ->
                if (get(item.id)?.status != Status.RUNNING) return@download
                // A one-tap share has no title yet: take it from the file name yt-dlp picks.
                if (get(item.id)?.title.isNullOrBlank()) DEST.find(t.line)?.let { d ->
                    val n = File(d.groupValues[1].trim()).nameWithoutExtension.replace(Regex("""\.f\d+$"""), "").replace(Regex(""" \[[^\]]+]$"""), "")
                    if (n.isNotBlank()) edit(item.id) { it.copy(title = n) }
                }
                val total = if (t.total > 0) t.total else item.total
                val done = if (total > 0) (total * t.percent / 100).toLong() else 0
                edit(item.id, persist = false) { it.copy(total = total, done = done) }
                setLive(item.id, Live(t.speed, t.eta.takeIf { it > 0 }, 8))
            }
            if (get(item.id)?.status != Status.RUNNING) null else f
        } catch (e: Throwable) {
            if (get(item.id)?.status != Status.RUNNING) return null
            if (!Video.isUnsupported(e)) throw e
            val found = findMediaOnPage(item.url, item.headers) ?: throw e
            // Turn it into a normal file download with the page as referer.
            edit(item.id) {
                it.copy(kind = Kind.FILE, url = found, pageUrl = item.url, headers = item.headers + ("Referer" to item.url))
            }
            runFile(get(item.id)!!)
        }
    }

    private val DEST = Regex("""Destination:\s*(.+)$""")

    private fun findMediaOnPage(url: String, headers: Map<String, String>): String? = try {
        val b = Request.Builder().url(url).header("User-Agent", USER_AGENT)
        (headers["Cookie"] ?: Http.cookiesFor(url))?.let { b.header("Cookie", it) }
        val html = Http.client.newCall(b.build()).execute().use { it.body?.string() ?: "" }
        Watch.extractLinks(html, url).map { it.url }
            .firstOrNull { Naming.extension(it.substringBefore('?')) in setOf("mp4", "m4v", "webm", "mkv", "mov") && !Regex("preview|trailer|thumb|sprite", RegexOption.IGNORE_CASE).containsMatchIn(it) }
    } catch (e: Exception) {
        null
    }

    private fun finish(id: String, fileIn: File) {
        var file = fileIn
        val cat = Naming.category(file.name)
        if (settings.fixVideos && cat == "Video") {
            edit(id) { it.copy(status = Status.PROCESSING, path = file.path, fileName = file.name) }
            setLive(id, Live(note = "fixing"))
            file = VideoFix.fix(app, file)
        }
        val size = file.length()
        edit(id) {
            it.copy(status = Status.DONE, path = file.path, fileName = file.name, total = size, done = size,
                finished = System.currentTimeMillis(), error = null)
        }
        Paths.state(app, id).delete()
        scan(file)
        val item = get(id) ?: return
        val h = _history.value + HistoryEntry(item.url, item.name, file.path, System.currentTimeMillis())
        _history.value = h.takeLast(5000)
        store.saveHistory(_history.value)
        if (settings.notifyDone) Notifier.done(app, item)
    }

    /** Re-run the video fix by hand (details sheet). */
    fun fixVideo(id: String) {
        val item = get(id) ?: return
        scope.launch {
            edit(id) { it.copy(status = Status.PROCESSING) }
            val f = VideoFix.fix(app, File(item.path), force = true)
            edit(id) { it.copy(status = Status.DONE, path = f.path, fileName = f.name, total = f.length(), done = f.length()) }
            scan(f)
        }
    }

    private fun scan(file: File) {
        if (!settings.showInGallery && file.exists()) return
        try {
            MediaScannerConnection.scanFile(app, arrayOf(file.path), null, null)
        } catch (_: Exception) {
        }
    }
}
