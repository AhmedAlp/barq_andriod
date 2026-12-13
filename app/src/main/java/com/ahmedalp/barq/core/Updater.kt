package com.ahmedalp.barq.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import com.ahmedalp.barq.BuildConfig
import com.ahmedalp.barq.barq
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.Request
import org.json.JSONObject
import java.io.File

/** Barq updates from the rolling "latest" GitHub release, like the desktop app. */
object Updater {
    data class Available(val version: Int, val apkUrl: String)

    private val _available = MutableStateFlow<Available?>(null)
    val available: StateFlow<Available?> = _available.asStateFlow()
    private val _progress = MutableStateFlow<Float?>(null)
    val progress: StateFlow<Float?> = _progress.asStateFlow()

    private fun apkName(): String = when (Build.SUPPORTED_ABIS.firstOrNull()) {
        "arm64-v8a" -> "Barq-arm64.apk"
        "armeabi-v7a" -> "Barq-arm32.apk"
        "x86_64" -> "Barq-x86_64.apk"
        else -> "Barq-universal.apk"
    }

    /** Returns the newer version, or null when Barq is up to date. */
    fun check(context: Context): Available? {
        context.barq.settings.lastAppCheck = System.currentTimeMillis()
        val req = Request.Builder()
            .url("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/tags/latest")
            .header("Accept", "application/vnd.github+json")
            .build()
        val json = Http.client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) return null
            JSONObject(r.body!!.string())
        }
        val assets = json.optJSONArray("assets") ?: return null
        var versionUrl: String? = null
        var apk: String? = null
        val want = apkName()
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            when (a.optString("name")) {
                "version.txt" -> versionUrl = a.optString("browser_download_url")
                want -> apk = a.optString("browser_download_url")
            }
        }
        if (versionUrl == null || apk == null) return null
        val v = Http.client.newCall(Request.Builder().url(versionUrl).build()).execute().use { it.body?.string()?.trim()?.toIntOrNull() } ?: return null
        val a = if (v > BuildConfig.VERSION_CODE) Available(v, apk) else null
        _available.value = a
        return a
    }

    /** Downloads the APK and opens Android's installer. */
    fun install(context: Context, a: Available) {
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        val dir = File(context.cacheDir, "update").apply { mkdirs() }
        val f = File(dir, "Barq-${a.version}.apk")
        _progress.value = 0f
        try {
            Http.client.newCall(Request.Builder().url(a.apkUrl).build()).execute().use { r ->
                if (!r.isSuccessful) throw IllegalStateException("HTTP ${r.code}")
                val body = r.body!!
                val total = body.contentLength()
                f.outputStream().use { out ->
                    val input = body.byteStream()
                    val buf = ByteArray(256 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        out.write(buf, 0, n); done += n
                        if (total > 0) _progress.value = done.toFloat() / total
                    }
                }
            }
        } finally {
            _progress.value = null
        }
        val i = Intent(Intent.ACTION_VIEW)
            .setDataAndType(Notifier.uriFor(context, f), "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(i)
    }
}
