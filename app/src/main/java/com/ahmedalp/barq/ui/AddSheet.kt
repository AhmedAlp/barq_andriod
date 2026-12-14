package com.ahmedalp.barq.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.barq.engine.Naming
import app.barq.engine.RemoteInfo
import app.barq.engine.probeUrl
import coil.compose.AsyncImage
import com.ahmedalp.barq.R
import com.ahmedalp.barq.barq
import com.ahmedalp.barq.core.Http
import com.ahmedalp.barq.core.Video
import com.ahmedalp.barq.data.FollowKind
import com.ahmedalp.barq.data.Kind
import com.ahmedalp.barq.follow.Follows
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

private sealed interface Look {
    data object Idle : Look
    data object Loading : Look
    data class File(val info: RemoteInfo) : Look
    data class Vid(val info: Video.Info) : Look
    data class NoVideo(val message: String) : Look
    data class Error(val message: String) : Look
}

private val VIDEO_SITES = Regex(
    "(youtube\\.com|youtu\\.be|vimeo\\.com|dailymotion\\.com|tiktok\\.com|instagram\\.com|facebook\\.com|fb\\.watch|" +
        "twitter\\.com|x\\.com|reddit\\.com|twitch\\.tv|soundcloud\\.com|bilibili\\.com|ok\\.ru|vk\\.com)/", RegexOption.IGNORE_CASE
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSheet(act: MainActivity, initial: String, onClose: () -> Unit) {
    val m = act.barq.manager
    val settings = act.barq.settings
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var url by remember { mutableStateOf(initial) }
    var look by remember { mutableStateOf<Look>(Look.Idle) }
    var name by remember { mutableStateOf("") }
    var height by remember { mutableIntStateOf(settings.videoHeight) }
    var audio by remember { mutableStateOf("") }
    var wholePlaylist by remember { mutableStateOf(true) }
    var connections by remember { mutableIntStateOf(settings.connections) }
    var more by remember { mutableStateOf(false) }

    LaunchedEffect(url) {
        val u = MainActivity.extractUrl(url)
        if (u == null) {
            look = Look.Idle; return@LaunchedEffect
        }
        if (url != initial) delay(450) // wait for typing to stop; a shared or pasted link is checked at once
        look = Look.Loading
        look = withContext(Dispatchers.IO) { analyze(act, u) }
        (look as? Look.File)?.let { name = it.info.filename }
    }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()) {
            Text(stringResource(R.string.new_download), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                url, { url = it }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.link)) },
                placeholder = { Text(stringResource(R.string.link_hint)) },
                maxLines = 3,
                trailingIcon = {
                    IconButton({ act.readClipboard()?.let { url = it } }) { Icon(Icons.Filled.ContentPaste, stringResource(R.string.paste)) }
                },
                shape = RoundedCornerShape(14.dp),
            )
            Spacer(Modifier.height(12.dp))

            val clean = MainActivity.extractUrl(url)
            val dup = clean?.let { m.findDuplicate(it) }
            val inList = clean?.let { m.findInList(it) }
            if (dup != null || inList != null) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer), shape = RoundedCornerShape(14.dp)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Info, null)
                        Spacer(Modifier.width(10.dp))
                        val whenText = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(dup?.at ?: inList!!.created))
                        Text(stringResource(R.string.duplicate_warning, whenText), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        if (inList != null) TextButton({ onClose(); act.openItem.value = inList.id }) { Text(stringResource(R.string.show)) }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            when (val l = look) {
                Look.Idle -> {}
                Look.Loading -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 12.dp)) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.checking_link))
                }
                is Look.Error -> Text(l.message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 8.dp))
                is Look.NoVideo -> {
                    Text(l.message, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
                    OutlinedButton({
                        val f = Follows.add(clean!!, FollowKind.PAGE, "", false, 6, settings.videoHeight)
                        act.barq.scope.launch { Follows.check(act, f.id) }
                        onClose(); act.screen.value = Screen.FOLLOWS
                    }, Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Visibility, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.watch_this_page))
                    }
                }
                is Look.File -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FileTile(name.ifBlank { l.info.filename }, 52.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(name.ifBlank { l.info.filename }, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOf(if (l.info.size > 0) Fmt.size(l.info.size) else stringResource(R.string.size_unknown),
                                    stringResource(if (l.info.resumable) R.string.resumable else R.string.not_resumable)).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    TextButton({ more = !more }) { Text(stringResource(if (more) R.string.fewer_options else R.string.more_options)) }
                    if (more) {
                        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.save_as)) }, singleLine = true, shape = RoundedCornerShape(14.dp))
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(R.string.connections_n, connections))
                        Slider(connections.toFloat(), { connections = it.toInt() }, valueRange = 1f..16f, steps = 14)
                    }
                }
                is Look.Vid -> VideoOptions(l.info, height, audio, wholePlaylist, { height = it; audio = "" }, { audio = it }, { wholePlaylist = it })
            }

            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val ready = look is Look.File || look is Look.Vid
                OutlinedButton({ start(act, look, clean, name, height, audio, wholePlaylist, connections, paused = true); onClose() },
                    Modifier.weight(1f), enabled = ready) { Text(stringResource(R.string.later)) }
                Button({ start(act, look, clean, name, height, audio, wholePlaylist, connections, paused = false); onClose() },
                    Modifier.weight(1f), enabled = ready) { Text(stringResource(R.string.download)) }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun VideoOptions(
    info: Video.Info, height: Int, audio: String, whole: Boolean,
    onHeight: (Int) -> Unit, onAudio: (String) -> Unit, onWhole: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 120.dp, height = 68.dp).clip(RoundedCornerShape(12.dp))) {
            if (info.thumbnail != null) AsyncImage(info.thumbnail, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSizeCompat())
            else FileTile("x.mp4", 68.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(info.title, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(info.site.takeIf { it.isNotBlank() }, info.duration.takeIf { it > 0 }?.let { Fmt.duration(it) }).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    Spacer(Modifier.height(14.dp))
    if (info.isPlaylist) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(pluralStringResource(R.plurals.playlist_n, info.entries.size, info.entries.size), Modifier.weight(1f))
            Switch(whole, onWhole)
        }
        Spacer(Modifier.height(8.dp))
    }
    Text(stringResource(R.string.quality), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(6.dp))
    val options = if (info.isPlaylist || info.qualities.isEmpty()) listOf(0, 1080, 720, 480).map { Video.Quality(it, 0) } else listOf(Video.Quality(0, 0)) + info.qualities
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { q ->
            val label = if (q.height == 0) stringResource(R.string.best) else if (q.height >= 2160) "4K" else "${q.height}p"
            FilterChip(audio.isEmpty() && height == q.height, { onHeight(q.height) },
                label = { Text(if (q.size > 0) "$label · ${Fmt.size(q.size)}" else label) })
        }
    }
    Spacer(Modifier.height(4.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(audio == "mp3", { onAudio("mp3") }, label = { Text(stringResource(R.string.audio_mp3) + if (info.audioSize > 0) " · ${Fmt.size(info.audioSize)}" else "") })
        FilterChip(audio == "m4a", { onAudio("m4a") }, label = { Text(stringResource(R.string.audio_m4a)) })
    }
}

private fun Modifier.matchParentSizeCompat(): Modifier = this.then(Modifier.fillMaxWidth().height(68.dp))

private fun analyze(act: MainActivity, url: String): Look {
    val str = { id: Int -> act.getString(id) }
    val h = act.addHeaders
    if (VIDEO_SITES.containsMatchIn(url) || Video.isStream(url)) {
        return try {
            Look.Vid(Video.info(act, url, h, playlistLimit = 500))
        } catch (e: Throwable) {
            Look.Error(e.message?.lines()?.lastOrNull { it.contains("ERROR") }?.removePrefix("ERROR: ") ?: str(R.string.video_failed))
        }
    }
    val info = try {
        val headers = act.addHeaders + (Http.cookiesFor(url)?.let { mapOf("Cookie" to it) } ?: emptyMap())
        probeUrl(Http.client, url, headers)
    } catch (e: Throwable) {
        // Some servers refuse range probes: let yt-dlp try, then report.
        return try {
            Look.Vid(Video.info(act, url, h))
        } catch (e2: Throwable) {
            Look.Error(act.getString(R.string.link_failed, e.message ?: e.javaClass.simpleName))
        }
    }
    val isPage = info.contentType.startsWith("text/html") || info.contentType.startsWith("application/xhtml")
    val isStream = Regex("mpegurl|dash\\+xml", RegexOption.IGNORE_CASE).containsMatchIn(info.contentType)
    if (!isPage && !isStream) return Look.File(info)
    return try {
        Look.Vid(Video.info(act, url, h))
    } catch (e: Throwable) {
        Look.NoVideo(str(R.string.no_video_on_page))
    }
}

private fun start(
    act: MainActivity, look: Look, url: String?, name: String, height: Int, audio: String,
    whole: Boolean, connections: Int, paused: Boolean,
) {
    val m = act.barq.manager
    url ?: return
    when (look) {
        is Look.File -> {
            m.add(url, Kind.FILE, title = name, fileName = Naming.sanitize(name.ifBlank { look.info.filename }), paused = paused, headers = act.addHeaders,
                total = look.info.size, connections = if (connections != act.barq.settings.connections) connections else 0)
        }
        is Look.Vid -> {
            val info = look.info
            if (info.isPlaylist && whole) {
                info.entries.forEach { e -> m.add(e.url, Kind.VIDEO, title = e.title, height = height, audio = audio, paused = paused, pageUrl = info.url) }
            } else if (info.isPlaylist) {
                info.entries.firstOrNull()?.let { e -> m.add(e.url, Kind.VIDEO, title = e.title, height = height, audio = audio, paused = paused) }
            } else {
                val total = if (audio.isNotEmpty()) info.audioSize else info.qualities.firstOrNull { it.height == height }?.size ?: -1
                m.add(info.url, Kind.VIDEO, title = info.title, height = height, audio = audio, thumbnail = info.thumbnail, paused = paused, headers = act.addHeaders, total = if (total > 0) total else -1)
            }
        }
        else -> {}
    }
}
