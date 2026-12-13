package com.ahmedalp.barq.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ahmedalp.barq.R
import com.ahmedalp.barq.barq
import com.ahmedalp.barq.data.Follow
import com.ahmedalp.barq.data.FollowKind
import com.ahmedalp.barq.follow.Found
import com.ahmedalp.barq.follow.Follows
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** Auto-follow: channels, feeds and "Watch any page". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FollowScreen(act: MainActivity, onBack: () -> Unit) {
    val list by Follows.list.collectAsState()
    val checking by Follows.checking.collectAsState()
    val scope = rememberCoroutineScope()
    var adding by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.auto_follow)) },
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                actions = {
                    if (list.isNotEmpty()) IconButton({ list.forEach { f -> act.barq.scope.launch { Follows.check(act, f.id) } } }) {
                        Icon(Icons.Filled.Refresh, stringResource(R.string.check_now))
                    }
                })
        },
        floatingActionButton = {
            FloatingActionButton({ adding = true }) { Icon(Icons.Filled.Add, stringResource(R.string.add_follow)) }
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = pad.calculateTopPadding() + 4.dp, bottom = 96.dp)) {
            if (list.isEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.RssFeed, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(R.string.follow_empty_title), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.follow_empty_hint), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            items(list, key = { it.id }) { f ->
                FollowCard(f, f.id in checking,
                    onCheck = { act.barq.scope.launch { Follows.check(act, f.id) } },
                    onToggle = { on -> Follows.update(f.id) { it.copy(enabled = on) } },
                    onDelete = { Follows.remove(f.id) })
            }
        }
    }
    if (adding) AddFollowDialog(act, act.addUrl.value ?: "") { adding = false }
}

@Composable
private fun kindIcon(k: FollowKind) = when (k) {
    FollowKind.CHANNEL -> Icons.Filled.Subscriptions
    FollowKind.FEED -> Icons.Filled.RssFeed
    FollowKind.PAGE -> Icons.Filled.Language
}

@Composable
private fun FollowCard(f: Follow, checking: Boolean, onCheck: () -> Unit, onToggle: (Boolean) -> Unit, onDelete: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp), shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(kindIcon(f.kind), null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(f.name.ifBlank { f.url }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(f.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Switch(f.enabled, onToggle)
            }
            Spacer(Modifier.height(6.dp))
            val last = if (f.lastCheck > 0) DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(f.lastCheck)) else stringResource(R.string.never)
            val bits = mutableListOf(
                when (f.kind) {
                    FollowKind.CHANNEL -> stringResource(R.string.kind_channel)
                    FollowKind.FEED -> stringResource(R.string.kind_feed)
                    FollowKind.PAGE -> stringResource(R.string.kind_page)
                },
                stringResource(R.string.every_n_hours, f.everyHours),
                stringResource(R.string.last_check, last),
            )
            if (f.filter.isNotBlank()) bits += "“${f.filter}”"
            if (f.newCount > 0) bits += pluralStringResource(R.plurals.n_downloaded, f.newCount, f.newCount)
            Text(bits.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!f.primed && f.lastCheck == 0L) Text(stringResource(R.string.first_check_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            f.lastError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 2) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                if (checking) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else TextButton(onCheck) { Text(stringResource(R.string.check_now)) }
                IconButton(onDelete) { Icon(Icons.Filled.Delete, stringResource(R.string.delete)) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddFollowDialog(act: MainActivity, initial: String, onClose: () -> Unit) {
    var url by remember { mutableStateOf(initial) }
    var kind by remember { mutableStateOf<FollowKind?>(null) }
    var filter by remember { mutableStateOf("") }
    var audio by remember { mutableStateOf(false) }
    var every by remember { mutableIntStateOf(6) }
    var testing by remember { mutableStateOf(false) }
    var test by remember { mutableStateOf<Pair<String, List<Found>>?>(null) }
    var testError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val effective = kind ?: Follows.guessKind(url)

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.add_follow)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(url, { url = it; test = null }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.follow_url)) }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FollowKind.entries.forEach { k ->
                        FilterChip(effective == k, { kind = k; test = null }, label = {
                            Text(when (k) {
                                FollowKind.CHANNEL -> stringResource(R.string.kind_channel)
                                FollowKind.FEED -> stringResource(R.string.kind_feed)
                                FollowKind.PAGE -> stringResource(R.string.kind_page)
                            })
                        })
                    }
                }
                if (effective == FollowKind.PAGE) {
                    Text(stringResource(R.string.watch_page_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(filter, { filter = it; test = null }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.link_filter)) },
                    placeholder = { Text(stringResource(R.string.link_filter_hint)) }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.check_every))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 3, 6, 12, 24).forEach { h -> FilterChip(every == h, { every = h }, label = { Text(stringResource(R.string.n_hours_short, h)) }) }
                }
                if (effective != FollowKind.PAGE) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.audio_only), Modifier.weight(1f)); Switch(audio, { audio = it })
                    }
                }
                Spacer(Modifier.height(4.dp))
                TextButton({
                    testing = true; testError = null
                    scope.launch {
                        val r = runCatching { Follows.look(act, Follow("test", url.trim(), effective, filter = filter)) }
                        testing = false
                        test = r.getOrNull(); testError = r.exceptionOrNull()?.message?.lines()?.lastOrNull { it.isNotBlank() }
                    }
                }, enabled = url.startsWith("http") && !testing) { Text(stringResource(if (testing) R.string.testing else R.string.test)) }
                testError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                test?.let { (title, found) ->
                    Text(pluralStringResource(R.plurals.test_found, found.size, found.size, title), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    Column(Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState())) {
                        found.take(30).forEach { Text("• ${it.title}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton({
                val f = Follows.add(url, effective, filter, audio, every, act.barq.settings.videoHeight)
                act.barq.scope.launch { Follows.check(act, f.id) }
                onClose()
            }, enabled = url.startsWith("http")) { Text(stringResource(R.string.follow)) }
        },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}
