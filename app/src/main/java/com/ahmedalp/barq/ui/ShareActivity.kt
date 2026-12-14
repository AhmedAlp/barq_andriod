package com.ahmedalp.barq.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import app.barq.engine.Naming
import com.ahmedalp.barq.BarqApp
import com.ahmedalp.barq.R
import com.ahmedalp.barq.data.Kind

/**
 * Share → "Download with Barq" from YouTube, Facebook or any app: starts the download at once in the default
 * quality, shows a short notice and closes, so the app you shared from stays on screen. With one-tap share
 * turned off, or for links that need a choice (a whole playlist), it opens Barq's download sheet instead.
 */
class ShareActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        val url = MainActivity.extractUrl(text)
        val app = BarqApp.app
        if (url == null || !app.settings.quickShare || isPlaylistOnly(url)) {
            startActivity(Intent(this, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, text).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            finish()
            return
        }
        val m = app.manager
        m.findInList(url)?.let { old ->
            if (old.status == com.ahmedalp.barq.data.Status.FAILED) m.retry(old.id)
            Toast.makeText(this, if (old.status == com.ahmedalp.barq.data.Status.FAILED) getString(R.string.downloading_x, old.title.ifBlank { hostOf(url) }) else getString(R.string.already_in_list), Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        // Apps often put the video's title in the subject ("Watch "…" on YouTube").
        val title = intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty().trim()
            .takeIf { it.isNotEmpty() && !it.startsWith("http") && it != url }.orEmpty()
        val ext = Naming.extension(url.substringBefore('?'))
        if (ext in FILE_TYPES) m.add(url, Kind.FILE, title = title)
        else m.add(url, Kind.VIDEO, title = title, height = app.settings.videoHeight)
        Toast.makeText(this, getString(R.string.downloading_x, title.ifBlank { hostOf(url) }), Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun hostOf(url: String) = try { java.net.URI(url).host?.removePrefix("www.") ?: url } catch (e: Exception) { url }

    /** A playlist page (no single video in it): let the person choose in the download sheet. */
    private fun isPlaylistOnly(url: String) = Regex("[?&]list=", RegexOption.IGNORE_CASE).containsMatchIn(url) &&
        !Regex("[?&]v=|youtu\\.be/|/shorts/", RegexOption.IGNORE_CASE).containsMatchIn(url)

    companion object {
        private val FILE_TYPES = setOf("mp4", "m4v", "webm", "mkv", "mov", "mp3", "m4a", "zip", "apk", "pdf", "rar", "7z")
    }
}
