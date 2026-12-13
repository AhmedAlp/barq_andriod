package com.ahmedalp.barq.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.barq.engine.Naming
import coil.compose.AsyncImage
import com.ahmedalp.barq.R
import com.ahmedalp.barq.barq
import com.ahmedalp.barq.core.Notifier
import com.ahmedalp.barq.core.Updater
import com.ahmedalp.barq.data.Item
import com.ahmedalp.barq.data.Live
import com.ahmedalp.barq.data.Status
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.util.Calendar

private val FILTERS = listOf("all", "active", "done", "failed", "Video", "Music", "Documents", "Compressed", "Programs", "Images", "Other")

@Composable
fun filterLabel(f: String): String = when (f) {
    "all" -> stringResource(R.string.f_all)
    "active" -> stringResource(R.string.f_active)
    "done" -> stringResource(R.string.f_done)
    "failed" -> stringResource(R.string.f_failed)
    "Video" -> stringResource(R.string.cat_video)
    "Music" -> stringResource(R.string.cat_music)
    "Documents" -> stringResource(R.string.cat_documents)
    "Compressed" -> stringResource(R.string.cat_compressed)
    "Programs" -> stringResource(R.string.cat_programs)
    "Images" -> stringResource(R.string.cat_images)
    else -> stringResource(R.string.cat_other)
}

private fun dayStart(offsetDays: Int): Long = Calendar.getInstance().apply {
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    add(Calendar.DAY_OF_YEAR, -offsetDays)
}.timeInMillis

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(act: MainActivity) {
    val m = act.barq.manager
    val items by m.items.collectAsState()
    val live by m.live.collectAsState()
    val blocked by m.blocked.collectAsState()
    val update by Updater.available.collectAsState()
    val updateProgress by Updater.progress.collectAsState()
    val settingsV by act.barq.settings.version.collectAsState()
    val groupByDay = remember(settingsV) { act.barq.settings.groupByDay }
    val scope = rememberCoroutineScope()

    var filter by remember { mutableStateOf("all") }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var confirmDelete by remember { mutableStateOf(false) }
    val selecting = selected.isNotEmpty()

    val shown = items.filter { i ->
        val okFilter = when (filter) {
            "all" -> true
            "active" -> i.active || i.status == Status.PAUSED
            "done" -> i.status == Status.DONE
            "failed" -> i.status == Status.FAILED
            else -> Naming.category(i.name) == filter
        }
        okFilter && (query.isBlank() || i.name.contains(query, true) || i.url.contains(query, true) || i.site.contains(query, true))
    }.sortedWith(compareByDescending<Item> { it.status == Status.RUNNING || it.status == Status.PROCESSING }.thenByDescending { it.created })

    Scaffold(
        topBar = {
            if (selecting) {
                TopAppBar(
                    title = { Text(pluralStringResource(R.plurals.n_selected, selected.size, selected.size)) },
                    navigationIcon = { IconButton({ selected = emptySet() }) { Icon(Icons.Filled.Close, stringResource(R.string.cancel)) } },
                    actions = {
                        IconButton({ selected = shown.map { it.id }.toSet() }) { Icon(Icons.Filled.SelectAll, stringResource(R.string.select_all)) }
                        IconButton({ selected.forEach { m.resume(it) }; selected = emptySet() }) { Icon(Icons.Filled.PlayArrow, stringResource(R.string.resume)) }
                        IconButton({ selected.forEach { m.pause(it) }; selected = emptySet() }) { Icon(Icons.Filled.Pause, stringResource(R.string.pause)) }
                        IconButton({ confirmDelete = true }) { Icon(Icons.Filled.Delete, stringResource(R.string.delete)) }
                    },
                )
            } else if (searching) {
                val fr = remember { FocusRequester() }
                LaunchedEffect(Unit) { fr.requestFocus() }
                TopAppBar(
                    title = {
                        TextField(
                            query, { query = it }, singleLine = true,
                            placeholder = { Text(stringResource(R.string.search_hint)) },
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                            ),
                            modifier = Modifier.fillMaxWidth().focusRequester(fr),
                        )
                    },
                    navigationIcon = { IconButton({ searching = false; query = "" }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                )
            } else {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BarqLogo(34.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(stringResource(R.string.app_name), fontWeight = FontWeight.Bold, fontSize = 22.sp)
                        }
                    },
                    actions = {
                        IconButton({ act.openBrowser(null) }) { Icon(Icons.Filled.Public, stringResource(R.string.browser_short)) }
                        IconButton({ searching = true }) { Icon(Icons.Filled.Search, stringResource(R.string.search)) }
                        IconButton({ act.screen.value = Screen.FOLLOWS }) { Icon(Icons.Filled.RssFeed, stringResource(R.string.auto_follow)) }
                        Box {
                            var more by remember { mutableStateOf(false) }
                            IconButton({ more = true }) { Icon(Icons.Filled.MoreVert, null) }
                            DropdownMenu(more, { more = false }) {
                                DropdownMenuItem({ Text(stringResource(R.string.history)) }, { more = false; act.screen.value = Screen.HISTORY },
                                    leadingIcon = { Icon(Icons.Filled.History, null) })
                                DropdownMenuItem({ Text(stringResource(R.string.settings)) }, { more = false; act.screen.value = Screen.SETTINGS },
                                    leadingIcon = { Icon(Icons.Filled.Settings, null) })
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            }
        },
        floatingActionButton = {
            if (!selecting) {
                FloatingActionButton(
                    onClick = { act.addUrl.value = act.readClipboard() ?: "" },
                    containerColor = Color.Transparent,
                    shape = CircleShape,
                    modifier = Modifier.clip(CircleShape).background(BarqColors.Gradient),
                ) { Icon(Icons.Filled.Add, stringResource(R.string.new_download), tint = Color.White) }
            }
        },
    ) { pad ->
        LazyColumn(
            contentPadding = PaddingValues(top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 88.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "stats") { StatsStrip(items, live) }
            update?.let { u ->
                item(key = "update") {
                    Banner(Icons.Filled.SystemUpdate, stringResource(R.string.update_available, "0.1.${u.version}"),
                        if (updateProgress != null) stringResource(R.string.downloading_update, ((updateProgress ?: 0f) * 100).toInt()) else stringResource(R.string.install),
                    ) { scope.launch(Dispatchers.IO) { runCatching { Updater.install(act, u) } } }
                }
            }
            blocked?.let { b ->
                item(key = "blocked") {
                    Banner(Icons.Filled.Wifi, when (b) {
                        "wifi" -> stringResource(R.string.waiting_wifi)
                        "charging" -> stringResource(R.string.waiting_charging)
                        else -> stringResource(R.string.waiting_offline)
                    }, null) {}
                }
            }
            act.clipOffer.value?.let { clip ->
                item(key = "clip") {
                    ClipCard(clip, onDownload = { act.clipOffer.value = null; act.addUrl.value = clip }, onDismiss = { act.clipOffer.value = null })
                }
            }
            item(key = "filters") {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FILTERS.forEach { f ->
                        val count = when (f) {
                            "all" -> items.size
                            "active" -> items.count { it.active || it.status == Status.PAUSED }
                            "done" -> items.count { it.status == Status.DONE }
                            "failed" -> items.count { it.status == Status.FAILED }
                            else -> items.count { Naming.category(it.name) == f }
                        }
                        if (count > 0 || f == "all") {
                            FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text("${filterLabel(f)}  $count") })
                        }
                    }
                }
            }
            if (shown.isEmpty()) {
                item(key = "empty") { EmptyState(items.isEmpty()) { act.openBrowser(null) } }
            }
            if (groupByDay) {
                val today = dayStart(0)
                val yesterday = dayStart(1)
                val groups = listOf(
                    "today" to shown.filter { it.created >= today },
                    "yesterday" to shown.filter { it.created in yesterday until today },
                    "earlier" to shown.filter { it.created < yesterday },
                ).filter { it.second.isNotEmpty() }
                groups.forEach { (key, list) ->
                    item(key = "h_$key") {
                        DayHeader(
                            when (key) {
                                "today" -> stringResource(R.string.today)
                                "yesterday" -> stringResource(R.string.yesterday)
                                else -> stringResource(R.string.earlier)
                            }, list.size,
                        ) { selected = selected + list.map { it.id } } // tap a day: select that whole day
                    }
                    items(list, key = { it.id }) { item ->
                        ItemRow(act, item, live[item.id], selecting, item.id in selected,
                            onClick = { if (selecting) selected = selected.toggle(item.id) else act.openItem.value = item.id },
                            onLong = { selected = selected.toggle(item.id) })
                    }
                }
            } else {
                items(shown, key = { it.id }) { item ->
                    ItemRow(act, item, live[item.id], selecting, item.id in selected,
                        onClick = { if (selecting) selected = selected.toggle(item.id) else act.openItem.value = item.id },
                        onLong = { selected = selected.toggle(item.id) })
                }
            }
        }
    }

    if (confirmDelete) {
        DeleteDialog(selected.size, onDismiss = { confirmDelete = false }) { withFile ->
            m.remove(selected, withFile); selected = emptySet(); confirmDelete = false
        }
    }
    act.addUrl.value?.let { url -> AddSheet(act, url) { act.addUrl.value = null; act.addHeaders = emptyMap() } }
    act.openItem.value?.let { id ->
        val item = items.firstOrNull { it.id == id }
        if (item == null) act.openItem.value = null
        else DetailsSheet(act, item, live[id]) { act.openItem.value = null }
    }
}

private fun Set<String>.toggle(id: String) = if (id in this) this - id else this + id

@Composable
fun DeleteDialog(count: Int, onDismiss: () -> Unit, onDelete: (Boolean) -> Unit) {
    var withFile by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pluralStringResource(R.plurals.delete_n, count, count)) },
        text = {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { withFile = !withFile }) {
                Checkbox(withFile, { withFile = it })
                Text(stringResource(R.string.delete_files_too))
            }
        },
        confirmButton = { TextButton({ onDelete(withFile) }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun StatsStrip(items: List<Item>, live: Map<String, Live>) {
    val running = items.filter { it.status == Status.RUNNING }
    val speed = running.sumOf { live[it.id]?.speed ?: 0.0 }
    val doneToday = items.count { it.status == Status.DONE && it.finished >= dayStart(0) }
    val bytesToday = items.filter { it.status == Status.DONE && it.finished >= dayStart(0) }.sumOf { it.total.coerceAtLeast(0) }
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.speed_now), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if (speed > 0) Fmt.speed(speed) else "—", fontSize = 24.sp, fontWeight = FontWeight.Bold)
            }
            Stat(stringResource(R.string.stat_active), running.size.toString())
            Spacer(Modifier.width(16.dp))
            Stat(stringResource(R.string.stat_today), "$doneToday · ${Fmt.size(bytesToday)}")
        }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.End) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun Banner(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, action: String?, onAction: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (action != null) TextButton(onAction) { Text(action) }
        }
    }
}

@Composable
private fun ClipCard(url: String, onDownload: () -> Unit, onDismiss: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.ContentPaste, null)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.clip_title), fontWeight = FontWeight.SemiBold)
                Text(url, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onDownload) { Text(stringResource(R.string.download)) }
            IconButton(onDismiss) { Icon(Icons.Filled.Close, stringResource(R.string.dismiss)) }
        }
    }
}

@Composable
private fun DayHeader(title: String, count: Int, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(8.dp))
        Text(count.toString(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 7.dp, vertical = 1.dp))
    }
}

@Composable
private fun EmptyState(nothingYet: Boolean, onBrowser: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        BarqLogo(88.dp)
        Spacer(Modifier.height(16.dp))
        Text(stringResource(if (nothingYet) R.string.empty_title else R.string.empty_filter), style = MaterialTheme.typography.titleMedium)
        if (nothingYet) {
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.empty_hint), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            androidx.compose.material3.FilledTonalButton(onBrowser) {
                Icon(Icons.Filled.Public, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.browser_open))
            }
        }
    }
}

@Composable
fun statusText(item: Item, live: Live?): String {
    return when (item.status) {
        Status.RUNNING -> listOfNotNull(
            Fmt.progress(item.done, item.total),
            live?.speed?.takeIf { it > 0 }?.let { Fmt.speed(it) },
            live?.eta?.let { stringResource(R.string.left, Fmt.duration(it)) },
        ).joinToString(" · ")
        Status.QUEUED -> stringResource(R.string.st_queued)
        Status.WAITING -> stringResource(R.string.st_waiting)
        Status.PAUSED -> stringResource(R.string.st_paused) + if (item.done > 0) " · " + Fmt.progress(item.done, item.total) else ""
        Status.PROCESSING -> stringResource(R.string.fixing_video)
        Status.DONE -> listOf(Fmt.size(item.total), item.site).filter { it.isNotBlank() }.joinToString(" · ")
        Status.FAILED -> item.error ?: stringResource(R.string.download_failed)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ItemRow(act: MainActivity, item: Item, live: Live?, selecting: Boolean, isSelected: Boolean, onClick: () -> Unit, onLong: () -> Unit) {
    val m = act.barq.manager
    val bg = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp).clip(RoundedCornerShape(16.dp)).background(bg)
            .combinedClickable(onClick = onClick, onLongClick = onLong).padding(horizontal = 10.dp, vertical = 10.dp)
            .animateContentSize(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) {
            Checkbox(isSelected, { onClick() })
        } else if (item.thumbnail != null && item.status != Status.DONE) {
            AsyncImage(item.thumbnail, null, contentScale = ContentScale.Crop, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)))
        } else {
            FileTile(item.name)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            val color = when (item.status) {
                Status.FAILED -> MaterialTheme.colorScheme.error
                Status.DONE -> MaterialTheme.colorScheme.onSurfaceVariant
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Text(statusText(item, live), style = MaterialTheme.typography.bodySmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            AnimatedVisibility(item.status == Status.RUNNING || item.status == Status.PAUSED || item.status == Status.WAITING || item.status == Status.PROCESSING) {
                val p by animateFloatAsState(item.percent, label = "p")
                Box(Modifier.padding(top = 6.dp)) {
                    if (item.total > 0 && item.status != Status.PROCESSING) {
                        LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                            color = if (item.status == Status.RUNNING) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest, drawStopIndicator = {})
                    } else if (item.status == Status.RUNNING || item.status == Status.PROCESSING) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest)
                    }
                }
            }
        }
        if (!selecting) {
            when (item.status) {
                Status.RUNNING, Status.QUEUED, Status.WAITING -> IconButton({ m.pause(item.id) }) { Icon(Icons.Filled.Pause, stringResource(R.string.pause)) }
                Status.PAUSED -> IconButton({ m.resume(item.id) }) { Icon(Icons.Filled.PlayArrow, stringResource(R.string.resume)) }
                Status.FAILED -> IconButton({ m.retry(item.id) }) { Icon(Icons.Filled.Refresh, stringResource(R.string.retry), tint = MaterialTheme.colorScheme.error) }
                Status.DONE -> IconButton({
                    Notifier.openFileIntent(act, File(item.path))?.let { runCatching { act.startActivity(it) } }
                }) { Icon(Icons.AutoMirrored.Filled.OpenInNew, stringResource(R.string.open), tint = BarqColors.Ok) }
                Status.PROCESSING -> Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(12.dp))
            }
        }
    }
}
