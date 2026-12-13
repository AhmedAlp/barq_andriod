package com.ahmedalp.barq.core

import android.content.Context
import android.os.Environment
import android.webkit.CookieManager
import app.barq.engine.Naming
import com.ahmedalp.barq.data.Settings
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

object Http {
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(40, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    /** Cookies the user has from signing in to a site inside Barq's web views. */
    fun cookiesFor(url: String): String? = try {
        CookieManager.getInstance().getCookie(url)?.takeIf { it.isNotBlank() }
    } catch (e: Throwable) {
        null
    }
}

/** Where downloads are saved: Download/Barq[/Video|Music|…]. Files there show up in Gallery and music apps. */
object Paths {
    fun root(): File = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Barq")

    fun folderFor(settings: Settings, name: String): File {
        val cat = Naming.category(name)
        val dir = if (settings.sortByType && cat != "Other") File(root(), cat) else root()
        dir.mkdirs()
        return dir
    }

    fun videoFolder(settings: Settings, audio: Boolean): File {
        val dir = if (!settings.sortByType) root() else File(root(), if (audio) "Music" else "Video")
        dir.mkdirs()
        return dir
    }

    fun state(context: Context, id: String): File = File(File(context.filesDir, "state").apply { mkdirs() }, "$id.json")
}
