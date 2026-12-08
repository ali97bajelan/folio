package com.example.folio.presentation.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.example.folio.FolioApplication
import com.example.folio.data.alert.PriceAlertStore
import com.example.folio.data.widget.WidgetKind
import com.example.folio.data.widget.WidgetRepository
import com.example.folio.data.network.PriceRefreshWorker
import com.example.folio.presentation.LanguagePreferences
import com.example.folio.presentation.ThemePreferences
import com.example.folio.presentation.design.FolioTheme
import kotlinx.coroutines.CancellationException
import com.example.folio.presentation.widget.WidgetUpdateCoordinator
import kotlinx.coroutines.launch

class WidgetConfigurationActivity : AppCompatActivity() {
    private lateinit var configurationViewModel: WidgetConfigurationViewModel
    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    private var widgetKind: WidgetKind? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setResult(Activity.RESULT_CANCELED)

        val languagePreferences = LanguagePreferences(applicationContext)
        languagePreferences.set(languagePreferences.current())
        val themePreferences = ThemePreferences(applicationContext)

        appWidgetId = intent?.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (appWidgetId <= 0) {
            finish()
            return
        }

        val provider = AppWidgetManager.getInstance(this).getAppWidgetInfo(appWidgetId)?.provider
        if (provider == null) {
            finish()
            return
        }
        widgetKind = resolveWidgetKind(packageName, provider.packageName, provider.className)
        val kind = widgetKind
        if (kind == null) {
            finish()
            return
        }

        val app = application as FolioApplication
        configurationViewModel = ViewModelProvider(
            this,
            WidgetConfigurationViewModelFactory(app.widgetRepository, app.priceAlertRepository),
        )[WidgetConfigurationViewModel::class.java]
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    val currentState = configurationViewModel.state.value
                    when {
                        currentState.formulaDraft != null -> configurationViewModel.cancelFormulaEdit()
                        currentState.assetEditorOpen -> configurationViewModel.cancelAssetEditor()
                        else -> cancelConfiguration()
                    }
                }
            },
        )

        setContent {
            FolioTheme(theme = themePreferences.current()) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    val state by configurationViewModel.state.collectAsStateWithLifecycle()
                    WidgetConfigurationScreen(
                        state = state,
                        onCurrencyChanged = configurationViewModel::updateCurrency,
                        onHideTotalChanged = configurationViewModel::updateHideTotal,
                        onRefreshIntervalSelectionChanged = configurationViewModel::updateRefreshIntervalSelection,
                        onCustomRefreshIntervalChanged = configurationViewModel::updateCustomRefreshInterval,
                        onAssetTypeChanged = configurationViewModel::updateAssetType,
                        onProviderChanged = configurationViewModel::updateProvider,
                        onQueryChanged = configurationViewModel::updateQuery,
                        onProviderSymbolChanged = configurationViewModel::updateProviderSymbol,
                        onMarketSelectionChanged = configurationViewModel::updateMarketSelection,
                        onAddMarket = configurationViewModel::addPendingMarket,
                        onOpenAssetEditor = configurationViewModel::openAssetEditor,
                        onCancelAssetEditor = configurationViewModel::cancelAssetEditor,
                        onMoveItem = configurationViewModel::moveItem,
                        onRemoveItem = configurationViewModel::removeItem,
                        onSetItemActive = configurationViewModel::setItemActive,
                        onOpenSavedItemAlerts = ::openSavedItemAlerts,
                        onOpenFormulaEditor = { index ->
                            configurationViewModel.openFormulaEditor(index)
                            lifecycleScope.launch {
                                configurationViewModel.refreshFormulaPreviewFromCache()
                            }
                        },
                        onFormulaNameChanged = configurationViewModel::updateFormulaName,
                        onFormulaAssetTypeChanged = configurationViewModel::updateFormulaAssetType,
                        onFormulaExpressionChanged = { expression, cursor ->
                            configurationViewModel.updateFormulaExpression(expression, cursor)
                            lifecycleScope.launch {
                                configurationViewModel.refreshFormulaPreviewFromCache()
                            }
                        },
                        onInsertFormulaText = configurationViewModel::insertFormulaText,
                        onInsertFormulaMarket = { selection ->
                            configurationViewModel.insertFormulaMarket(selection)
                            lifecycleScope.launch {
                                configurationViewModel.refreshFormulaPreviewFromCache()
                            }
                        },
                        onRemoveFormulaOperand = configurationViewModel::removeFormulaOperand,
                        onApplyFormulaDraft = configurationViewModel::applyFormulaDraft,
                        onCancelFormulaEdit = configurationViewModel::cancelFormulaEdit,
                        onRefreshFormulaPreview = {
                            lifecycleScope.launch { configurationViewModel.refreshFormulaPreview() }
                        },
                        onSave = ::saveConfiguration,
                        onCancel = ::cancelConfiguration,
                    )
                }
            }
        }

        lifecycleScope.launch {
            try {
                WidgetRefreshScheduler.reconcileBeforeConfiguration(applicationContext)
                val configured = app.widgetRepository.configuration(appWidgetId)
                if (configured != null && configured.kind != kind) {
                    finish()
                    return@launch
                }
                val existing = configured ?: if (kind == WidgetKind.ASSET_PRICE) {
                    app.widgetRepository.latestReusableAssetPriceConfiguration()
                } else {
                    null
                }
                configurationViewModel.initialize(appWidgetId, kind, existing)
                if (configurationViewModel.state.value.formulaDraft != null) {
                    configurationViewModel.refreshFormulaPreviewFromCache()
                }
            } catch (_: Exception) {
                configurationViewModel.markLoadFailed()
            }
        }
    }

    private fun openSavedItemAlerts(request: MarketWatchAlertRequest) {
        startActivity(request.toIntent(this))
        finish()
    }

    private fun saveConfiguration() {
        if (widgetKind == null) return
        lifecycleScope.launch {
            val saved = configurationViewModel.save() ?: return@launch
            try {
                WidgetRefreshScheduler.scheduleAndInvalidate(applicationContext)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                WidgetUpdateCoordinator.update(applicationContext, setOf(saved.appWidgetId))
            }
            try {
                // The queued follow-up captures the newly saved selections.
                PriceRefreshWorker.refreshAfterConfigurationSaved(applicationContext)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // Saved configuration remains valid when background scheduling is unavailable.
            }
            try {
                WidgetUpdateCoordinator.update(applicationContext, setOf(saved.appWidgetId))
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // The receiver and next reconciliation will retry rendering.
            }
            setResult(
                Activity.RESULT_OK,
                Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, saved.appWidgetId),
            )
            finish()
        }
    }

    private fun cancelConfiguration() {
        setResult(Activity.RESULT_CANCELED)
        finish()
    }
}

private class WidgetConfigurationViewModelFactory(
    private val repository: WidgetRepository,
    private val priceAlertStore: PriceAlertStore,
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        createViewModel(modelClass, SavedStateHandle())

    override fun <T : ViewModel> create(
        modelClass: Class<T>,
        extras: CreationExtras,
    ): T = createViewModel(modelClass, extras.createSavedStateHandle())

    private fun <T : ViewModel> createViewModel(
        modelClass: Class<T>,
        savedStateHandle: SavedStateHandle,
    ): T {
        require(modelClass.isAssignableFrom(WidgetConfigurationViewModel::class.java))
        @Suppress("UNCHECKED_CAST")
        return WidgetConfigurationViewModel(repository, savedStateHandle, priceAlertStore = priceAlertStore) as T
    }
}
