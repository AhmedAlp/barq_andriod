package com.ahmedalp.barq.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.barq.engine.Naming
import com.ahmedalp.barq.R
import com.ahmedalp.barq.barq
import com.ahmedalp.barq.core.Notifier
import com.ahmedalp.barq.data.Item
import com.ahmedalp.barq.data.Kind
import com.ahmedalp.barq.data.Live
import com.ahmedalp.barq.data.Status
import java.io.File
import java.text.DateFormat
import java.util.Date

/** The phone version of the desktop's sliding details panel. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailsSheet(act: MainActivity, item: Item, live: Live?, onClose: () -> Unit) {
    val m = act.barq.manager
    var confirmDelete by remember { mutableStateOf(false) }
    val file = File(item.path)
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FileTile(item.name, 56.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 3)
                    Text(statusText(item, live), style = MaterialTheme.typography.bodySmall,
                        color = if (item.status == Status.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (item.status != Status.DONE && item.total > 0) {
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(progress = { item.percent }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest, drawStopIndicator = {})
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (item.status) {
                    Status.DONE -> {
                        Action(Icons.AutoMirrored.Filled.OpenInNew, stringResource(R.string.open)) {
                            Notifier.openFileIntent(act, file)?.let { runCatching { act.startActivity(it) } }
                                ?: Toast.makeText(act, R.string.file_missing, Toast.LENGTH_SHORT).show()
                        }
                        Action(Icons.Filled.Share, stringResource(R.string.share)) {
                            Notifier.shareIntent(act, file)?.let { act.startActivity(Intent.createChooser(it, null)) }
                        }
                    }
                    Status.PAUSED -> Action(Icons.Filled.PlayArrow, stringResource(R.string.resume)) { m.resume(item.id) }
                    Status.FAILED -> Action(Icons.Filled.Refresh, stringResource(R.string.retry)) { m.retry(item.id) }
                    Status.PROCESSING -> {}
                    else -> Action(Icons.Filled.Pause, stringResource(R.string.pause)) { m.pause(item.id) }
                }
                if (item.status == Status.QUEUED || item.status == Status.PAUSED) {
                    Action(Icons.Filled.VerticalAlignTop, stringResource(R.string.start_first)) { m.moveTo(item.id, top = true) }
                }
                Action(Icons.Filled.ContentCopy, stringResource(R.string.copy_link)) {
                    act.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("link", item.url))
                    act.barq.settings.lastClip = item.url
                    Toast.makeText(act, R.string.copied, Toast.LENGTH_SHORT).show()
                }
                if (item.status == Status.DONE) {
                    Action(Icons.Filled.Download, stringResource(R.string.download_again)) {
                        m.add(item.url, item.kind, title = item.title, height = item.height, audio = item.audio, headers = item.headers, thumbnail = item.thumbnail)
                        onClose()
                    }
                    if (Naming.category(item.name) == "Video") {
                        Action(Icons.Filled.AutoFixHigh, stringResource(R.string.fix_video)) { m.fixVideo(item.id) }
                    }
                }
                Action(Icons.Filled.Delete, stringResource(R.string.delete)) { confirmDelete = true }
            }
            Spacer(Modifier.height(16.dp))
            Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    val df = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                    if (item.status == Status.RUNNING && live != null) {
                        InfoRow(stringResource(R.string.speed), Fmt.speed(live.speed).ifBlank { "—" })
                        InfoRow(stringResource(R.string.connections), live.connections.toString())
                    }
                    InfoRow(stringResource(R.string.size), if (item.total > 0) Fmt.size(item.total) else stringResource(R.string.size_unknown))
                    if (item.site.isNotBlank()) InfoRow(stringResource(R.string.website), item.site)
                    InfoRow(stringResource(R.string.kind), stringResource(if (item.kind == Kind.VIDEO) R.string.kind_video else R.string.kind_file))
                    if (item.path.isNotBlank()) InfoRow(stringResource(R.string.saved_in), file.parent?.substringAfter("/0/") ?: "")
                    InfoRow(stringResource(R.string.added), df.format(Date(item.created)))
                    if (item.finished > 0) InfoRow(stringResource(R.string.finished), df.format(Date(item.finished)))
                    InfoRow(stringResource(R.string.link), item.url, last = true)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (confirmDelete) {
        DeleteDialog(1, onDismiss = { confirmDelete = false }) { withFile ->
            m.remove(listOf(item.id), withFile); confirmDelete = false; onClose()
        }
    }
}

@Composable
private fun Action(icon: ImageVector, label: String, onClick: () -> Unit) {
    AssistChip(onClick = onClick, label = { Text(label) }, leadingIcon = { Icon(icon, null) }, shape = RoundedCornerShape(12.dp))
}

@Composable
private fun InfoRow(label: String, value: String, last: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(label, Modifier.width(110.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 4)
    }
    if (!last) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}
