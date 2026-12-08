package com.example.folio

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.folio.data.alert.PriceAlertNotifications
import com.example.folio.data.network.PriceRefreshWorker
import com.example.folio.presentation.LanguagePreferences
import com.example.folio.presentation.ThemePreferences
import com.example.folio.presentation.MainViewModel
import com.example.folio.presentation.PortfolioApp
import com.example.folio.presentation.widget.MarketWatchAlertRequest
import com.example.folio.presentation.widget.WidgetLifecycleWorker
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : AppCompatActivity() {
    private val pendingPriceAlertId = MutableStateFlow<Long?>(null)
    private val pendingMarketWatchAlertRequest = MutableStateFlow<MarketWatchAlertRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        receivePriceAlertIntent(intent)
        receiveMarketWatchAlertIntent(intent)
        val languagePreferences = LanguagePreferences(applicationContext)
        val themePreferences = ThemePreferences(applicationContext)
        // Apply the saved locale before Compose reads any string resources.
        languagePreferences.set(languagePreferences.current())
        PriceRefreshWorker.refreshOnAppOpen(applicationContext)

        val app = application as FolioApplication
        WidgetLifecycleWorker.enqueueReconcile(applicationContext)
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>) =
                MainViewModel(applicationContext, app.repository) as T
        }
        ViewModelProvider(this, factory)[MainViewModel::class.java].seedDefaultLocations(
            resources.getStringArray(R.array.default_location_names).toList(),
        )
        setContent {
            PortfolioApp(
                factory = factory,
                languagePreferences = languagePreferences,
                themePreferences = themePreferences,
                notificationAlertId = pendingPriceAlertId,
                onNotificationAlertHandled = { handledId ->
                    if (pendingPriceAlertId.value == handledId) pendingPriceAlertId.value = null
                    if (intent.getLongExtra(PriceAlertNotifications.EXTRA_ALERT_ID, 0L) == handledId) {
                        intent.removeExtra(PriceAlertNotifications.EXTRA_ALERT_ID)
                    }
                },
                marketWatchAlertRequest = pendingMarketWatchAlertRequest,
                onMarketWatchAlertHandled = { request ->
                    if (pendingMarketWatchAlertRequest.value == request) {
                        pendingMarketWatchAlertRequest.value = null
                    }
                    if (MarketWatchAlertRequest.fromIntent(intent) == request) {
                        intent.action = null
                        intent.data = null
                        intent.replaceExtras(null)
                    }
                },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receivePriceAlertIntent(intent)
        receiveMarketWatchAlertIntent(intent)
    }

    private fun receivePriceAlertIntent(intent: Intent?) {
        if (intent?.action != PriceAlertNotifications.ACTION_OPEN_PRICE_ALERT) return
        val alertId = intent.getLongExtra(PriceAlertNotifications.EXTRA_ALERT_ID, 0L)
        if (alertId > 0L) pendingPriceAlertId.value = alertId
    }

    private fun receiveMarketWatchAlertIntent(intent: Intent?) {
        MarketWatchAlertRequest.fromIntent(intent)?.let { pendingMarketWatchAlertRequest.value = it }
    }
}
