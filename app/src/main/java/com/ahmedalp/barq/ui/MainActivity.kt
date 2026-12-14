package com.ahmedalp.barq.ui

import android.Manifest
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.core.content.ContextCompat
import com.ahmedalp.barq.R
import com.ahmedalp.barq.barq
import com.ahmedalp.barq.data.Kind
import com.ahmedalp.barq.follow.Follows

enum class Screen { HOME, SETTINGS, FOLLOWS, HISTORY, BROWSER }

class MainActivity : AppCompatActivity() {
    /** A link waiting to be shown in the Add sheet (from Share, the tile, the widget or the clipboard card). */
    val addUrl = mutableStateOf<String?>(null)
    val openItem = mutableStateOf<String?>(null)
    val clipOffer = mutableStateOf<String?>(null)
    val screen = mutableStateOf(Screen.HOME)
    val browser by lazy { BrowserState(this) }
    /** Headers that come with [addUrl] (the page as Referer, from the Firefox add-on). */
    var addHeaders: Map<String, String> = emptyMap()
    private var readClipOnFocus = false

    private val askPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Follows.init(this)
        askPermissions()
        // Android keeps the intent that first opened Barq (a barq:// link from the add-on, a shared link) and
        // hands it over again when it rebuilds the screen: after an update, after the phone freed memory, or when
        // Barq is opened from recent apps. That intent was already handled, so it must not start the download again.
        val rebuilt = savedInstanceState != null || (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        if (!rebuilt) handle(intent)
        setContent {
            val settingsVersion by barq.settings.version.collectAsState()
            val theme = remember(settingsVersion) { barq.settings.theme }
            BarqTheme(theme) {
                val s = screen.value
                BackHandler(enabled = s != Screen.HOME) { screen.value = Screen.HOME }
                AnimatedContent(targetState = s, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "screen") { target ->
                    when (target) {
                        Screen.HOME -> HomeScreen(this@MainActivity)
                        Screen.SETTINGS -> SettingsScreen(this@MainActivity) { screen.value = Screen.HOME }
                        Screen.FOLLOWS -> FollowScreen(this@MainActivity) { screen.value = Screen.HOME }
                        Screen.HISTORY -> HistoryScreen(this@MainActivity) { screen.value = Screen.HOME }
                        Screen.BROWSER -> BrowserScreen(this@MainActivity) { screen.value = Screen.HOME }
                    }
                }
            }
        }
    }

    private fun askPermissions() {
        val want = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 33) want += Manifest.permission.POST_NOTIFICATIONS
        if (Build.VERSION.SDK_INT <= 29) want += Manifest.permission.WRITE_EXTERNAL_STORAGE
        val missing = want.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) askPermission.launch(missing.toTypedArray())
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        intent ?: return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
                extractUrl(text)?.let { show(it) }
            }
            Intent.ACTION_VIEW -> {
                val data = intent.data
                if (data?.scheme == "barq") {
                    // barq://download?url=… from the Firefox add-on or a link; barq://open?url=… opens the Barq browser.
                    val target = data.getQueryParameter("url") ?: data.toString().substringAfter("url=", "").let { Uri.decode(it) }
                    if (target.startsWith("http")) {
                        if (data.host == "open") openBrowser(target)
                        else {
                            addHeaders = headersFrom(data)
                            val kind = data.getQueryParameter("kind")
                            if (data.getQueryParameter("direct") == "1" && kind != null) startDirect(target, kind, data)
                            else show(target)
                        }
                    }
                } else intent.dataString?.let { if (it.startsWith("http")) show(it) }
            }
            ACTION_BROWSER -> openBrowser(null)
            ACTION_ADD_CLIPBOARD -> readClipOnFocus = true // Android only lets us read the clipboard once we have focus
        }
        intent.getStringExtra(EXTRA_ITEM)?.let { openItem.value = it; screen.value = Screen.HOME }
        intent.action = null
    }

    /** What the add-on saw the browser send with the file: the site checks these before serving it. */
    private fun headersFrom(data: Uri): Map<String, String> {
        val h = mutableMapOf<String, String>()
        // All the other headers the player sent (accept, sec-fetch-*, x-…), replayed as they were.
        data.getQueryParameter("headers")?.let { json ->
            try {
                val o = org.json.JSONObject(json)
                for (k in o.keys()) if (SAFE_HEADER.matches(k)) h[k] = o.optString(k).replace(Regex("[\r\n]"), "")
            } catch (_: Exception) {}
        }
        data.getQueryParameter("referer")?.takeIf { it.startsWith("http") }?.let { h["Referer"] = it }
        data.getQueryParameter("origin")?.takeIf { it.startsWith("http") }?.let { h["Origin"] = it }
        data.getQueryParameter("ua")?.takeIf { it.isNotBlank() }?.let { h["User-Agent"] = it }
        data.getQueryParameter("cookie")?.takeIf { it.isNotBlank() }?.let { h["Cookie"] = it }
        return h
    }

    /** A file or stream the add-on caught while it played: download it now, without asking again. */
    private fun startDirect(url: String, kind: String, data: Uri) {
        val m = barq.manager
        // The same link again (tapped twice, or the old intent handed over once more): show it, don't add a copy.
        m.findInList(url)?.takeIf { it.status != com.ahmedalp.barq.data.Status.FAILED }?.let {
            addHeaders = emptyMap()
            screen.value = Screen.HOME
            openItem.value = it.id
            return
        }
        val title = data.getQueryParameter("title").orEmpty().trim()
        val page = data.getQueryParameter("page")?.takeIf { it.startsWith("http") }
        val item = if (kind == "stream") {
            m.add(url, Kind.VIDEO, title = title, headers = addHeaders, pageUrl = page, height = barq.settings.videoHeight)
        } else {
            m.add(url, Kind.FILE, title = title, headers = addHeaders, pageUrl = page)
        }
        addHeaders = emptyMap()
        Toast.makeText(this, getString(R.string.downloading_x, title.ifBlank { url.substringBefore('?').substringAfterLast('/') }), Toast.LENGTH_SHORT).show()
        screen.value = Screen.HOME
        openItem.value = item.id
    }

    fun openBrowser(url: String?) {
        screen.value = Screen.BROWSER
        if (url != null) browser.load(url)
    }

    private fun show(url: String) {
        screen.value = Screen.HOME
        addUrl.value = url
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        val clip = readClipboard()
        if (readClipOnFocus) {
            readClipOnFocus = false
            show(clip ?: "")
            return
        }
        // Offer copied links once (like the desktop "copy to download" card).
        val s = barq.settings
        if (clip != null && s.clipboardOffer && clip != s.lastClip && addUrl.value == null) {
            s.lastClip = clip
            if (barq.manager.findInList(clip) == null) clipOffer.value = clip
        }
    }

    fun readClipboard(): String? = try {
        val cm = getSystemService(ClipboardManager::class.java)
        val text = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
        text?.let { extractUrl(it) }
    } catch (e: Exception) {
        null
    }

    companion object {
        private val SAFE_HEADER = Regex("[A-Za-z0-9-]{1,64}")
        const val ACTION_ADD_CLIPBOARD = "com.ahmedalp.barq.ADD_CLIPBOARD"
        const val ACTION_BROWSER = "com.ahmedalp.barq.BROWSER"
        const val EXTRA_ITEM = "item"
        private val URL = Regex("https?://[^\\s<>\"']+", RegexOption.IGNORE_CASE)
        fun extractUrl(text: String): String? = URL.find(text)?.value?.trimEnd('.', ',', ')', ']', '!', '?')
    }
}
