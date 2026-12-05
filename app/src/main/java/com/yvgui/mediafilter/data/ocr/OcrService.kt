package com.yvgui.mediafilter.data.ocr

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.yvgui.mediafilter.MainActivity
import com.yvgui.mediafilter.MediaFilterApplication
import com.yvgui.mediafilter.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/**
 * Keeps the offline OCR run alive after the app leaves the foreground. Without a
 * foreground service the system (especially OriginOS) freezes the cached process as
 * soon as the user switches apps or turns the screen off, and recognition stalls.
 *
 * The service owns a partial wake lock for the duration of the run, mirrors progress
 * into an ongoing notification, and is stopped by [OcrManager] as soon as OCR ends.
 */
class OcrService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var notificationJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private val manager: OcrManager
        get() = (application as MediaFilterApplication).ocrManager

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startInForeground(manager.state.value)
        acquireWakeLock()
        notificationJob?.cancel()
        notificationJob = scope.launch {
            var lastUpdate = 0L
            manager.state.collect { state ->
                if (!state.running) return@collect
                val now = SystemClock.elapsedRealtime()
                // Recognition writes one row per image; throttle the shade to about once
                // a second instead of rebuilding the notification for every finished item.
                if (now - lastUpdate < UPDATE_INTERVAL_MS) return@collect
                lastUpdate = now
                updateNotification(state)
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        notificationJob?.cancel()
        scope.cancel()
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun startInForeground(state: OcrState) {
        val notification = buildNotification(state)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                // The specialUse type only exists on Android 14+; older releases reject
                // an unknown type bit passed to startForeground().
                startForeground(NOTIFICATION_ID, notification)
            }
        }.onFailure {
            Log.w(TAG, "Unable to enter foreground", it)
        }
    }

    private fun updateNotification(state: OcrState) {
        acquireWakeLockIfExpired()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            // The service still runs; only progress updates disappear without the permission.
            return
        }
        runCatching {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, buildNotification(state))
        }
    }

    private fun buildNotification(state: OcrState): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            REQUEST_OPEN,
            Intent(this, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_PAGE, 2)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val pauseIntent = PendingIntent.getBroadcast(
            this,
            REQUEST_PAUSE,
            Intent(this, OcrPauseReceiver::class.java).setAction(OcrPauseReceiver.ACTION_PAUSE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val detail = if (state.total > 0) {
            "已完成 ${state.done} / ${state.total} 项 · ${OcrManager.WORKERS} 路并行 · 后台继续"
        } else {
            "准备识别…"
        }
        val progress = (state.progress * PROGRESS_SCALE).toInt().coerceIn(0, PROGRESS_SCALE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_ocr_notification)
            .setContentTitle("正在识别图内文字")
            .setContentText(detail)
            .setProgress(PROGRESS_SCALE, progress, false)
            .setContentIntent(openIntent)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(R.drawable.ic_pause_notification, "暂停", pauseIntent)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "文字识别",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "后台识别图内文字时显示进度"
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val power = getSystemService(PowerManager::class.java) ?: return
        val lock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG).apply {
            setReferenceCounted(false)
        }
        runCatching { lock.acquire(WAKE_LOCK_TIMEOUT_MS) }
            .onSuccess { wakeLock = lock }
            .onFailure { Log.w(TAG, "Unable to acquire wake lock", it) }
    }

    /** Deep sleep after a long screen-off stretch can drop the lock; take it back. */
    private fun acquireWakeLockIfExpired() {
        if (wakeLock?.isHeld != true) acquireWakeLock()
    }

    private fun releaseWakeLock() {
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        wakeLock = null
    }

    companion object {
        private const val TAG = "OcrService"
        private const val CHANNEL_ID = "ocr_progress"
        private const val NOTIFICATION_ID = 4104
        private const val REQUEST_OPEN = 4105
        private const val REQUEST_PAUSE = 4106
        private const val UPDATE_INTERVAL_MS = 1_000L
        private const val PROGRESS_SCALE = 1_000
        private const val WAKE_LOCK_TAG = "MediaFilter:Ocr"
        private const val WAKE_LOCK_TIMEOUT_MS = 6 * 60 * 60 * 1_000L

        /** Starts (or reuses) the foreground service. Safe to call while already running. */
        fun start(context: Context) {
            val intent = Intent(context, OcrService::class.java)
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }.onFailure {
                Log.w(TAG, "Unable to start foreground service", it)
            }
        }

        /** Called by [OcrManager] when the run pauses, finishes or fails. */
        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, OcrService::class.java)) }
        }
    }
}

/** Notification "暂停" action. A broadcast avoids the background startService() limits. */
class OcrPauseReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_PAUSE) return
        (context.applicationContext as? MediaFilterApplication)?.ocrManager?.pause()
        context.stopService(Intent(context, OcrService::class.java))
    }

    companion object {
        const val ACTION_PAUSE = "com.yvgui.mediafilter.action.PAUSE_OCR"
    }
}
