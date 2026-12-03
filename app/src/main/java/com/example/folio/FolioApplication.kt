package com.example.folio

import android.app.Application
import androidx.room.Room
import com.example.folio.data.PortfolioRepository
import com.example.folio.data.alert.PriceAlertRepository
import com.example.folio.data.local.MIGRATION_3_4
import com.example.folio.data.local.MIGRATION_4_5
import com.example.folio.data.local.MIGRATION_5_6
import com.example.folio.data.local.MIGRATION_6_7
import com.example.folio.data.local.MIGRATION_7_8
import com.example.folio.data.local.MIGRATION_8_9
import com.example.folio.data.local.MIGRATION_9_10
import com.example.folio.data.local.MIGRATION_10_11
import com.example.folio.data.local.MIGRATION_11_12
import com.example.folio.data.local.MIGRATION_12_13
import com.example.folio.data.local.PortfolioDatabase
import com.example.folio.data.network.MarketRefreshOperation
import com.example.folio.data.alert.PriceAlertNotificationGatewayImpl
import com.example.folio.data.alert.PriceAlertNotifications
import com.example.folio.data.alert.PriceAlertScheduler
import com.example.folio.data.widget.WidgetRepository
import com.example.folio.data.widget.WidgetSnapshotRepository
import com.example.folio.presentation.widget.WidgetRefreshScheduler
import com.example.folio.presentation.widget.WidgetUpdateCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class FolioApplication : Application() {
    internal val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Both the UI and workers use this database for the lifetime of the process.
    val database: PortfolioDatabase by lazy {
        Room.databaseBuilder(this, PortfolioDatabase::class.java, "folio.db")
            .addMigrations(
                MIGRATION_3_4,
                MIGRATION_4_5,
                MIGRATION_5_6,
                MIGRATION_6_7,
                MIGRATION_7_8,
                MIGRATION_8_9,
                MIGRATION_9_10,
                MIGRATION_10_11,
                MIGRATION_11_12,
                MIGRATION_12_13,
            )
            .build()
    }

    val repository: PortfolioRepository by lazy {
        PortfolioRepository(
            database = database,
            onWidgetsInvalidated = { WidgetUpdateCoordinator.invalidateAll(this@FolioApplication) },
        )
    }
    val widgetRepository: WidgetRepository by lazy { WidgetRepository(database.widgetDao()) }
    val widgetSnapshotRepository: WidgetSnapshotRepository by lazy { WidgetSnapshotRepository(database) }
    val priceAlertRepository: PriceAlertRepository by lazy {
        PriceAlertRepository(
            dao = database.alertDao(),
            onRulesChanged = { PriceAlertScheduler.onRulesChanged(this@FolioApplication) },
        )
    }
    val priceAlertNotifications: PriceAlertNotifications by lazy {
        PriceAlertNotifications(
            store = priceAlertRepository,
            gateway = PriceAlertNotificationGatewayImpl(this),
        )
    }
    val marketRefreshOperation: MarketRefreshOperation by lazy {
        MarketRefreshOperation(
            database = database,
            widgetRepository = widgetRepository,
            invalidateWidgets = { WidgetUpdateCoordinator.invalidateAll(this@FolioApplication) },
            priceAlertRepository = priceAlertRepository,
            onAlertTriggered = { PriceAlertNotifications.enqueuePendingDelivery(this@FolioApplication) },
        )
    }

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch {
            PriceAlertScheduler.reconcile(this@FolioApplication)
        }
    }

    fun requestWidgetInvalidation() {
        applicationScope.launch {
            WidgetUpdateCoordinator.invalidateAll(this@FolioApplication)
        }
    }

    suspend fun enqueueNextFastWidgetRefresh(expectedIntervalMinutes: Int) {
        WidgetRefreshScheduler.enqueueNextFastRefresh(this, expectedIntervalMinutes)
    }
}
