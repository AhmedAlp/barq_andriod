package com.ahmedalp.barq.core

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.FileProvider
import com.ahmedalp.barq.BarqApp
import com.ahmedalp.barq.R
import com.ahmedalp.barq.barq
import com.ahmedalp.barq.data.Item
import com.ahmedalp.barq.data.Status
import com.ahmedalp.barq.ui.Fmt
import com.ahmedalp.barq.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/** Keeps downloads running while Barq is in the background, with a live progress notification. */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var wake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        goForeground()
        wake = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Barq:downloads").apply { setReferenceCounted(false); acquire(6 * 3600_000L) }
        scope.launch {
            while (isActive) {
                val m = barq.manager
                if (m.items.value.none { it.active }) {
                    ServiceCompat.stopForeground(this@DownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    break
                }
                getSystemService(NotificationManager::class.java).notify(ID, Notifier.progress(this@DownloadService))
                delay(1000)
            }
        }
    }

    private fun goForeground() {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        ServiceCompat.startForeground(this, ID, Notifier.progress(this), type)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        goForeground()
        return START_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        barq.manager.pauseAll()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        wake?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    companion object {
        const val ID = 1
        fun refresh(context: Context) {
            if (context.barq.manager.items.value.none { it.active }) {
                context.getSystemService(NotificationManager::class.java).cancel(ID)
            }
        }
    }
}

object Notifier {
    private fun openApp(context: Context, itemId: String? = null): PendingIntent {
        val i = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (itemId != null) i.putExtra(MainActivity.EXTRA_ITEM, itemId)
        return PendingIntent.getActivity(context, itemId?.hashCode() ?: 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun action(context: Context, action: String, id: String? = null): PendingIntent {
        val i = Intent(context, ActionReceiver::class.java).setAction(action)
        if (id != null) i.putExtra(ActionReceiver.EXTRA_ID, id)
        return PendingIntent.getBroadcast(context, (action + id).hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun progress(context: Context): Notification {
        val m = context.barq.manager
        val items = m.items.value
        val running = items.filter { it.status == Status.RUNNING || it.status == Status.PROCESSING }
        val queued = items.count { it.status == Status.QUEUED || it.status == Status.WAITING }
        val live = m.live.value
        val speed = running.sumOf { live[it.id]?.speed ?: 0.0 }
        val b = NotificationCompat.Builder(context, BarqApp.CH_PROGRESS)
            .setSmallIcon(R.drawable.ic_bolt)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openApp(context))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        val blocked = m.blocked.value
        if (running.isEmpty()) {
            b.setContentTitle(context.getString(R.string.app_name))
            b.setContentText(
                when (blocked) {
                    "wifi" -> context.getString(R.string.waiting_wifi)
                    "charging" -> context.getString(R.string.waiting_charging)
                    "offline" -> context.getString(R.string.waiting_offline)
                    else -> context.resources.getQuantityString(R.plurals.n_queued, queued, queued)
                }
            )
        } else if (running.size == 1) {
            val it = running[0]
            b.setContentTitle(it.name)
            val l = live[it.id]
            b.setContentText(
                if (it.status == Status.PROCESSING) context.getString(R.string.fixing_video)
                else listOfNotNull(
                    Fmt.progress(it.done, it.total),
                    Fmt.speed(l?.speed ?: 0.0),
                    l?.eta?.let { e -> context.getString(R.string.left, Fmt.duration(e)) },
                ).joinToString(" · ")
            )
            if (it.total > 0) b.setProgress(1000, (it.percent * 1000).toInt(), false) else b.setProgress(0, 0, true)
            b.addAction(0, context.getString(R.string.pause), action(context, ActionReceiver.PAUSE, it.id))
            b.addAction(0, context.getString(R.string.cancel), action(context, ActionReceiver.CANCEL, it.id))
        } else {
            b.setContentTitle(context.resources.getQuantityString(R.plurals.n_downloading, running.size, running.size) + " · " + Fmt.speed(speed))
            val done = running.sumOf { it.done }
            val total = running.sumOf { if (it.total > 0) it.total else 0 }
            if (total > 0) b.setProgress(1000, (done * 1000 / total).toInt(), false)
            val style = NotificationCompat.InboxStyle()
            running.take(6).forEach { style.addLine("${(it.percent * 100).toInt()}%  ${it.name}") }
            if (queued > 0) style.setSummaryText(context.resources.getQuantityString(R.plurals.n_queued, queued, queued))
            b.setStyle(style)
            b.setContentText(running.joinToString(", ") { it.name })
            b.addAction(0, context.getString(R.string.pause_all), action(context, ActionReceiver.PAUSE_ALL))
        }
        return b.build()
    }

    fun done(context: Context, item: Item) {
        if (!canNotify(context)) return
        val f = File(item.path)
        val open = openFileIntent(context, f)?.let {
            PendingIntent.getActivity(context, item.id.hashCode(), it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        } ?: openApp(context, item.id)
        val n = NotificationCompat.Builder(context, BarqApp.CH_DONE)
            .setSmallIcon(R.drawable.ic_bolt)
            .setContentTitle(context.getString(R.string.download_done))
            .setContentText(item.name)
            .setSubText(Fmt.size(item.total))
            .setAutoCancel(true)
            .setContentIntent(open)
            .addAction(0, context.getString(R.string.share), shareIntent(context, f)?.let {
                PendingIntent.getActivity(context, item.id.hashCode() + 1, Intent.createChooser(it, null), PendingIntent.FLAG_IMMUTABLE)
            })
            .build()
        context.getSystemService(NotificationManager::class.java).notify(item.id.hashCode(), n)
    }

    fun failed(context: Context, item: Item) {
        if (!canNotify(context)) return
        val n = NotificationCompat.Builder(context, BarqApp.CH_DONE)
            .setSmallIcon(R.drawable.ic_bolt)
            .setContentTitle(context.getString(R.string.download_failed))
            .setContentText(item.name)
            .setStyle(NotificationCompat.BigTextStyle().bigText("${item.name}\n${item.error ?: ""}"))
            .setAutoCancel(true)
            .setContentIntent(openApp(context, item.id))
            .addAction(0, context.getString(R.string.retry), action(context, ActionReceiver.RETRY, item.id))
            .build()
        context.getSystemService(NotificationManager::class.java).notify(item.id.hashCode(), n)
    }

    /** Barq was in the background and Android didn't allow it to start: tap to continue. */
    fun waiting(context: Context) {
        if (!canNotify(context)) return
        val n = NotificationCompat.Builder(context, BarqApp.CH_FOLLOW)
            .setSmallIcon(R.drawable.ic_bolt)
            .setContentTitle(context.getString(R.string.tap_to_start_title))
            .setContentText(context.getString(R.string.tap_to_start))
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .build()
        context.getSystemService(NotificationManager::class.java).notify(2, n)
    }

    fun followFound(context: Context, name: String, count: Int) {
        if (!canNotify(context)) return
        val n = NotificationCompat.Builder(context, BarqApp.CH_FOLLOW)
            .setSmallIcon(R.drawable.ic_bolt)
            .setContentTitle(context.resources.getQuantityString(R.plurals.n_new_found, count, count))
            .setContentText(name)
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .build()
        context.getSystemService(NotificationManager::class.java).notify(name.hashCode(), n)
    }

    private fun canNotify(context: Context) = context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    fun uriFor(context: Context, f: File) = FileProvider.getUriForFile(context, context.packageName + ".files", f)

    fun mimeOf(f: File): String {
        val ext = f.extension.lowercase()
        return android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: if (ext == "apk") "application/vnd.android.package-archive" else "*/*"
    }

    fun openFileIntent(context: Context, f: File): Intent? {
        if (!f.exists()) return null
        return try {
            Intent(Intent.ACTION_VIEW).setDataAndType(uriFor(context, f), mimeOf(f))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        } catch (e: Exception) {
            null
        }
    }

    fun shareIntent(context: Context, f: File): Intent? {
        if (!f.exists()) return null
        return try {
            Intent(Intent.ACTION_SEND).setType(mimeOf(f)).putExtra(Intent.EXTRA_STREAM, uriFor(context, f))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: Exception) {
            null
        }
    }
}

/** Buttons in notifications. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val m = context.barq.manager
        val id = intent.getStringExtra(EXTRA_ID)
        when (intent.action) {
            PAUSE -> id?.let { m.pause(it) }
            CANCEL -> id?.let { m.remove(listOf(it), deleteFile = true) }
            RETRY -> id?.let {
                context.getSystemService(NotificationManager::class.java).cancel(it.hashCode())
                m.retry(it)
            }
            PAUSE_ALL -> m.pauseAll()
        }
    }

    companion object {
        const val EXTRA_ID = "id"
        const val PAUSE = "com.ahmedalp.barq.PAUSE"
        const val CANCEL = "com.ahmedalp.barq.CANCEL"
        const val RETRY = "com.ahmedalp.barq.RETRY"
        const val PAUSE_ALL = "com.ahmedalp.barq.PAUSE_ALL"
    }
}

/** After a reboot or an update, unfinished downloads continue. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        context.barq.manager.schedule()
    }
}
