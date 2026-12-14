package com.ahmedalp.barq.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

val JSON = Json { ignoreUnknownKeys = true; encodeDefaults = true }

/** Small JSON files in the app folder: downloads, history, follows. */
class Store(context: Context) {
    private val dir = File(context.filesDir, "data").apply { mkdirs() }
    val stateDir = File(context.filesDir, "state").apply { mkdirs() }

    private inline fun <reified T> read(name: String, default: T): T = try {
        val f = File(dir, name)
        if (f.exists()) JSON.decodeFromString<T>(f.readText()) else default
    } catch (e: Exception) {
        default
    }

    private inline fun <reified T> write(name: String, value: T) {
        synchronized(this) {
            val f = File(dir, name)
            val tmp = File(dir, "$name.tmp")
            tmp.writeText(JSON.encodeToString(value))
            if (!tmp.renameTo(f)) {
                f.delete(); tmp.renameTo(f)
            }
        }
    }

    fun loadItems(): List<Item> = read("items.json", emptyList())
    fun saveItems(items: List<Item>) = write("items.json", items)
    fun loadHistory(): List<HistoryEntry> = read("history.json", emptyList())
    fun saveHistory(h: List<HistoryEntry>) = write("history.json", h)
    fun loadFollows(): List<Follow> = read("follows.json", emptyList())
    fun saveFollows(f: List<Follow>) = write("follows.json", f)
}

/** User settings (SharedPreferences), observable from the UI. */
class Settings(context: Context) {
    private val p: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    private fun bump() { _version.value++ }
    private fun bool(k: String, d: Boolean) = p.getBoolean(k, d)
    private fun setBool(k: String, v: Boolean) { p.edit().putBoolean(k, v).apply(); bump() }
    private fun int(k: String, d: Int) = p.getInt(k, d)
    private fun setInt(k: String, v: Int) { p.edit().putInt(k, v).apply(); bump() }
    private fun str(k: String, d: String) = p.getString(k, d) ?: d
    private fun setStr(k: String, v: String) { p.edit().putString(k, v).apply(); bump() }

    var connections: Int get() = int("connections", 8); set(v) = setInt("connections", v)
    var maxAtOnce: Int get() = int("max_at_once", 3); set(v) = setInt("max_at_once", v)
    /** KB/s, 0 = unlimited */
    var speedLimit: Int get() = int("speed_limit", 0); set(v) = setInt("speed_limit", v)
    var wifiOnly: Boolean get() = bool("wifi_only", false); set(v) = setBool("wifi_only", v)
    var chargingOnly: Boolean get() = bool("charging_only", false); set(v) = setBool("charging_only", v)
    var sortByType: Boolean get() = bool("sort_by_type", true); set(v) = setBool("sort_by_type", v)
    var quickShare: Boolean get() = bool("quick_share", true); set(v) = setBool("quick_share", v)
    var fixVideos: Boolean get() = bool("fix_videos", true); set(v) = setBool("fix_videos", v)
    var showInGallery: Boolean get() = bool("gallery", true); set(v) = setBool("gallery", v)
    var clipboardOffer: Boolean get() = bool("clipboard", true); set(v) = setBool("clipboard", v)
    var notifyDone: Boolean get() = bool("notify_done", true); set(v) = setBool("notify_done", v)
    var groupByDay: Boolean get() = bool("group_by_day", true); set(v) = setBool("group_by_day", v)
    var autoUpdateYtdlp: Boolean get() = bool("auto_ytdlp", true); set(v) = setBool("auto_ytdlp", v)
    var autoCheckApp: Boolean get() = bool("auto_app_update", true); set(v) = setBool("auto_app_update", v)
    /** system | dark | light */
    var theme: String get() = str("theme", "system"); set(v) = setStr("theme", v)
    /** 0 = best */
    var videoHeight: Int get() = int("video_height", 1080); set(v) = setInt("video_height", v)
    var adBlock: Boolean get() = bool("ad_block", true); set(v) = setBool("ad_block", v)
    /** Sites where the ad blocker is off (because it broke something there). */
    var adAllow: Set<String>
        get() = p.getStringSet("ad_allow", emptySet()) ?: emptySet()
        set(v) { p.edit().putStringSet("ad_allow", v).apply(); bump() }
    var lastClip: String get() = str("last_clip", ""); set(v) { p.edit().putString("last_clip", v).apply() }
    var lastYtdlpUpdate: Long get() = p.getLong("ytdlp_update", 0); set(v) { p.edit().putLong("ytdlp_update", v).apply() }
    var lastAppCheck: Long get() = p.getLong("app_check", 0); set(v) { p.edit().putLong("app_check", v).apply() }
}
