package com.example.folio.presentation.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.await
import androidx.work.workDataOf
import com.example.folio.FolioApplication
import com.example.folio.data.network.WidgetPeriodicRefreshWorker
import com.example.folio.data.network.shouldSchedulePeriodicRefresh
import com.example.folio.data.widget.DEFAULT_WIDGET_REFRESH_INTERVAL_MINUTES
import com.example.folio.data.widget.WidgetKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

object WidgetRefreshScheduler {
    const val PERIODIC_WORK_NAME = "folio-widget-periodic-refresh"
    private const val FAST_REFRESH_WORK_NAME = "folio-widget-fast-refresh"

    /**
     * Full reconciliation is reserved for startup/recovery after queued receiver callbacks. Restore
     * callbacks only remap their own IDs and schedule work, so one widget kind cannot prune another
     * kind's not-yet-remapped backup rows.
     */
    suspend fun reconcile(context: Context) {
        val appContext = context.applicationContext
        val app = appContext as? FolioApplication ?: return
        val installedKinds = installedWidgetKinds(appContext)
        reconcileConfigurations(app, installedKinds)

        updatePeriodicSchedule(appContext, installedKinds)
        WidgetUpdateCoordinator.invalidateAll(appContext)
    }

    /** Resolve pending removals and reused IDs before loading a widget's configuration draft. */
    suspend fun reconcileBeforeConfiguration(context: Context) {
        val appContext = context.applicationContext
        val app = appContext as? FolioApplication ?: return
        reconcileConfigurations(app, installedWidgetKinds(appContext))
    }

    private suspend fun reconcileConfigurations(
        app: FolioApplication,
        installedKinds: Map<Int, WidgetKind>,
    ) {
        val savedConfigurations = app.widgetRepository.configurations()
        val staleConfigurations = savedConfigurations.filter { configuration ->
            installedKinds[configuration.appWidgetId] != configuration.kind
        }
        val noLongerInstalledIds = staleConfigurations
            .filter { installedKinds[it.appWidgetId] == null }
            .mapTo(mutableSetOf()) { it.appWidgetId }
        if (noLongerInstalledIds.isNotEmpty()) {
            app.widgetRepository.retainDeletedWidgets(noLongerInstalledIds)
        }

        val mismatchedIds = staleConfigurations
            .filter { installedKinds[it.appWidgetId] != null }
            .mapTo(mutableSetOf()) { it.appWidgetId }
        if (mismatchedIds.isNotEmpty()) {
            app.widgetRepository.remove(mismatchedIds)
        }

        val retainedConfigurations = app.widgetRepository.retainedConfigurations()
        val restoredIds = retainedConfigurations
            .filter { installedKinds[it.appWidgetId] == it.kind }
            .mapTo(mutableSetOf()) { it.appWidgetId }
        if (restoredIds.isNotEmpty()) {
            app.widgetRepository.restoreRetainedWidgets(restoredIds)
        }

        val retainedMismatches = retainedConfigurations
            .filter { installedKinds[it.appWidgetId] != null && installedKinds[it.appWidgetId] != it.kind }
            .mapTo(mutableSetOf()) { it.appWidgetId }
        if (retainedMismatches.isNotEmpty()) {
            app.widgetRepository.remove(retainedMismatches)
        }
    }

    /** Schedule/cancel periodic work and refresh UI without pruning saved configuration rows. */
    suspend fun scheduleAndInvalidate(context: Context) {
        val appContext = context.applicationContext
        updatePeriodicSchedule(appContext, installedWidgetKinds(appContext))
        WidgetUpdateCoordinator.invalidateAll(appContext)
    }

    /** Lightweight callback hook; onUpdate should not block on configuration or WorkManager I/O. */
    fun ensurePeriodicWork(context: Context) {
        val appContext = context.applicationContext
        val app = appContext as? FolioApplication ?: return
        app.applicationScope.launch {
            try {
                updatePeriodicSchedule(appContext, installedWidgetKinds(appContext))
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // The next app or receiver reconciliation will retry scheduling.
            }
        }
    }

    private suspend fun updatePeriodicSchedule(
        context: Context,
        installedKinds: Map<Int, WidgetKind>,
    ) {
        val workManager = WorkManager.getInstance(context)
        if (!shouldSchedulePeriodicRefresh(installedKinds.keys)) {
            workManager.cancelUniqueWork(PERIODIC_WORK_NAME).await()
            workManager.cancelUniqueWork(FAST_REFRESH_WORK_NAME).await()
            return
        }

        val app = context.applicationContext as? FolioApplication ?: return
        val refreshIntervalMinutes = effectiveRefreshIntervalMinutes(app, installedKinds)

        if (refreshIntervalMinutes < MIN_PERIODIC_INTERVAL_MINUTES) {
            workManager.cancelUniqueWork(PERIODIC_WORK_NAME).await()
            workManager.enqueueUniqueWork(
                FAST_REFRESH_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                fastRefreshRequest(refreshIntervalMinutes),
            ).await()
        } else {
            workManager.cancelUniqueWork(FAST_REFRESH_WORK_NAME).await()
            workManager.enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                periodicRequest(refreshIntervalMinutes),
            ).await()
        }
    }

    internal suspend fun enqueueNextFastRefresh(context: Context, expectedIntervalMinutes: Int) {
        val appContext = context.applicationContext
        val installedKinds = installedWidgetKinds(appContext)
        if (!shouldSchedulePeriodicRefresh(installedKinds.keys)) return

        val app = appContext as? FolioApplication ?: return
        val currentInterval = effectiveRefreshIntervalMinutes(app, installedKinds)
        if (currentInterval != expectedIntervalMinutes || currentInterval >= MIN_PERIODIC_INTERVAL_MINUTES) return

        WorkManager.getInstance(appContext).enqueueUniqueWork(
            FAST_REFRESH_WORK_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            fastRefreshRequest(currentInterval),
        ).await()
    }

    private suspend fun effectiveRefreshIntervalMinutes(
        app: FolioApplication,
        installedKinds: Map<Int, WidgetKind>,
    ): Int {
        val configurations = app.widgetRepository.configurations().associateBy { it.appWidgetId }
        return installedKinds.minOfOrNull { (appWidgetId, kind) ->
            configurations[appWidgetId]
                ?.takeIf { it.kind == kind }
                ?.refreshIntervalMinutes
                ?: DEFAULT_WIDGET_REFRESH_INTERVAL_MINUTES
        } ?: DEFAULT_WIDGET_REFRESH_INTERVAL_MINUTES
    }

    private fun fastRefreshRequest(intervalMinutes: Int) =
        OneTimeWorkRequestBuilder<WidgetPeriodicRefreshWorker>()
            .setInitialDelay(intervalMinutes.toLong(), TimeUnit.MINUTES)
            .setConstraints(connectedNetworkConstraints())
            .setInputData(
                workDataOf(WidgetPeriodicRefreshWorker.FAST_REFRESH_INTERVAL_MINUTES_KEY to intervalMinutes),
            )
            .build()

    private fun installedWidgetKinds(context: Context): Map<Int, WidgetKind> {
        val manager = AppWidgetManager.getInstance(context)
        val portfolioIds = manager.getAppWidgetIds(
            ComponentName(context, PortfolioWidgetReceiver::class.java),
        )
        val priceIds = manager.getAppWidgetIds(
            ComponentName(context, AssetPriceWidgetReceiver::class.java),
        )
        return buildMap {
            portfolioIds.forEach { put(it, WidgetKind.PORTFOLIO) }
            priceIds.forEach { put(it, WidgetKind.ASSET_PRICE) }
        }
    }

    private fun periodicRequest(intervalMinutes: Int) =
        PeriodicWorkRequestBuilder<WidgetPeriodicRefreshWorker>(intervalMinutes.toLong(), TimeUnit.MINUTES)
            .setConstraints(connectedNetworkConstraints())
            .build()

    private fun connectedNetworkConstraints() = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    private const val MIN_PERIODIC_INTERVAL_MINUTES = 15
}

internal enum class WidgetLifecycleAction {
    SYNC,
    DELETE,
    RESTORE,
    RECONCILE,
}

internal fun requiresGlobalWidgetReconciliation(action: WidgetLifecycleAction): Boolean =
    action == WidgetLifecycleAction.RECONCILE

class WidgetLifecycleWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? FolioApplication ?: return Result.failure()
        val action = lifecycleAction(inputData.getString(KEY_ACTION)) ?: return Result.failure()
        return try {
            when (action) {
                WidgetLifecycleAction.DELETE -> {
                    val ids = inputData.getIntArray(KEY_WIDGET_IDS)?.toSet() ?: emptySet()
                    app.widgetRepository.retainDeletedWidgets(ids)
                }
                WidgetLifecycleAction.RESTORE -> {
                    val oldIds = inputData.getIntArray(KEY_OLD_WIDGET_IDS) ?: intArrayOf()
                    val newIds = inputData.getIntArray(KEY_NEW_WIDGET_IDS) ?: intArrayOf()
                    app.widgetRepository.remapIds(oldIds.zip(newIds).toMap())
                }
                WidgetLifecycleAction.SYNC,
                WidgetLifecycleAction.RECONCILE -> Unit
            }

            if (requiresGlobalWidgetReconciliation(action)) {
                WidgetRefreshScheduler.reconcile(applicationContext)
            } else {
                WidgetRefreshScheduler.scheduleAndInvalidate(applicationContext)
            }
            Result.success()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val LIFECYCLE_WORK_NAME = "folio-widget-lifecycle"
        private const val KEY_ACTION = "action"
        private const val KEY_WIDGET_IDS = "widget_ids"
        private const val KEY_OLD_WIDGET_IDS = "old_widget_ids"
        private const val KEY_NEW_WIDGET_IDS = "new_widget_ids"
        private const val ACTION_SYNC = "sync"
        private const val ACTION_DELETE = "delete"
        private const val ACTION_RESTORE = "restore"
        private const val ACTION_RECONCILE = "reconcile"

        fun enqueueSync(context: Context) {
            enqueue(context, workDataOf(KEY_ACTION to ACTION_SYNC))
        }

        fun enqueueReconcile(context: Context) {
            enqueue(context, workDataOf(KEY_ACTION to ACTION_RECONCILE))
        }

        fun enqueueDeleted(context: Context, widgetIds: IntArray) {
            enqueue(context, workDataOf(KEY_ACTION to ACTION_DELETE, KEY_WIDGET_IDS to widgetIds))
        }

        fun enqueueRestored(context: Context, oldWidgetIds: IntArray, newWidgetIds: IntArray) {
            enqueue(
                context,
                workDataOf(
                    KEY_ACTION to ACTION_RESTORE,
                    KEY_OLD_WIDGET_IDS to oldWidgetIds,
                    KEY_NEW_WIDGET_IDS to newWidgetIds,
                ),
            )
        }

        private fun enqueue(context: Context, input: Data) {
            val request = OneTimeWorkRequestBuilder<WidgetLifecycleWorker>()
                .setInputData(input)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .beginUniqueWork(
                    LIFECYCLE_WORK_NAME,
                    ExistingWorkPolicy.APPEND_OR_REPLACE,
                    request,
                )
                .enqueue()
        }

        private fun lifecycleAction(value: String?): WidgetLifecycleAction? = when (value) {
            ACTION_SYNC -> WidgetLifecycleAction.SYNC
            ACTION_DELETE -> WidgetLifecycleAction.DELETE
            ACTION_RESTORE -> WidgetLifecycleAction.RESTORE
            ACTION_RECONCILE -> WidgetLifecycleAction.RECONCILE
            else -> null
        }
    }
}
