package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.util.AppLocaleHelper
import java.util.Locale

/**
 * GPSログ記録中のみ起動し、Googleマップ等の他アプリを前面表示している間も
 * バックグラウンド測位・記録がAndroidの省電力制限で停止されないようにするForeground Service。
 */
class GpsRecordingService : Service() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocaleHelper.wrapContext(newBase))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_START, ACTION_UPDATE -> {
                val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
                val elapsedMs = intent.getLongExtra(EXTRA_ELAPSED_MS, 0L)
                val count = intent.getIntExtra(EXTRA_COUNT, 0)
                val anomalyCount = intent.getIntExtra(EXTRA_ANOMALY_COUNT, 0)
                val paused = intent.getBooleanExtra(EXTRA_PAUSED, false)

                val notification = buildNotification(
                    sessionTitle = title,
                    elapsedMs = elapsedMs,
                    sampleCount = count,
                    anomalyCount = anomalyCount,
                    paused = paused
                )

                if (intent.action == ACTION_START) {
                    val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                    } else {
                        0
                    }
                    runCatching {
                        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
                    }.onFailure {
                        // Missing foreground location permission on edge devices — avoid crashing
                        stopSelf()
                    }
                } else {
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    runCatching { nm?.notify(NOTIFICATION_ID, notification) }
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.fgs_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.fgs_channel_desc)
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(
        sessionTitle: String,
        elapsedMs: Long,
        sampleCount: Int,
        anomalyCount: Int,
        paused: Boolean
    ): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val contentPendingIntent = PendingIntent.getActivity(this, 0, openAppIntent, pendingFlags)

        val statusLabel = if (paused) {
            getString(R.string.status_paused)
        } else {
            getString(R.string.status_recording)
        }
        val headerTitle = if (sessionTitle.isNotBlank()) {
            "$statusLabel: $sessionTitle"
        } else {
            getString(R.string.fgs_notification_title)
        }
        val elapsedStr = formatElapsed(elapsedMs)
        val localizedContext = AppLocaleHelper.wrapContext(this)
        val contentText = if (anomalyCount > 0) {
            localizedContext.getString(R.string.fgs_notification_text_anomaly, elapsedStr, sampleCount, anomalyCount)
        } else {
            localizedContext.getString(R.string.fgs_notification_text, elapsedStr, sampleCount)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(headerTitle)
            .setContentText(contentText)
            .setContentIntent(contentPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun formatElapsed(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }

    companion object {
        private const val CHANNEL_ID = "gps_recording_channel"
        private const val NOTIFICATION_ID = 1051

        private const val ACTION_START = "com.example.service.action.START_RECORDING"
        private const val ACTION_UPDATE = "com.example.service.action.UPDATE_RECORDING"
        private const val ACTION_STOP = "com.example.service.action.STOP_RECORDING"

        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_ELAPSED_MS = "extra_elapsed_ms"
        private const val EXTRA_COUNT = "extra_count"
        private const val EXTRA_ANOMALY_COUNT = "extra_anomaly_count"
        private const val EXTRA_PAUSED = "extra_paused"

        fun start(context: Context, title: String) {
            val intent = Intent(context, GpsRecordingService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_ELAPSED_MS, 0L)
                putExtra(EXTRA_COUNT, 0)
                putExtra(EXTRA_ANOMALY_COUNT, 0)
                putExtra(EXTRA_PAUSED, false)
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun update(
            context: Context,
            title: String,
            elapsedMs: Long,
            sampleCount: Int,
            anomalyCount: Int,
            paused: Boolean
        ) {
            val intent = Intent(context, GpsRecordingService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_ELAPSED_MS, elapsedMs)
                putExtra(EXTRA_COUNT, sampleCount)
                putExtra(EXTRA_ANOMALY_COUNT, anomalyCount)
                putExtra(EXTRA_PAUSED, paused)
            }
            runCatching {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, GpsRecordingService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching {
                context.startService(intent)
            }
        }
    }
}
