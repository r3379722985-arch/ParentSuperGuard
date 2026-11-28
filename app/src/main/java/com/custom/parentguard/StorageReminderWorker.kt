package com.custom.parentguard

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

object StorageReminderRules {
    const val LOW_FREE_RATIO_THRESHOLD = 0.15
    const val HIGH_CACHE_BYTES_THRESHOLD = 1073741824L // 1 GB

    fun shouldNotifyLowStorage(
        totalBytes: Long,
        availBytes: Long,
        cleanableBytes: Long
    ): Boolean {
        if (cleanableBytes >= HIGH_CACHE_BYTES_THRESHOLD) return true
        if (totalBytes > 0L) {
            val freeRatio = availBytes.toDouble() / totalBytes.toDouble()
            if (freeRatio < LOW_FREE_RATIO_THRESHOLD) return true
        }
        return false
    }
}

class StorageReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        private const val WORK_NAME = "psg_weekly_storage_reminder"
        private const val LEGACY_CHANNEL_ID = "psg_storage_reminder_ch"
        private const val CHANNEL_ID = "psg_storage_reminder_silent_ch"
        private const val NOTIF_ID = 7401

        fun hasNotificationPermission(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        }

        fun scheduleOrCancel(context: Context, enabled: Boolean) {
            try {
                val wm = WorkManager.getInstance(context)
                if (!enabled) {
                    wm.cancelUniqueWork(WORK_NAME)
                    return
                }
                val constraints = Constraints.Builder()
                    .setRequiresBatteryNotLow(true)
                    .build()
                val req = PeriodicWorkRequestBuilder<StorageReminderWorker>(7, TimeUnit.DAYS)
                    .setConstraints(constraints)
                    .setInitialDelay(2, TimeUnit.MINUTES)
                    .build()
                wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
            } catch (_: Exception) {
            }
        }

        fun postGentleReminderNotification(
            context: Context,
            availBytes: Long,
            cleanableBytes: Long,
            isTest: Boolean = false
        ): Boolean {
            if (!hasNotificationPermission(context)) return false
            return try {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    try { nm.deleteNotificationChannel(LEGACY_CHANNEL_ID) } catch (_: Exception) {}
                    val ch = NotificationChannel(
                        CHANNEL_ID,
                        "存储空间清理提醒",
                        NotificationManager.IMPORTANCE_DEFAULT
                    ).apply {
                        description = "仅在手机存储空间快满或缓存较多时静音温和提醒，绝不发广告"
                        enableVibration(false)
                        setSound(null, null)
                    }
                    nm.createNotificationChannel(ch)
                }

                val tapIntent = Intent(context, MainActivity::class.java).apply {
                    putExtra(CleanQuickWidgetProvider.EXTRA_TRIGGER_CLEAN, true)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                val pi = PendingIntent.getActivity(
                    context,
                    7402,
                    tapIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val title = if (isTest) "测试提醒：手机空间守护已开启（这条就是真实提醒的样子）" else "手机空间有点满了，可以清理啦"
                val body = if (cleanableBytes >= 5L * 1024L * 1024L) {
                    "当前剩余 ${SystemScanner.formatBytes(availBytes)}，可安全清理约 ${SystemScanner.formatBytes(cleanableBytes)}（绝不删照片和微信）。"
                } else {
                    "当前剩余空间 ${SystemScanner.formatBytes(availBytes)}，点这里打开安心超级卫士安全清理。"
                }

                val notif = NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_notif_shield)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                    .setAutoCancel(true)
                    .setContentIntent(pi)
                    .setSilent(true)
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .build()

                nm.notify(NOTIF_ID, notif)
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    override suspend fun doWork(): Result {
        return try {
            GuardStore.ensureLoaded(applicationContext)
            if (!GuardStore.config.value.weeklyStorageReminder) {
                return Result.success()
            }
            val snap = SystemScanner.scanSnapshot(applicationContext)
            if (StorageReminderRules.shouldNotifyLowStorage(
                    snap.totalStorageBytes,
                    snap.availStorageBytes,
                    snap.totalCleanableBytes
                )
            ) {
                postGentleReminderNotification(
                    context = applicationContext,
                    availBytes = snap.availStorageBytes,
                    cleanableBytes = snap.totalCleanableBytes,
                    isTest = false
                )
            }
            Result.success()
        } catch (_: Exception) {
            Result.success()
        }
    }
}
