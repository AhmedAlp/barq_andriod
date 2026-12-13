package com.ahmedalp.barq.ui

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ahmedalp.barq.R
import com.ahmedalp.barq.barq
import com.ahmedalp.barq.core.Notifier
import com.ahmedalp.barq.data.Status
import java.io.File
import java.text.DateFormat
import java.util.Date

/** Everything ever downloaded (also after it was removed from the list). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(act: MainActivity, onBack: () -> Unit) {
    val history by act.barq.manager.history.collectAsState()
    var q by remember { mutableStateOf("") }
    val shown = history.asReversed().filter { q.isBlank() || it.title.contains(q, true) || it.url.contains(q, true) }
    val df = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
    Scaffold(topBar = {
        TopAppBar(title = { Text(stringResource(R.string.history)) },
            navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
            actions = { IconButton({ act.barq.manager.clearHistory() }) { Icon(Icons.Filled.DeleteSweep, stringResource(R.string.clear_history)) } })
    }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = pad.calculateTopPadding(), bottom = 24.dp)) {
            item {
                OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    placeholder = { Text(stringResource(R.string.search_history)) }, singleLine = true)
            }
            items(shown, key = { it.at.toString() + it.url }) { h ->
                Row(Modifier.fillMaxWidth().clickable {
                    Notifier.openFileIntent(act, File(h.path))?.let { runCatching { act.startActivity(it) } }
                }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    FileTile(h.path.substringAfterLast('/'), 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(h.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(df.format(Date(h.at)) + if (!File(h.path).exists()) " · " + stringResource(R.string.file_missing) else "",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** Home-screen widget: what's downloading, and a button that downloads the copied link. */
class BarqWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) = refresh(context)

    companion object {
        private var last = 0L
        private var pending = false
        private val handler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }

        fun refresh(context: Context) {
            val now = System.currentTimeMillis()
            if (now - last < 1500) {
                // Too soon: draw once more a moment later so the last change isn't lost.
                if (!pending) {
                    pending = true
                    handler.postDelayed({ pending = false; refresh(context) }, 1600)
                }
                return
            }
            last = now
            try {
                val mgr = AppWidgetManager.getInstance(context)
                val ids = mgr.getAppWidgetIds(ComponentName(context, BarqWidget::class.java))
                if (ids.isEmpty()) return
                val items = context.barq.manager.items.value
                val running = items.count { it.status == Status.RUNNING }
                val queued = items.count { it.status == Status.QUEUED || it.status == Status.WAITING }
                val speed = context.barq.manager.live.value.values.sumOf { it.speed }
                val status = when {
                    running > 0 -> context.resources.getQuantityString(R.plurals.n_downloading, running, running) +
                        (if (speed > 0) " · " + Fmt.speed(speed) else "")
                    queued > 0 -> context.resources.getQuantityString(R.plurals.n_queued, queued, queued)
                    else -> context.getString(R.string.widget_idle)
                }
                val v = RemoteViews(context.packageName, R.layout.widget)
                v.setTextViewText(R.id.widget_status, status)
                val open = PendingIntent.getActivity(context, 10, Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                val add = PendingIntent.getActivity(context, 11,
                    Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_ADD_CLIPBOARD)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                v.setOnClickPendingIntent(R.id.widget_root, open)
                v.setOnClickPendingIntent(R.id.widget_paste, add)
                mgr.updateAppWidget(ids, v)
            } catch (_: Exception) {
            }
        }
    }
}
