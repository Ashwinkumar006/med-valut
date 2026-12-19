package com.example.data.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.R
import com.example.data.preferences.VaultPreferences
import com.example.domain.model.MedicationItem
import com.example.domain.model.MedicationStatus
import java.util.concurrent.TimeUnit

object ExpirationAlertManager {

    const val CHANNEL_ID = "medvault_expiry_alerts"
    private const val PERIODIC_WORK_NAME = "medvault_periodic_expiry_scan"

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.notification_channel_name),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = context.getString(R.string.notification_channel_desc)
                    enableVibration(true)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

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

    fun schedulePeriodicChecks(context: Context) {
        val request = PeriodicWorkRequestBuilder<ExpirationCheckWorker>(12, TimeUnit.HOURS).build()
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun triggerImmediateCheck(context: Context) {
        val request = OneTimeWorkRequestBuilder<ExpirationCheckWorker>().build()
        WorkManager.getInstance(context.applicationContext).enqueue(request)
    }

    fun notifyMedicationsIfNeeded(context: Context, items: List<MedicationItem>): Int {
        ensureNotificationChannel(context)
        if (!hasNotificationPermission(context)) return 0

        val now = System.currentTimeMillis()
        val urgent = items.filter {
            val effective = it.effectiveStatus(now)
            effective == MedicationStatus.EXPIRED || effective == MedicationStatus.EXPIRING_SOON
        }
        if (urgent.isEmpty()) return 0

        val expiredCount = urgent.count { it.effectiveStatus(now) == MedicationStatus.EXPIRED }
        val soonCount = urgent.size - expiredCount
        val title = when {
            expiredCount > 0 && soonCount > 0 ->
                "MedVault Alert: $expiredCount expired, $soonCount expiring soon"
            expiredCount > 0 ->
                "MedVault Critical: $expiredCount medication(s) expired"
            else ->
                "MedVault Pre-Expiry Warning: $soonCount item(s) within threshold"
        }
        val previewNames = urgent.take(3).joinToString(", ") { "${it.name} (${it.expirationText})" }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title)
            .setContentText(previewNames)
            .setStyle(NotificationCompat.BigTextStyle().bigText(previewNames))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(4102, notification)
        }
        return urgent.size
    }

    fun notifyExcursion(context: Context, sectorName: String, reason: String) {
        ensureNotificationChannel(context)
        if (!hasNotificationPermission(context)) return
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("Sensor Excursion // $sectorName")
            .setContentText(reason)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(4103, notification)
        }
    }
}

class ExpirationCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = VaultPreferences(applicationContext)
        val cached = prefs.readCachedMedicationsForWorker()
        if (cached.isEmpty()) return Result.success()

        val now = System.currentTimeMillis()
        val urgentItems = cached.mapNotNull { med ->
            val daysLeft = (med.expiryEpochMs - now) / 86_400_000L
            if (med.expiryEpochMs < now || daysLeft <= med.alertLeadDays) {
                MedicationItem(
                    id = med.id,
                    name = med.name,
                    sector = med.sector,
                    expirationText = med.expirationText,
                    expiryEpochMs = med.expiryEpochMs,
                    alertLeadDays = med.alertLeadDays
                )
            } else {
                null
            }
        }
        if (urgentItems.isNotEmpty()) {
            ExpirationAlertManager.notifyMedicationsIfNeeded(applicationContext, urgentItems)
        }
        return Result.success()
    }
}
