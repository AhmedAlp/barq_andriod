package com.ahmedalp.barq.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stream
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.barq.engine.Naming
import app.barq.engine.Watch
import com.ahmedalp.barq.R
import com.ahmedalp.barq.barq
import com.ahmedalp.barq.data.FollowKind
import com.ahmedalp.barq.data.Kind
import com.ahmedalp.barq.follow.Follows
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream

/** Something playable or downloadable that the page loaded. */
data class Sniffed(val url: String, val kind: String, val referer: String) {
    val isStream get() = kind == "stream"
    val name: String
        get() = Uri.parse(url).lastPathSegment?.takeIf { it.isNotBlank() } ?: url
}

/**
 * Barq's own browser. It keeps one web view alive while the app runs, notices video, music and
 * stream files that pages load, and offers them (and the page itself, for video sites) for download.
 * Sign-ins made here are shared with downloads, auto-follow and video sites.
 */
class BrowserState(private val act: MainActivity) {
    var url by mutableStateOf("")
    var title by mutableStateOf("")
    var progress by mutableIntStateOf(100)
    var canBack by mutableStateOf(false)
    var canForward by mutableStateOf(false)
    var custom by mutableStateOf<View?>(null)
    private var customCallback: WebChromeClient.CustomViewCallback? = null
    var longPress by mutableStateOf<Pair<String, Boolean>?>(null) // (url, isImage)
    val found = mutableStateListOf<Sniffed>()
    private val main = Handler(Looper.getMainLooper())
    private var pageUrl = ""

    val webView: WebView by lazy { create() }

    @SuppressLint("SetJavaScriptEnabled")
    private fun create(): WebView =
        WebView(act).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            settings.javaScriptCanOpenWindowsAutomatically = false // no pop-up ads
            settings.setSupportMultipleWindows(false)
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webViewClient = Client()
            webChromeClient = Chrome()
            setDownloadListener { dlUrl, ua, disposition, mime, length ->
                val name = URLUtil.guessFileName(dlUrl, disposition, mime)
                startFile(dlUrl, name, ua, length)
            }
            setOnLongClickListener {
                val h = hitTestResult
                val extra = h.extra
                when (h.type) {
                    WebView.HitTestResult.SRC_ANCHOR_TYPE -> { if (extra != null) longPress = extra to false; extra != null }
                    WebView.HitTestResult.IMAGE_TYPE, WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> { if (extra != null) longPress = extra to true; extra != null }
                    else -> false
                }
            }
        }

    fun load(input: String) {
        val t = input.trim()
        if (t.isEmpty()) return
        val target = when {
            t.startsWith("http://") || t.startsWith("https://") -> t
            !t.contains(' ') && Regex("^[\\w-]+(\\.[\\w-]+)+(/.*)?$").matches(t) -> "https://$t"
            else -> "https://www.google.com/search?q=" + Uri.encode(t)
        }
        url = target
        webView.loadUrl(target)
    }

    fun headersFor(): Map<String, String> {
        val h = mutableMapOf("Referer" to pageUrl.ifBlank { url }, "User-Agent" to webView.settings.userAgentString)
        CookieManager.getInstance().getCookie(url)?.let { if (it.isNotBlank()) h["Cookie"] = it }
        return h
    }

    fun startFile(dlUrl: String, name: String, ua: String? = null, length: Long = -1) {
        val m = act.barq.manager
        val h = headersFor().toMutableMap()
        if (!ua.isNullOrBlank()) h["User-Agent"] = ua
        CookieManager.getInstance().getCookie(dlUrl)?.let { if (it.isNotBlank()) h["Cookie"] = it }
        m.add(dlUrl, Kind.FILE, title = name, fileName = Naming.sanitize(name), headers = h, pageUrl = pageUrl.ifBlank { null }, total = length)
        Toast.makeText(act, act.getString(R.string.downloading_x, name), Toast.LENGTH_SHORT).show()
    }

    fun startSniffed(s: Sniffed) {
        val m = act.barq.manager
        val h = headersFor()
        if (s.isStream) {
            m.add(s.url, Kind.VIDEO, title = title.ifBlank { s.name }, headers = h, pageUrl = s.referer, height = act.barq.settings.videoHeight)
            Toast.makeText(act, act.getString(R.string.downloading_x, title.ifBlank { s.name }), Toast.LENGTH_SHORT).show()
        } else startFile(s.url, Naming.sanitize(s.name))
    }

    fun exitFullscreen() {
        customCallback?.onCustomViewHidden()
        customCallback = null
        custom = null
    }

    private fun refreshNav() {
        canBack = webView.canGoBack(); canForward = webView.canGoForward()
    }

    private inner class Client : WebViewClient() {
        override fun onPageStarted(view: WebView, u: String, favicon: Bitmap?) {
            if (Watch.normalize(u) != Watch.normalize(pageUrl)) found.clear()
            pageUrl = u; url = u; refreshNav()
        }

        override fun onPageFinished(view: WebView, u: String) {
            url = u; title = view.title ?: ""; refreshNav()
            CookieManager.getInstance().flush()
        }

        override fun doUpdateVisitedHistory(view: WebView, u: String, isReload: Boolean) {
            if (Watch.normalize(u) != Watch.normalize(pageUrl)) found.clear()
            pageUrl = u; url = u; refreshNav()
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val u = request.url.toString()
            if (u.startsWith("http://") || u.startsWith("https://")) return false
            // intent:, market:, whatsapp: … open in their app when there is one.
            try {
                val i = if (u.startsWith("intent:")) Intent.parseUri(u, Intent.URI_INTENT_SCHEME) else Intent(Intent.ACTION_VIEW, Uri.parse(u))
                i.addCategory(Intent.CATEGORY_BROWSABLE); i.component = null; i.selector = null
                act.startActivity(i)
            } catch (_: Exception) {
            }
            return true
        }

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val u = request.url
            val host = (u.host ?: "").lowercase()
            if (AD_HOSTS.any { host == it || host.endsWith(".$it") }) {
                return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
            }
            sniff(u.toString(), request.requestHeaders["Accept"])
            return null
        }
    }

    private fun sniff(u: String, accept: String?) {
        val path = (Uri.parse(u).path ?: "").lowercase()
        val ext = path.substringAfterLast('.', "")
        val kind = when {
            ext in setOf("m3u8", "mpd") -> "stream"
            ext in setOf("mp4", "m4v", "webm", "mkv", "mov", "3gp") -> "video"
            ext in setOf("mp3", "m4a", "aac", "ogg", "opus", "flac", "wav") -> "audio"
            else -> return
        }
        // Pieces of a stream, previews and YouTube's own chunks aren't useful on their own.
        if (Regex("googlevideo\\.com|/seg[-_]?\\d|/frag|/chunk|range=|preview|thumb|sprite").containsMatchIn(u.lowercase())) return
        val ref = pageUrl
        main.post {
            if (found.size < 60 && found.none { it.url.substringBefore('?') == u.substringBefore('?') }) {
                // Streams first: the master playlist is the one to download.
                if (kind == "stream" && found.any { it.isStream }) return@post
                found.add(Sniffed(u, kind, ref))
            }
        }
    }

    private inner class Chrome : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) { progress = newProgress }
        override fun onReceivedTitle(view: WebView, t: String?) { title = t ?: "" }
        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            custom = view; customCallback = callback
        }
        override fun onHideCustomView() { exitFullscreen() }
    }

    companion object {
        /** A short list of the worst ad and pop-up networks (film sites are full of them). */
        val AD_HOSTS = listOf(
            "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com", "popads.net",
            "popcash.net", "propellerads.com", "adsterra.com", "exoclick.com", "juicyads.com", "trafficjunky.net",
            "onclickads.net", "adcash.com", "hilltopads.net", "a-ads.com", "mgid.com", "taboola.com", "outbrain.com",
            "revcontent.com", "clickadu.com", "pushcrew.com", "onesignal.com", "admaven.com", "ad-maven.com",
            "highperformanceformat.com", "profitablegatecpm.com", "effectivegatecpm.com",
        )
        val QUICK = listOf(
            "YouTube" to "https://m.youtube.com", "Instagram" to "https://www.instagram.com", "TikTok" to "https://www.tiktok.com",
            "X" to "https://x.com", "Facebook" to "https://m.facebook.com", "Reddit" to "https://www.reddit.com",
            "Vimeo" to "https://vimeo.com", "Google" to "https://www.google.com",
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BrowserScreen(act: MainActivity, onBack: () -> Unit) {
    val b = act.browser
    var address by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current

    BackHandler {
        when {
            b.custom != null -> b.exitFullscreen()
            b.canBack -> b.webView.goBack()
            b.url.isNotEmpty() -> { b.url = ""; b.webView.loadUrl("about:blank"); b.found.clear() }
            else -> onBack()
        }
    }
    DisposableEffect(Unit) {
        b.webView.onResume()
        onDispose { b.webView.onPause() }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onBack) { Icon(Icons.Filled.Home, stringResource(R.string.back)) }
                TextField(
                    value = if (editing) address else (if (b.url.isEmpty()) "" else Watch.host(b.url).ifBlank { b.url }),
                    onValueChange = { address = it },
                    modifier = Modifier.weight(1f).onFocusChanged {
                        if (it.isFocused && !editing) { editing = true; address = b.url } else if (!it.isFocused) editing = false
                    },
                    placeholder = { Text(stringResource(R.string.browser_hint), maxLines = 1) },
                    singleLine = true,
                    shape = RoundedCornerShape(22.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { b.load(address); editing = false; focus.clearFocus() }),
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                )
                if (b.url.isNotEmpty()) {
                    IconButton({ b.webView.reload() }) { Icon(Icons.Filled.Refresh, stringResource(R.string.reload)) }
                }
                Box {
                    IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, null) }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text(stringResource(R.string.go_back)) }, { menu = false; b.webView.goBack() }, enabled = b.canBack,
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) })
                        DropdownMenuItem({ Text(stringResource(R.string.go_forward)) }, { menu = false; b.webView.goForward() }, enabled = b.canForward,
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowForward, null) })
                        DropdownMenuItem({ Text(stringResource(R.string.watch_this_page)) }, {
                            menu = false
                            val f = Follows.add(b.url, FollowKind.PAGE, "", false, 6, act.barq.settings.videoHeight)
                            act.barq.scope.launch { Follows.check(act, f.id) }
                            Toast.makeText(act, R.string.watching_page, Toast.LENGTH_SHORT).show()
                        }, enabled = b.url.isNotEmpty(), leadingIcon = { Icon(Icons.Filled.Visibility, null) })
                        DropdownMenuItem({ Text(stringResource(R.string.share)) }, {
                            menu = false
                            act.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, b.url), null))
                        }, enabled = b.url.isNotEmpty(), leadingIcon = { Icon(Icons.Filled.Share, null) })
                    }
                }
            }
            if (b.progress < 100 && b.url.isNotEmpty()) {
                LinearProgressIndicator(progress = { b.progress / 100f }, modifier = Modifier.fillMaxWidth().height(2.dp), drawStopIndicator = {})
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                AndroidView(factory = { (b.webView.parent as? ViewGroup)?.removeView(b.webView); b.webView }, modifier = Modifier.fillMaxSize())
                if (b.url.isEmpty()) StartPage { b.load(it) }
            }
        }

        if (b.url.isNotEmpty()) {
            val count = b.found.size
            Box(Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp)) {
                BadgedBox(badge = { if (count > 0) Badge { Text(count.toString()) } }) {
                    Surface(onClick = { sheet = true }, shape = CircleShape, color = Color.Transparent, shadowElevation = 6.dp,
                        modifier = Modifier.size(58.dp).clip(CircleShape).background(BarqColors.Gradient)) {
                        Box(contentAlignment = Alignment.Center) { BarqLogoBolt(30.dp) }
                    }
                }
            }
        }

        b.custom?.let { v ->
            AndroidView(factory = { (v.parent as? ViewGroup)?.removeView(v); v }, modifier = Modifier.fillMaxSize().background(Color.Black))
        }
    }

    if (sheet) FoundSheet(act, b) { sheet = false }
    b.longPress?.let { (link, isImage) ->
        AlertDialog(
            onDismissRequest = { b.longPress = null },
            title = { Text(stringResource(if (isImage) R.string.this_image else R.string.this_link), maxLines = 1) },
            text = { Text(link, maxLines = 4, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall) },
            confirmButton = {
                TextButton({
                    b.longPress = null
                    if (isImage || Naming.extension(Uri.parse(link).path ?: "") in Watch.FILE_EXTS) b.startFile(link, Naming.sanitize(Uri.parse(link).lastPathSegment ?: "download"))
                    else act.addUrl.value = link
                }) { Text(stringResource(R.string.download)) }
            },
            dismissButton = { TextButton({ b.longPress = null; b.load(link) }) { Text(stringResource(R.string.open)) } },
        )
    }
}

/** Just the bolt, white, for the download button. */
@Composable
private fun BarqLogoBolt(size: androidx.compose.ui.unit.Dp) {
    androidx.compose.foundation.Canvas(Modifier.size(size)) {
        val s = this.size.width / 256f
        val pts = listOf(150f to 30f, 78f to 132f, 122f to 132f, 106f to 176f, 86f to 176f, 128f to 226f,
            170f to 176f, 150f to 176f, 180f to 104f, 136f to 104f)
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(pts[0].first * s, pts[0].second * s); pts.drop(1).forEach { lineTo(it.first * s, it.second * s) }; close()
        }
        drawPath(path, Color.White)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StartPage(onOpen: (String) -> Unit) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(24.dp))
        BarqLogo(72.dp)
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.browser_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.browser_desc), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BrowserState.QUICK.forEach { (name, u) ->
                Card(Modifier.clickable { onOpen(u) }, shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                    Text(name, Modifier.padding(horizontal = 18.dp, vertical = 12.dp), fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FoundSheet(act: MainActivity, b: BrowserState, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose) {
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp)) {
            item {
                Text(stringResource(R.string.on_this_page), Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            item {
                FoundRow(Icons.Filled.Movie, stringResource(R.string.page_video), b.title.ifBlank { b.url }) {
                    onClose(); act.addUrl.value = b.url
                }
            }
            if (b.found.isNotEmpty()) item { HorizontalDivider(Modifier.padding(vertical = 4.dp)) }
            items(b.found.toList().asReversed(), key = { it.url }) { s ->
                val icon = when (s.kind) { "stream" -> Icons.Filled.Stream; "audio" -> Icons.Filled.MusicNote; else -> Icons.Filled.Movie }
                val label = when (s.kind) {
                    "stream" -> stringResource(R.string.found_stream)
                    "audio" -> stringResource(R.string.found_audio)
                    else -> stringResource(R.string.found_video)
                }
                FoundRow(icon, label, s.name) { b.startSniffed(s); onClose() }
            }
            if (b.found.isEmpty()) item {
                Text(stringResource(R.string.found_none), Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item {
                TextButton({ onClose() }, Modifier.padding(horizontal = 12.dp)) {
                    Icon(Icons.Filled.Close, null); Spacer(Modifier.width(6.dp)); Text(pluralStringResource(R.plurals.n_found, b.found.size, b.found.size))
                }
            }
        }
    }
}

@Composable
private fun FoundRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
