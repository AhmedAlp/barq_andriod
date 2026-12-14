package com.ahmedalp.barq.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import com.ahmedalp.barq.BuildConfig
import com.ahmedalp.barq.R
import com.ahmedalp.barq.barq
import com.ahmedalp.barq.core.Paths
import com.ahmedalp.barq.core.Updater
import com.ahmedalp.barq.core.Video
import com.ahmedalp.barq.follow.FollowWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(act: MainActivity, onBack: () -> Unit) {
    val s = act.barq.settings
    val v by s.version.collectAsState()
    val ytVersion by Video.version.collectAsState()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf("") }
    v.hashCode() // read so the screen redraws when a setting changes

    Scaffold(topBar = {
        TopAppBar(title = { Text(stringResource(R.string.settings)) },
            navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } })
    }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 24.dp)) {
            item {
                Section(stringResource(R.string.s_general))
                Choice(stringResource(R.string.language), listOf("" to stringResource(R.string.lang_system), "en" to "English", "ar" to "العربية", "tr" to "Türkçe"),
                    AppCompatDelegate.getApplicationLocales().toLanguageTags().substringBefore('-').substringBefore(',')) { tag ->
                    AppCompatDelegate.setApplicationLocales(if (tag.isEmpty()) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag))
                }
                Choice(stringResource(R.string.theme), listOf("system" to stringResource(R.string.theme_system), "dark" to stringResource(R.string.theme_dark), "light" to stringResource(R.string.theme_light)), s.theme) { s.theme = it }
                Toggle(stringResource(R.string.group_by_day), null, s.groupByDay) { s.groupByDay = it }

                Section(stringResource(R.string.s_downloads))
                SliderRow(stringResource(R.string.connections_n, s.connections), s.connections, 1..16) { s.connections = it }
                SliderRow(stringResource(R.string.at_once_n, s.maxAtOnce), s.maxAtOnce, 1..6) { s.maxAtOnce = it }
                SliderRow(
                    if (s.speedLimit == 0) stringResource(R.string.speed_limit_none) else stringResource(R.string.speed_limit_n, Fmt.size(s.speedLimit * 1024L) + "/s"),
                    LIMITS.indexOf(s.speedLimit).coerceAtLeast(0), 0 until LIMITS.size,
                ) { s.speedLimit = LIMITS[it] }
                Toggle(stringResource(R.string.sort_by_type), Paths.root().path.substringAfter("/0/"), s.sortByType) { s.sortByType = it }
                Toggle(stringResource(R.string.quick_share), stringResource(R.string.quick_share_desc), s.quickShare) { s.quickShare = it }
                Toggle(stringResource(R.string.fix_videos), stringResource(R.string.fix_videos_desc), s.fixVideos) { s.fixVideos = it }
                Toggle(stringResource(R.string.show_in_gallery), null, s.showInGallery) { s.showInGallery = it }

                Section(stringResource(R.string.s_phone))
                Toggle(stringResource(R.string.wifi_only), stringResource(R.string.wifi_only_desc), s.wifiOnly) {
                    s.wifiOnly = it; FollowWorker.schedule(act)
                }
                Toggle(stringResource(R.string.charging_only), stringResource(R.string.charging_only_desc), s.chargingOnly) { s.chargingOnly = it }
                Toggle(stringResource(R.string.clipboard_offer), null, s.clipboardOffer) { s.clipboardOffer = it }
                Toggle(stringResource(R.string.notify_done), null, s.notifyDone) { s.notifyDone = it }
                BatteryRow(act)

                Toggle(stringResource(R.string.ad_block_setting), stringResource(R.string.ad_block_desc), s.adBlock) { s.adBlock = it }

                Section(stringResource(R.string.s_video))
                Choice(stringResource(R.string.default_quality), listOf(0 to stringResource(R.string.best), 2160 to "4K", 1080 to "1080p", 720 to "720p", 480 to "480p"),
                    s.videoHeight) { s.videoHeight = it }

                Section(stringResource(R.string.s_updates))
                Toggle(stringResource(R.string.auto_ytdlp), stringResource(R.string.ytdlp_version, ytVersion.ifBlank { "…" }), s.autoUpdateYtdlp) { s.autoUpdateYtdlp = it }
                Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton({
                        busy = "yt"
                        scope.launch {
                            val r = withContext(Dispatchers.IO) { runCatching { Video.update(act) } }
                            busy = ""
                            Toast.makeText(act, when {
                                r.isFailure -> act.getString(R.string.update_failed)
                                r.getOrNull() == true -> act.getString(R.string.ytdlp_updated)
                                else -> act.getString(R.string.up_to_date)
                            }, Toast.LENGTH_SHORT).show()
                        }
                    }, enabled = busy.isEmpty()) { Text(stringResource(if (busy == "yt") R.string.updating else R.string.update_ytdlp)) }
                    OutlinedButton({
                        busy = "app"
                        scope.launch {
                            val r = withContext(Dispatchers.IO) { runCatching { Updater.check(act) } }
                            busy = ""
                            if (r.getOrNull() == null) Toast.makeText(act, if (r.isFailure) R.string.update_failed else R.string.up_to_date, Toast.LENGTH_SHORT).show()
                            else onBack()
                        }
                    }, enabled = busy.isEmpty()) { Text(stringResource(R.string.check_app_update)) }
                }
                Toggle(stringResource(R.string.auto_app_update), stringResource(R.string.version_n, BuildConfig.VERSION_NAME), s.autoCheckApp) { s.autoCheckApp = it }
                Spacer(Modifier.height(24.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    BarqLogo(28.dp); Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.about), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private val LIMITS = listOf(0, 128, 256, 512, 1024, 2048, 5120, 10240)

@Composable
private fun Section(title: String) {
    Text(title, Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 6.dp), color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
}

@Composable
private fun Toggle(title: String, desc: String?, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!value) }.padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (desc != null) Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(value, onChange)
    }
}

@Composable
private fun SliderRow(title: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
        Text(title)
        Slider(value.toFloat(), { onChange(it.toInt()) }, valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first - 1).coerceAtLeast(0))
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun <T> Choice(title: String, options: List<Pair<T, String>>, current: T, onPick: (T) -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text(title)
        Spacer(Modifier.height(6.dp))
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (k, label) -> FilterChip(current == k, { onPick(k) }, label = { Text(label) }) }
        }
    }
}

@SuppressLint("BatteryLife")
@Composable
private fun BatteryRow(act: MainActivity) {
    val pm = act.getSystemService(PowerManager::class.java)
    val ok = pm.isIgnoringBatteryOptimizations(act.packageName)
    Row(Modifier.fillMaxWidth().clickable(enabled = !ok) {
        runCatching {
            act.startActivity(Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${act.packageName}")))
        }
    }.padding(horizontal = 20.dp, vertical = 10.dp)) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.background_title))
            Text(stringResource(if (ok) R.string.background_ok else R.string.background_desc), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
