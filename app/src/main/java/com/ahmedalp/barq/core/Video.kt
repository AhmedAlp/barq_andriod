package com.ahmedalp.barq.core

import android.content.Context
import android.util.Log
import app.barq.engine.Naming
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Video sites (YouTube and ~1800 more) through yt-dlp, which ships inside the app with Python and ffmpeg. */
object Video {
    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()
    private val _version = MutableStateFlow("")
    val version: StateFlow<String> = _version.asStateFlow()
    @Volatile var initError: String? = null

    @Synchronized
    fun init(context: Context) {
        if (_ready.value) return
        try {
            YoutubeDL.getInstance().init(context.applicationContext)
            FFmpeg.getInstance().init(context.applicationContext)
            _version.value = YoutubeDL.getInstance().versionName(context) ?: YoutubeDL.getInstance().version(context) ?: ""
            _ready.value = true
        } catch (e: Throwable) {
            initError = e.message
            Log.e("Barq", "yt-dlp init failed", e)
        }
    }

    private fun ensure(context: Context) {
        if (!_ready.value) init(context)
        if (!_ready.value) throw IllegalStateException(initError ?: "Video support isn't ready")
    }

    /** Returns true when a newer yt-dlp was installed. */
    fun update(context: Context): Boolean {
        ensure(context)
        val s = com.ahmedalp.barq.BarqApp.app.settings
        return try {
            val st = YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
            s.lastYtdlpUpdate = System.currentTimeMillis()
            _version.value = YoutubeDL.getInstance().versionName(context) ?: _version.value
            st == YoutubeDL.UpdateStatus.DONE
        } catch (e: Throwable) {
            Log.w("Barq", "yt-dlp update failed", e)
            throw e
        }
    }

    data class Quality(val height: Int, val size: Long)
    data class Entry(val url: String, val title: String, val id: String)
    data class Info(
        val url: String,
        val title: String,
        val thumbnail: String?,
        val duration: Long,
        val site: String,
        val qualities: List<Quality>,
        val audioSize: Long,
        val isPlaylist: Boolean,
        val entries: List<Entry>,
    )

    private val MIX = Regex("[?&]v=[^&]+.*[?&]list=RD|[?&]list=RD[^&]*.*[?&]v=", RegexOption.IGNORE_CASE)

    fun isStream(url: String) = STREAM.containsMatchIn(url)
    private val STREAM = Regex("""\.(m3u8|mpd)(\?|#|$)""", RegexOption.IGNORE_CASE)

    private fun baseRequest(context: Context, url: String, headers: Map<String, String>, tag: String): YoutubeDLRequest {
        val r = YoutubeDLRequest(url)
        headers["Referer"]?.let { r.addOption("--referer", it) }
        headers["User-Agent"]?.let { r.addOption("--user-agent", it) }
        // Everything else the browser sent, as it sent it. These also replace yt-dlp's own page-style defaults
        // (Accept: text/html, Sec-Fetch-Mode: navigate) that stream servers can refuse.
        for ((k, v) in headers) {
            if (k.equals("Referer", true) || k.equals("User-Agent", true) || k.equals("Cookie", true) || v.isBlank()) continue
            r.addOption("--add-header", "$k:$v")
        }
        // Cookies go in a cookie file, never as a "Cookie:" header: yt-dlp parses that header itself and
        // crashes (a bare Python traceback) on cookie names it reads as attributes, such as "expires" or "path".
        val cookies = headers["Cookie"] ?: Http.cookiesFor(url)
        cookieFile(context, url, cookies, tag)?.let { r.addOption("--cookies", it.absolutePath) }
        r.addOption("--no-warnings")
        // Keep yt-dlp's cache. Without --cache-dir the library passes --no-cache-dir, so every YouTube check
        // downloaded and decoded YouTube's player code again (several seconds on a phone).
        r.addOption("--cache-dir", File(context.cacheDir, "yt-dlp").apply { mkdirs() }.absolutePath)
        return r
    }

    /** The cookies in Netscape format, scoped to the link's host and its subdomains. */
    private fun cookieFile(context: Context, url: String, cookies: String?, tag: String): File? {
        if (cookies.isNullOrBlank()) return null
        val host = try { java.net.URI(url).host } catch (e: Exception) { null } ?: return null
        val secure = if (url.startsWith("https", true)) "TRUE" else "FALSE"
        val expires = System.currentTimeMillis() / 1000 + 7 * 86400
        val lines = cookies.split(';').mapNotNull { part ->
            val i = part.indexOf('=')
            if (i <= 0) return@mapNotNull null
            val name = part.substring(0, i).trim()
            val value = part.substring(i + 1).trim()
            if (name.isEmpty() || name.any { it.isWhitespace() || it.isISOControl() } || value.any { it == '\t' || it.isISOControl() }) return@mapNotNull null
            ".$host\tTRUE\t/\t$secure\t$expires\t$name\t$value"
        }
        if (lines.isEmpty()) return null
        val f = File(context.cacheDir, "ytdlp-cookies-$tag.txt")
        f.writeText("# Netscape HTTP Cookie File\n" + lines.joinToString("\n") + "\n")
        return f
    }

    /** yt-dlp died with a Python traceback instead of reporting an ERROR line. */
    private fun crashed(e: Throwable): Boolean {
        val m = e.message ?: return false
        return "Traceback (most recent call last)" in m && m.lines().none { it.startsWith("ERROR:") }
    }

    /** Runs [block] with the add-on's headers; if yt-dlp crashes on them, once more with only the Referer. */
    private fun <T> withFallback(headers: Map<String, String>, block: (Map<String, String>) -> T): T = try {
        block(headers)
    } catch (e: Throwable) {
        if (!crashed(e) || headers["Cookie"] == "") throw e
        val plain = headers.filterKeys { it == "Referer" || it == "User-Agent" }
        Log.w("Barq", "yt-dlp crashed with the page's headers, trying without them", e)
        block(plain + ("Cookie" to ""))
    }

    /** Title, thumbnail, available qualities with sizes; playlists come back flat (entries only). */
    fun info(context: Context, url: String, headers: Map<String, String> = emptyMap(), playlistLimit: Int = 0): Info {
        ensure(context)
        return withFallback(headers) { h -> infoWith(context, url, h, playlistLimit) }
    }

    private fun infoWith(context: Context, url: String, headers: Map<String, String>, playlistLimit: Int): Info {
        val r = baseRequest(context, url, headers, "info-" + url.hashCode().toUInt())
        r.addOption("-J")
        r.addOption("--flat-playlist")
        // A video inside an auto-made mix (list=RD…) is a single video: the mix itself never ends.
        if (MIX.containsMatchIn(url)) r.addOption("--no-playlist")
        else if (playlistLimit > 0) r.addOption("--playlist-end", playlistLimit)
        val out = YoutubeDL.getInstance().execute(r, null, null).out
        val j = JSONObject(out.lines().first { it.trimStart().startsWith("{") })
        return parseInfo(url, j)
    }

    private fun parseInfo(url: String, j: JSONObject): Info {
        val type = j.optString("_type", "video")
        val site = j.optString("extractor_key", j.optString("extractor", ""))
        if (type == "playlist") {
            val entries = mutableListOf<Entry>()
            val arr = j.optJSONArray("entries") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val e = arr.optJSONObject(i) ?: continue
                var u = e.optString("url", e.optString("webpage_url", ""))
                val id = e.optString("id", u)
                if (!u.startsWith("http")) {
                    u = if (e.optString("ie_key") == "Youtube" || site.startsWith("Youtube")) "https://www.youtube.com/watch?v=$id" else continue
                }
                entries += Entry(u, e.optString("title", ""), id)
            }
            val thumb = j.optJSONArray("thumbnails")?.let { t -> if (t.length() > 0) t.optJSONObject(t.length() - 1)?.optString("url") else null }
            return Info(url, j.optString("title", ""), thumb, 0, site, emptyList(), 0, true, entries)
        }
        val formats = j.optJSONArray("formats") ?: JSONArray()
        var bestAudio = 0L
        val videoByHeight = HashMap<Int, Long>()
        val muxedHeights = HashSet<Int>()
        for (i in 0 until formats.length()) {
            val f = formats.optJSONObject(i) ?: continue
            val size = f.optLong("filesize", 0).takeIf { it > 0 } ?: f.optLong("filesize_approx", 0)
            val v = f.optString("vcodec", "none")
            val a = f.optString("acodec", "none")
            val h = f.optInt("height", 0)
            if (v == "none" && a != "none") bestAudio = maxOf(bestAudio, size)
            else if (v != "none" && h > 0) {
                videoByHeight[h] = maxOf(videoByHeight[h] ?: 0, size)
                if (a != "none") muxedHeights += h
            }
        }
        val standard = listOf(2160, 1440, 1080, 720, 480, 360, 240)
        val heights = videoByHeight.keys
        val qualities = standard.mapNotNull { s ->
            val h = heights.filter { it <= s && it > s * 2 / 3 }.maxOrNull() ?: return@mapNotNull null
            val v = videoByHeight[h] ?: 0
            Quality(s, if (v > 0) v + (if (h in muxedHeights) 0 else bestAudio) else 0)
        }
        return Info(
            url = j.optString("webpage_url", url),
            title = j.optString("title", ""),
            thumbnail = j.optString("thumbnail", "").ifBlank { null },
            duration = j.optDouble("duration", 0.0).toLong(),
            site = site,
            qualities = qualities,
            audioSize = bestAudio,
            isPlaylist = false,
            entries = emptyList(),
        )
    }

    fun formatFor(height: Int): String = if (height <= 0) "bv*[ext=mp4]+ba[ext=m4a]/bv*+ba/b"
    else "bv*[height<=$height][ext=mp4]+ba[ext=m4a]/bv*[height<=$height]+ba/b[height<=$height]/b"

    private val SPEED = Regex("at\\s+([\\d.]+)\\s*([KMG]i?B)/s")
    private val TOTAL = Regex("of\\s+~?\\s*([\\d.]+)\\s*([KMG]i?B)")

    private fun bytes(n: String, unit: String): Double {
        val v = n.toDoubleOrNull() ?: return 0.0
        return v * when (unit.uppercase().replace("I", "")) {
            "KB" -> 1024.0; "MB" -> 1024.0 * 1024; "GB" -> 1024.0 * 1024 * 1024; else -> 1.0
        }
    }

    data class Tick(val percent: Float, val eta: Long, val speed: Double, val total: Long, val line: String)

    /**
     * Download into [dir]. Pausing = [cancel] with the same id; running again continues the .part files.
     * Returns the final file.
     */
    fun download(
        context: Context, id: String, url: String, dir: File, height: Int, audio: String,
        headers: Map<String, String>, title: String = "", onTick: (Tick) -> Unit,
    ): File {
        ensure(context)
        return withFallback(headers) { h -> downloadWith(context, id, url, dir, height, audio, h, title, onTick) }
    }

    private fun downloadWith(
        context: Context, id: String, url: String, dir: File, height: Int, audio: String,
        headers: Map<String, String>, title: String, onTick: (Tick) -> Unit,
    ): File {
        val r = baseRequest(context, url, headers, id)
        // A bare stream (master.m3u8) has no title of its own: name it after the page it came from.
        val name = if (isStream(url) && title.isNotBlank()) Naming.sanitize(title).take(150).replace("%", "%%") else "%(title).150B [%(id)s]"
        r.addOption("-o", File(dir, "$name.%(ext)s").absolutePath)
        r.addOption("--no-playlist")
        r.addOption("--no-mtime")
        r.addOption("--continue")
        r.addOption("--newline")
        r.addOption("-N", 8) // several fragments at once: much faster on DASH/HLS
        r.addOption("--retries", 10)
        r.addOption("--fragment-retries", 10)
        r.addOption("--embed-metadata")
        r.addOption("--windows-filenames")
        val pathFile = File(context.cacheDir, "ytdlp-$id.path").apply { delete() }
        r.addCommands(listOf("--print-to-file", "after_move:filepath", pathFile.absolutePath))
        if (audio.isNotEmpty()) {
            r.addOption("-f", "ba/b")
            r.addOption("-x")
            r.addOption("--audio-format", audio)
            r.addOption("--audio-quality", "0")
        } else {
            r.addOption("-f", formatFor(height))
            r.addOption("--merge-output-format", "mp4")
            r.addOption("--postprocessor-args", "Merger+ffmpeg_o:-movflags +faststart")
        }
        var total = 0L
        val resp = YoutubeDL.getInstance().execute(r, id) { progress, eta, line ->
            val sp = SPEED.find(line)?.let { bytes(it.groupValues[1], it.groupValues[2]) } ?: 0.0
            TOTAL.find(line)?.let { total = bytes(it.groupValues[1], it.groupValues[2]).toLong() }
            onTick(Tick(progress, eta, sp, total, line))
        }
        val path = (if (pathFile.exists()) pathFile.readLines() else emptyList()).map { it.trim() }.lastOrNull { it.startsWith("/") }
            ?: resp.out.lines().map { it.trim() }.lastOrNull { it.startsWith("/") }
            ?: throw IllegalStateException("yt-dlp didn't report the saved file")
        pathFile.delete()
        return File(path)
    }

    fun cancel(id: String) = YoutubeDL.getInstance().destroyProcessById(id)

    fun isUnsupported(e: Throwable): Boolean {
        val m = e.message ?: return false
        return "Unsupported URL" in m || "Unable to extract" in m || "no video formats" in m.lowercase()
    }
}
