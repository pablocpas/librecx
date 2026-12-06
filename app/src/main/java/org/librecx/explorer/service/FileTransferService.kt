package org.librecx.explorer.service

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
import androidx.core.content.ContextCompat
import org.librecx.explorer.MainActivity
import org.librecx.explorer.R
import org.librecx.explorer.data.model.FileOperationProgress
import org.librecx.explorer.data.repository.FileUtils
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Foreground service (`dataSync`) that keeps large local & remote file transfers
 * (copy, move, download, upload, compress, extract) alive in the background with
 * a live progress notification and Cancel action.
 */
class FileTransferService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                onCancelCallback.getAndSet(null)?.invoke()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                onCancelCallback.set(null)
                latestProgress.set(null)
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                createChannel()
                val prog = latestProgress.get()
                if (prog == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                val notification = buildNotification(this, prog)
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                    } else {
                        startForeground(NOTIFICATION_ID, notification)
                    }
                    isForegroundActive.set(true)
                } catch (_: Exception) {
                    isForegroundActive.set(false)
                    stopSelf()
                }
                return START_NOT_STICKY
            }
            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
    }

    /** Android 15+ (API 35+) `dataSync` foreground service timeout handler. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        onCancelCallback.getAndSet(null)?.invoke()
        stopForegroundCompat()
        stopSelf()
    }

    override fun onDestroy() {
        isForegroundActive.set(false)
        super.onDestroy()
    }

    private fun stopForegroundCompat() {
        isForegroundActive.set(false)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.transfer_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = getString(R.string.transfer_channel_desc)
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    companion object {
        const val CHANNEL_ID = "librecx_file_transfers"
        const val NOTIFICATION_ID = 4102
        const val ACTION_START = "org.librecx.explorer.action.TRANSFER_START"
        const val ACTION_STOP = "org.librecx.explorer.action.TRANSFER_STOP"
        const val ACTION_CANCEL = "org.librecx.explorer.action.TRANSFER_CANCEL"

        private val latestProgress = AtomicReference<FileOperationProgress?>(null)
        private val onCancelCallback = AtomicReference<(() -> Unit)?>(null)
        private val isForegroundActive = AtomicBoolean(false)
        private val lastNotifyMs = AtomicLong(0L)

        fun startOrUpdate(context: Context, progress: FileOperationProgress, onCancel: () -> Unit) {
            val prev = latestProgress.getAndSet(progress)
            onCancelCallback.set(onCancel)
            val appCtx = context.applicationContext

            if (prev == null || !isForegroundActive.get()) {
                lastNotifyMs.set(System.currentTimeMillis())
                runCatching {
                    val intent = Intent(appCtx, FileTransferService::class.java).apply {
                        action = ACTION_START
                    }
                    ContextCompat.startForegroundService(appCtx, intent)
                }
                return
            }

            // Throttle notification updates (~350ms) so Android never rate-limits progress notifications
            val now = System.currentTimeMillis()
            val prevMs = lastNotifyMs.get()
            if (now - prevMs >= 350L && lastNotifyMs.compareAndSet(prevMs, now)) {
                runCatching {
                    val nm = appCtx.getSystemService(NotificationManager::class.java)
                    nm?.notify(NOTIFICATION_ID, buildNotification(appCtx, progress))
                }
            }
        }

        fun stop(context: Context) {
            val hadActive = latestProgress.getAndSet(null) != null || isForegroundActive.get()
            onCancelCallback.set(null)
            if (!hadActive) return
            val appCtx = context.applicationContext
            isForegroundActive.set(false)
            runCatching {
                appCtx.stopService(Intent(appCtx, FileTransferService::class.java))
            }
            runCatching {
                appCtx.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
            }
        }

        internal fun computePercent(progress: FileOperationProgress): Int {
            return when {
                progress.totalBytes > 0L -> ((progress.bytesProcessed * 100L) / progress.totalBytes).toInt().coerceIn(0, 100)
                progress.totalCount > 0 -> ((progress.processedCount * 100) / progress.totalCount).coerceIn(0, 100)
                else -> 0
            }
        }

        private fun buildNotification(context: Context, progress: FileOperationProgress): Notification {
            val openIntent = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val cancelIntent = PendingIntent.getService(
                context,
                1,
                Intent(context, FileTransferService::class.java).apply {
                    action = ACTION_CANCEL
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val percent = computePercent(progress)
            val indeterminate = progress.totalBytes <= 0L && progress.totalCount <= 1 && progress.processedCount == 0
            val detail = buildString {
                if (progress.currentFileName.isNotBlank()) {
                    append(progress.currentFileName)
                }
                if (progress.totalCount > 1) {
                    if (isNotEmpty()) append(" · ")
                    append("${progress.processedCount}/${progress.totalCount}")
                }
                if (progress.totalBytes > 0L) {
                    if (isNotEmpty()) append(" · ")
                    append(FileUtils.formatSize(progress.bytesProcessed))
                    append(" / ")
                    append(FileUtils.formatSize(progress.totalBytes))
                }
            }

            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(progress.title)
                .setContentText(detail.ifBlank { progress.title })
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setProgress(100, percent, indeterminate)
                .setContentIntent(openIntent)
                .addAction(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    context.getString(R.string.action_cancel),
                    cancelIntent
                )
                .build()
        }
    }
}
