package com.example.folio.data.alert

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.folio.FolioApplication
import com.example.folio.MainActivity
import com.example.folio.R
import com.example.folio.util.withEnglishDigits
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class PriceAlertNotificationBlock {
    POST_NOTIFICATIONS_PERMISSION,
    APP_NOTIFICATIONS_DISABLED,
    CHANNEL_DISABLED,
}

interface PriceAlertDeliveryStore {
    suspend fun pendingTriggerEvents(): List<PriceAlertTriggerEvent>
    suspend fun alert(alertId: Long): PriceAlert?
    suspend fun updateDeliveryStatus(
        alertId: Long,
        deliveryStatus: PriceAlertDeliveryStatus,
    ): Boolean
}

interface PriceAlertNotificationGateway {
    fun ensureChannel()
    fun blockedReason(): PriceAlertNotificationBlock?
    fun post(alert: PriceAlert, event: PriceAlertTriggerEvent)
}

/** Replays durable PENDING events and terminally records each posting outcome. */
class PriceAlertNotifications(
    private val store: PriceAlertDeliveryStore,
    private val gateway: PriceAlertNotificationGateway,
) {
    private val dispatchMutex = Mutex()

    suspend fun dispatchPending() = dispatchMutex.withLock {
        gateway.ensureChannel()
        for (event in store.pendingTriggerEvents()) {
            val alert = store.alert(event.alertId) ?: continue
            val persistedEvent = alert.triggerEvent
            if (
                alert.status != PriceAlertStatus.TRIGGERED ||
                persistedEvent != event ||
                persistedEvent.deliveryStatus != PriceAlertDeliveryStatus.PENDING
            ) {
                continue
            }

            if (gateway.blockedReason() != null) {
                store.updateDeliveryStatus(event.alertId, PriceAlertDeliveryStatus.BLOCKED)
                continue
            }

            try {
                gateway.post(alert, event)
            } catch (_: SecurityException) {
                store.updateDeliveryStatus(event.alertId, PriceAlertDeliveryStatus.BLOCKED)
                continue
            }

            val finalStatus = if (gateway.blockedReason() == null) {
                PriceAlertDeliveryStatus.DELIVERED
            } else {
                PriceAlertDeliveryStatus.BLOCKED
            }
            store.updateDeliveryStatus(event.alertId, finalStatus)
        }
    }

    companion object {
        const val CHANNEL_ID = "price_alerts"
        const val EXTRA_ALERT_ID = "com.example.folio.extra.PRICE_ALERT_ID"
        const val ACTION_OPEN_PRICE_ALERT = "com.example.folio.action.OPEN_PRICE_ALERT"
        internal const val DELIVERY_WORK_NAME = "folio-price-alert-delivery"
        private const val NOTIFICATION_TAG_PREFIX = "folio-price-alert-"

        fun enqueuePendingDelivery(context: Context) {
            val request = OneTimeWorkRequestBuilder<PriceAlertDeliveryWorker>()
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                DELIVERY_WORK_NAME,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                request,
            )
        }

        internal fun notificationTag(alertId: Long): String =
            "$NOTIFICATION_TAG_PREFIX$alertId"
    }
}

internal class PriceAlertNotificationGatewayImpl(
    private val context: Context,
) : PriceAlertNotificationGateway {
    private val notificationManager = NotificationManagerCompat.from(context)

    override fun ensureChannel() {
        val systemManager = context.getSystemService(NotificationManager::class.java) ?: return
        if (systemManager.getNotificationChannel(PriceAlertNotifications.CHANNEL_ID) != null) return
        systemManager.createNotificationChannel(
            NotificationChannel(
                PriceAlertNotifications.CHANNEL_ID,
                context.getString(R.string.price_alert_notification_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = context.getString(R.string.price_alert_notification_channel_description)
            },
        )
    }

    override fun blockedReason(): PriceAlertNotificationBlock? {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return PriceAlertNotificationBlock.POST_NOTIFICATIONS_PERMISSION
        }
        if (!notificationManager.areNotificationsEnabled()) {
            return PriceAlertNotificationBlock.APP_NOTIFICATIONS_DISABLED
        }
        val channel = context.getSystemService(NotificationManager::class.java)
            ?.getNotificationChannel(PriceAlertNotifications.CHANNEL_ID)
        if (channel?.importance == NotificationManager.IMPORTANCE_NONE) {
            return PriceAlertNotificationBlock.CHANNEL_DISABLED
        }
        return null
    }

    @SuppressLint("MissingPermission")
    override fun post(alert: PriceAlert, event: PriceAlertTriggerEvent) {
        val direction = when (alert.condition) {
            PriceAlertCondition.AT_OR_ABOVE ->
                context.getString(R.string.price_alert_notification_direction_above)
            PriceAlertCondition.AT_OR_BELOW ->
                context.getString(R.string.price_alert_notification_direction_below)
        }
        val formatter = NumberFormat.getNumberInstance(
            (context.resources.configuration.locales[0] ?: Locale.getDefault()).withEnglishDigits(),
        ).apply {
            isGroupingUsed = false
            maximumFractionDigits = 340
        }
        val observed = formatter.format(event.observedValue)
        val target = formatter.format(event.targetValue)
        val contentIntent = contentIntent(alert.id)
        val notification = NotificationCompat.Builder(context, PriceAlertNotifications.CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(context.getString(R.string.price_alert_notification_title, alert.target.displayName))
            .setContentText(
                context.getString(
                    R.string.price_alert_notification_body,
                    alert.target.displayName,
                    direction,
                    observed,
                    target,
                    event.unit,
                ),
            )
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPublicVersion(
                NotificationCompat.Builder(context, PriceAlertNotifications.CHANNEL_ID)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle(context.getString(R.string.price_alert_notification_public_title))
                    .setContentText(context.getString(R.string.price_alert_notification_public_body))
                    .build(),
            )
            .build()
        notificationManager.notify(PriceAlertNotifications.notificationTag(alert.id), 0, notification)
    }

    private fun contentIntent(alertId: Long): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = PriceAlertNotifications.ACTION_OPEN_PRICE_ALERT
            data = "folio://price-alert/$alertId".toUri()
            putExtra(PriceAlertNotifications.EXTRA_ALERT_ID, alertId)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

class PriceAlertDeliveryWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? FolioApplication ?: return Result.failure()
        return try {
            app.priceAlertNotifications.dispatchPending()
            Result.success()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
