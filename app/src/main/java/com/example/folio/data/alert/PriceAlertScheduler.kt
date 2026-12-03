package com.example.folio.data.alert

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.await
import com.example.folio.FolioApplication
import com.example.folio.data.network.PriceRefreshWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.concurrent.TimeUnit

internal fun shouldSchedulePriceAlertRefresh(alerts: List<PriceAlert>): Boolean =
    alerts.any { it.status == PriceAlertStatus.ENABLED }

internal fun shouldSkipAlertPeriodicRefresh(
    enabledAlerts: List<PriceAlert>,
    now: Instant,
): Boolean {
    if (enabledAlerts.isEmpty()) return false
    val cutoff = now.minusSeconds(PERIOD_MINUTES * 60L)
    return enabledAlerts.all { alert ->
        val check = alert.lastCheck
        alert.status == PriceAlertStatus.ENABLED &&
            check != null &&
            check.revision == alert.revision &&
            check.succeeded &&
            check.checkedAt.isAfter(cutoff) &&
            !check.checkedAt.isAfter(now)
    }
}

object PriceAlertScheduler {
    const val PERIODIC_WORK_NAME = "folio-price-alert-periodic"
    const val PERIOD_MINUTES = 15L

    suspend fun reconcile(context: Context) {
        val appContext = context.applicationContext
        val app = appContext as? FolioApplication ?: return
        val workManager = WorkManager.getInstance(appContext)
        val enabledAlerts = app.priceAlertRepository.enabledAlerts()
        if (shouldSchedulePriceAlertRefresh(enabledAlerts)) {
            val request = PeriodicWorkRequestBuilder<PriceAlertRefreshWorker>(
                PERIOD_MINUTES,
                TimeUnit.MINUTES,
            )
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .build()
            workManager.enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            ).await()
        } else {
            workManager.cancelUniqueWork(PERIODIC_WORK_NAME).await()
        }

        PriceAlertNotifications.enqueuePendingDelivery(appContext)
    }

    /** Reconcile durable work and request a shared refresh after a rule mutation. */
    fun onRulesChanged(context: Context) {
        val appContext = context.applicationContext
        val app = appContext as? FolioApplication ?: return
        app.applicationScope.launch {
            try {
                reconcile(appContext)
                PriceRefreshWorker.refreshAfterAlertRulesChanged(appContext)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // App startup or the next rule mutation will retry reconciliation.
            }
        }
    }
}

private const val PERIOD_MINUTES = 15L
