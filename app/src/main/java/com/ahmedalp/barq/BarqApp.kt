package com.ahmedalp.barq

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.ahmedalp.barq.core.Conditions
import com.ahmedalp.barq.core.DownloadManager
import com.ahmedalp.barq.core.Updater
import com.ahmedalp.barq.core.Video
import com.ahmedalp.barq.data.Settings
import com.ahmedalp.barq.data.Store
import com.ahmedalp.barq.follow.FollowWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BarqApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    lateinit var store: Store
    lateinit var settings: Settings
    lateinit var conditions: Conditions
    lateinit var manager: DownloadManager

    override fun onCreate() {
        super.onCreate()
        app = this
        store = Store(this)
        settings = Settings(this)
        conditions = Conditions(this)
        manager = DownloadManager(this)
        createChannels()
        scope.launch(Dispatchers.IO) {
            Video.init(this@BarqApp)
            // Updating replaces yt-dlp's files: wait so it doesn't slow down a link opened right at start.
            kotlinx.coroutines.delay(60_000)
            if (settings.autoUpdateYtdlp && System.currentTimeMillis() - settings.lastYtdlpUpdate > 24 * 3600_000L) {
                runCatching { Video.update(this@BarqApp) }
            }
        }
        scope.launch(Dispatchers.IO) {
            if (settings.autoCheckApp && System.currentTimeMillis() - settings.lastAppCheck > 6 * 3600_000L) {
                runCatching { Updater.check(this@BarqApp) }
            }
        }
        scope.launch(Dispatchers.IO) {
            com.ahmedalp.barq.core.AdBlock.load(this@BarqApp)
            runCatching { com.ahmedalp.barq.core.AdBlock.refresh(this@BarqApp) }
        }
        manager.start()
        FollowWorker.schedule(this)
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_PROGRESS, getString(R.string.ch_progress), NotificationManager.IMPORTANCE_LOW)
                .apply { setShowBadge(false) }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_DONE, getString(R.string.ch_done), NotificationManager.IMPORTANCE_DEFAULT)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_FOLLOW, getString(R.string.ch_follow), NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    companion object {
        const val CH_PROGRESS = "progress"
        const val CH_DONE = "done"
        const val CH_FOLLOW = "follow"
        lateinit var app: BarqApp
            private set
    }
}

val Context.barq: BarqApp get() = applicationContext as BarqApp
