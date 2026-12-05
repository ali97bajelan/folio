package com.example.folio.presentation.alert

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.folio.PortfolioCodes
import com.example.folio.data.PortfolioRepository
import com.example.folio.data.alert.AlertObservationResult
import com.example.folio.data.alert.AlertObservationWaitReason
import com.example.folio.data.alert.PriceAlert
import com.example.folio.data.alert.PriceAlertCondition
import com.example.folio.data.alert.PriceAlertDraft
import com.example.folio.data.alert.PriceAlertEvaluator
import com.example.folio.data.alert.PriceAlertOperand
import com.example.folio.data.alert.PriceAlertStatus
import com.example.folio.data.alert.PriceAlertStore
import com.example.folio.data.alert.PriceAlertTarget
import com.example.folio.data.alert.PriceAlertTriggerEvent
import com.example.folio.data.alert.SaveAlertResult
import com.example.folio.data.alert.canonicalAlertMarketKey
import com.example.folio.data.alert.canonicalTargetIdentity
import com.example.folio.data.local.AssetPriceEntity
import com.example.folio.data.widget.MarketKey
import com.example.folio.data.widget.QuoteStatus
import com.example.folio.data.widget.WatchItem
import com.example.folio.data.widget.WidgetQuote
import com.example.folio.data.widget.WidgetRepository
import com.example.folio.data.widget.WidgetKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.Instant
import java.util.Locale

data class PriceAlertTargetOption(
    val identity: String,
    val displayName: String,
    val sourceDescription: String,
    val target: PriceAlertTarget?,
    val key: MarketKey? = null,
    val latestValue: BigDecimal? = null,
    val unit: String? = null,
    val quoteAt: Instant? = null,
    val waitReason: AlertObservationWaitReason? = null,
    val preview: AlertObservationResult? = null,
) {
    val canSave: Boolean get() = target != null
}

interface PriceAlertTargetCatalog {
    suspend fun load(): List<PriceAlertTargetOption>
}

class FixedPriceAlertTargetCatalog(
    private val options: List<PriceAlertTargetOption>,
) : PriceAlertTargetCatalog {
    override suspend fun load(): List<PriceAlertTargetOption> = options
}

class LocalPriceAlertTargetCatalog(
    private val portfolioRepository: PortfolioRepository,
    private val widgetRepository: WidgetRepository,
    private val clock: () -> Instant = { Instant.now() },
) : PriceAlertTargetCatalog {
    override suspend fun load(): List<PriceAlertTargetOption> {
        val options = linkedMapOf<String, PriceAlertTargetOption>()
        val assets = portfolioRepository.assets.first()
        for (asset in assets) {
            if (!asset.isActive || asset.pricingMode != PortfolioCodes.MARKET) continue
            val savedKey = MarketKey(
                provider = asset.priceProvider,
                providerSymbol = asset.providerSymbol.ifBlank { asset.symbol },
            )
            val key = runCatching { canonicalAlertMarketKey(savedKey) }.getOrNull() ?: continue
            val assetPrice = try {
                portfolioRepository.latestPrice(asset.id)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                null
            }
            val quote = chooseLatestQuote(
                widgetQuote = lookupAlertMarketQuote(savedKey, key) { lookupKey ->
                    widgetRepository.quote(lookupKey)
                },
                portfolioPrice = assetPrice,
                key = key,
            )
            val option = marketOption(
                key = key,
                displayName = asset.name,
                symbol = asset.symbol,
                assetType = asset.assetType,
                sourceDescription = "${key.provider} · ${key.providerSymbol}",
                quote = quote,
            )
            options.putIfAbsent(option.identity, option)
        }

        val configurations = buildList {
            addAll(loadCatalogData { widgetRepository.configurations() }.orEmpty())
            addAll(loadCatalogData { widgetRepository.retainedConfigurations() }.orEmpty())
        }.distinctBy { it.appWidgetId to it.revision }

        for (configuration in configurations) {
            if (configuration.kind != WidgetKind.ASSET_PRICE) continue
            for (item in configuration.items.filter(WatchItem::isActive)) {
                when (item) {
                    is WatchItem.Market -> {
                        val selection = item.selection
                        val savedKey = selection.key
                        val key = runCatching { canonicalAlertMarketKey(savedKey) }.getOrNull() ?: continue
                        val quote = lookupAlertMarketQuote(savedKey, key) { lookupKey ->
                            widgetRepository.quote(lookupKey)
                        }
                        val option = marketOption(
                            key = key,
                            displayName = selection.displayName,
                            symbol = selection.symbol,
                            assetType = selection.assetType,
                            sourceDescription = "${key.provider} · ${key.providerSymbol}",
                            quote = quote,
                        )
                        options.putIfAbsent(option.identity, option)
                    }

                    is WatchItem.Formula -> {
                        val target = buildAlertFormulaTarget(item) ?: continue
                        val quotes = item.operands.mapNotNull { selection ->
                            val canonicalKey = runCatching {
                                canonicalAlertMarketKey(selection.key)
                            }.getOrNull() ?: return@mapNotNull null
                            lookupAlertMarketQuote(selection.key, canonicalKey) { lookupKey ->
                                widgetRepository.quote(lookupKey)
                            }
                        }.associateBy(WidgetQuote::key)
                        val preview = PriceAlertEvaluator.observe(target, quotes, clock())
                        val ready = preview as? AlertObservationResult.Ready
                        val waiting = preview as? AlertObservationResult.Waiting
                        val option = PriceAlertTargetOption(
                            identity = canonicalTargetIdentity(target),
                            displayName = item.name,
                            sourceDescription = item.expression,
                            target = target,
                            latestValue = ready?.value,
                            unit = ready?.unit,
                            quoteAt = ready?.quoteAt,
                            waitReason = waiting?.reason,
                            preview = preview,
                        )
                        options.putIfAbsent(option.identity, option)
                    }
                }
            }
        }

        val resolvedKeys = options.values.mapNotNull { option ->
            (option.target as? PriceAlertTarget.Market)?.key
        }.toSet()
        return options.values
            .filterNot { it.target == null && it.key in resolvedKeys }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.displayName })
    }

    private fun marketOption(
        key: MarketKey,
        displayName: String,
        symbol: String,
        assetType: String,
        sourceDescription: String,
        quote: WidgetQuote?,
    ): PriceAlertTargetOption {
        val target = resolveAlertMarketCurrency(key, quote?.currency)
            ?.let { currency ->
                runCatching {
                    PriceAlertTarget.Market(
                        key = key,
                        expectedCurrency = currency.uppercase(Locale.ROOT),
                        displayName = displayName,
                        symbol = symbol,
                        assetType = assetType,
                    )
                }.getOrNull()
            }
        val preview = target?.let {
            PriceAlertEvaluator.observe(it, listOfNotNull(quote).associateBy(WidgetQuote::key), clock())
        }
        val ready = preview as? AlertObservationResult.Ready
        val waiting = preview as? AlertObservationResult.Waiting
        return PriceAlertTargetOption(
            identity = target?.let(::canonicalTargetIdentity) ?: marketCandidateIdentity(key),
            displayName = displayName,
            sourceDescription = sourceDescription,
            target = target,
            key = key,
            latestValue = ready?.value ?: quote?.price,
            unit = ready?.unit ?: quote?.currency,
            quoteAt = ready?.quoteAt ?: quote?.quoteAt ?: quote?.lastSuccessAt,
            waitReason = waiting?.reason ?: if (target == null) AlertObservationWaitReason.MISSING_SAMPLE else null,
            preview = preview,
        )
    }

    private fun chooseLatestQuote(
        widgetQuote: WidgetQuote?,
        portfolioPrice: AssetPriceEntity?,
        key: MarketKey,
    ): WidgetQuote? =
        listOfNotNull(
            widgetQuote,
            portfolioPrice?.takeIf { it.price.signum() > 0 }?.let { price ->
                WidgetQuote(
                    key = key,
                    price = price.price,
                    currency = price.currency,
                    quoteAt = price.capturedAt,
                    lastSuccessAt = price.capturedAt,
                    lastAttemptAt = price.capturedAt,
                    status = QuoteStatus.AVAILABLE,
                )
            },
        ).maxByOrNull { it.lastSuccessAt ?: Instant.MIN }
}

enum class PriceAlertNotificationAccess {
    UNKNOWN,
    ENABLED,
    PERMISSION_REQUIRED,
    PERMISSION_DENIED,
    BLOCKED,
}

enum class PriceAlertNotice {
    SAVED,
    EXISTING,
    CONFLICT,
    MISSING,
    SOURCE_CHANGED,
    DELETED,
    TRIGGERED_IMMEDIATELY,
}

data class PriceAlertEditorDraft(
    val targetOption: PriceAlertTargetOption?,
    val condition: PriceAlertCondition?,
    val thresholdText: String,
    val id: Long? = null,
    val expectedRevision: Long? = null,
    val sourceTriggerEvent: PriceAlertTriggerEvent? = null,
    val thresholdError: AlertThresholdError? = null,
    val conditionError: Boolean = false,
    val routeKey: String? = null,
)

data class PriceAlertsUiState(
    val alerts: List<PriceAlert> = emptyList(),
    val targetOptions: List<PriceAlertTargetOption> = emptyList(),
    val alertsLoading: Boolean = true,
    val targetsLoading: Boolean = true,
    val editor: PriceAlertEditorDraft? = null,
    val selectedAlert: PriceAlert? = null,
    val notice: PriceAlertNotice? = null,
    val notificationAccess: PriceAlertNotificationAccess = PriceAlertNotificationAccess.UNKNOWN,
    val requestNotificationPermission: Boolean = false,
)

class PriceAlertsViewModel(
    private val store: PriceAlertStore,
    private val targetCatalog: PriceAlertTargetCatalog,
    private val clock: () -> Instant = { Instant.now() },
    private val coroutineScope: CoroutineScope? = null,
) : ViewModel() {
    private val scope: CoroutineScope get() = coroutineScope ?: viewModelScope
    private val _state = MutableStateFlow(PriceAlertsUiState())
    val state: StateFlow<PriceAlertsUiState> = _state.asStateFlow()
    private var permissionWasPrompted = false

    private val initializedEditorRoutes = mutableSetOf<String>()

    init {
        scope.launch {
            store.observeAlerts().collect { alerts ->
                _state.update { current ->
                    val selectedId = current.selectedAlert?.id
                    current.copy(
                        alerts = alerts,
                        selectedAlert = selectedId?.let { id -> alerts.firstOrNull { it.id == id } },
                        alertsLoading = false,
                    )
                }
            }
        }
    }

    suspend fun refreshTargets() {
        try {
            val options = targetCatalog.load()
            _state.update { it.copy(targetOptions = options, targetsLoading = false) }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            _state.update { it.copy(targetOptions = emptyList(), targetsLoading = false) }
        }
    }

    suspend fun beginNew(
        targetIdentity: String? = null,
        routeKey: String = "new:${targetIdentity.orEmpty()}",
    ) {
        if (!initializedEditorRoutes.add(routeKey)) return
        try {
            _state.update { it.copy(editor = null, selectedAlert = null, notice = null, targetsLoading = true) }
            refreshTargets()
            val option = targetIdentity?.let { identity ->
                _state.value.targetOptions.firstOrNull { option ->
                    option.identity == identity ||
                        (option.key ?: (option.target as? PriceAlertTarget.Market)?.key)
                            ?.let { marketCandidateIdentity(it) == identity } == true
                }
            }
            _state.update {
                it.copy(
                    editor = PriceAlertEditorDraft(
                        targetOption = option,
                        condition = null,
                        thresholdText = "",
                        routeKey = routeKey,
                    ),
                    selectedAlert = null,
                    notice = if (targetIdentity != null && option == null) PriceAlertNotice.SOURCE_CHANGED else null,
                )
            }
        } catch (cancellation: CancellationException) {
            resetEditorInitialization(routeKey)
            throw cancellation
        }
    }

    suspend fun beginEdit(alertId: Long, routeKey: String = "edit:$alertId") {
        if (!initializedEditorRoutes.add(routeKey)) return
        try {
            _state.update { it.copy(editor = null, selectedAlert = null, notice = null, targetsLoading = true) }
            val alert = store.alert(alertId)
            if (alert == null) {
                _state.update { it.copy(notice = PriceAlertNotice.MISSING, targetsLoading = false) }
                return
            }
            if (alert.status == PriceAlertStatus.TRIGGERED) {
                _state.update {
                    it.copy(selectedAlert = alert, notice = PriceAlertNotice.TRIGGERED_IMMEDIATELY, targetsLoading = false)
                }
                return
            }
            refreshTargets()
            val latestAlert = store.alert(alertId)
            if (latestAlert == null) {
                _state.update { it.copy(notice = PriceAlertNotice.MISSING, targetsLoading = false) }
                return
            }
            if (latestAlert.status == PriceAlertStatus.TRIGGERED) {
                _state.update {
                    it.copy(
                        selectedAlert = latestAlert,
                        notice = PriceAlertNotice.TRIGGERED_IMMEDIATELY,
                        targetsLoading = false,
                    )
                }
                return
            }
            val option = _state.value.targetOptions.firstOrNull {
                it.identity == canonicalTargetIdentity(latestAlert.target)
            } ?: optionForSavedTarget(latestAlert.target)
            _state.update {
                it.copy(
                    editor = PriceAlertEditorDraft(
                        targetOption = option,
                        condition = latestAlert.condition,
                        thresholdText = latestAlert.threshold.toPlainString(),
                        id = latestAlert.id,
                        expectedRevision = latestAlert.revision,
                        routeKey = routeKey,
                    ),
                    selectedAlert = latestAlert,
                    notice = null,
                )
            }
        } catch (cancellation: CancellationException) {
            resetEditorInitialization(routeKey)
            throw cancellation
        }
    }

    suspend fun openAlert(alertId: Long): Boolean {
        val alert = store.alert(alertId)
        _state.update {
            if (alert == null) {
                it.copy(selectedAlert = null, notice = PriceAlertNotice.MISSING)
            } else {
                it.copy(selectedAlert = alert, notice = null)
            }
        }
        return alert != null
    }

    suspend fun setAgain(alertId: Long, routeKey: String = "again:$alertId"): Boolean {
        if (!initializedEditorRoutes.add(routeKey)) return _state.value.editor?.routeKey == routeKey
        try {
            _state.update { it.copy(editor = null, selectedAlert = null, notice = null, targetsLoading = true) }
            val alert = store.alert(alertId)
            if (alert == null) {
                _state.update {
                    it.copy(editor = null, selectedAlert = null, notice = PriceAlertNotice.MISSING, targetsLoading = false)
                }
                return false
            }
            if (alert.status != PriceAlertStatus.TRIGGERED || alert.triggerEvent == null) {
                _state.update { it.copy(notice = PriceAlertNotice.CONFLICT, targetsLoading = false) }
                return false
            }
            refreshTargets()
            val latestAlert = store.alert(alertId)
            if (latestAlert == null) {
                _state.update {
                    it.copy(editor = null, selectedAlert = null, notice = PriceAlertNotice.MISSING, targetsLoading = false)
                }
                return false
            }
            if (latestAlert.status != PriceAlertStatus.TRIGGERED || latestAlert.triggerEvent == null) {
                _state.update { it.copy(notice = PriceAlertNotice.CONFLICT, targetsLoading = false) }
                return false
            }
            val option = _state.value.targetOptions.firstOrNull {
                it.identity == canonicalTargetIdentity(latestAlert.target)
            } ?: optionForSavedTarget(latestAlert.target)
            _state.update {
                it.copy(
                    editor = PriceAlertEditorDraft(
                        targetOption = option,
                        condition = latestAlert.condition,
                        thresholdText = latestAlert.threshold.toPlainString(),
                        sourceTriggerEvent = latestAlert.triggerEvent,
                        routeKey = routeKey,
                    ),
                    selectedAlert = latestAlert,
                    notice = null,
                )
            }
            return true
        } catch (cancellation: CancellationException) {
            resetEditorInitialization(routeKey)
            throw cancellation
        }
    }

    private fun resetEditorInitialization(routeKey: String) {
        initializedEditorRoutes.remove(routeKey)
        _state.update { current ->
            if (current.editor == null || current.editor.routeKey == routeKey) {
                current.copy(editor = null, targetsLoading = false)
            } else {
                current
            }
        }
    }

    fun selectTarget(identity: String) {
        val option = _state.value.targetOptions.firstOrNull { it.identity == identity } ?: return
        _state.update { current ->
            current.copy(editor = current.editor?.copy(targetOption = option, thresholdError = null))
        }
    }

    fun updateThreshold(value: String) {
        _state.update { current ->
            current.copy(editor = current.editor?.copy(thresholdText = value, thresholdError = null))
        }
    }

    fun updateCondition(value: PriceAlertCondition) {
        _state.update { current ->
            current.copy(
                editor = current.editor?.copy(
                    condition = value,
                    conditionError = false,
                    thresholdError = null,
                ),
            )
        }
    }

    fun updateNotificationAccess(value: PriceAlertNotificationAccess) {
        _state.update { it.copy(notificationAccess = value) }
    }

    fun consumeNotificationPermissionRequest() {
        permissionWasPrompted = true
        _state.update { it.copy(requestNotificationPermission = false) }
    }

    fun clearNotice() {
        _state.update { it.copy(notice = null) }
    }

    fun cancelEditor() {
        _state.value.editor?.routeKey?.let(initializedEditorRoutes::remove)
        _state.update { it.copy(editor = null, notice = null) }
    }

    suspend fun save(locale: Locale) {
        val editor = _state.value.editor ?: return
        val condition = editor.condition
        if (condition == null) {
            _state.update { it.copy(editor = editor.copy(conditionError = true)) }
            return
        }
        val option = editor.targetOption
        val target = option?.target
        if (target == null) {
            _state.update {
                it.copy(
                    editor = editor.copy(
                        thresholdError = if (option?.key != null) {
                            AlertThresholdError.UNKNOWN_MARKET_CURRENCY
                        } else {
                            AlertThresholdError.REQUIRED
                        },
                    ),
                )
            }
            return
        }
        when (val parsed = parseAlertThreshold(editor.thresholdText, locale, target)) {
            is AlertThresholdResult.Invalid -> {
                _state.update { it.copy(editor = editor.copy(thresholdError = parsed.error)) }
                return
            }

            is AlertThresholdResult.Valid -> {
                val directionError = alertThresholdDirectionError(
                    target = target,
                    condition = condition,
                    threshold = parsed.value,
                    currentPrice = option.latestValue,
                )
                if (directionError != null) {
                    _state.update { it.copy(editor = editor.copy(thresholdError = directionError)) }
                    return
                }
                when (
                    val result = store.save(
                        PriceAlertDraft(
                            target = target,
                            condition = condition,
                            threshold = parsed.value,
                            id = editor.id,
                            expectedRevision = editor.expectedRevision,
                        ),
                    )
                ) {
                    is SaveAlertResult.Saved -> {
                        val immediate = (option.preview as? AlertObservationResult.Ready)?.let {
                            PriceAlertEvaluator.matches(condition, it.value, parsed.value)
                        } == true
                        _state.update {
                            it.copy(
                                editor = null,
                                selectedAlert = result.alert,
                                notice = if (immediate) PriceAlertNotice.TRIGGERED_IMMEDIATELY else PriceAlertNotice.SAVED,
                                requestNotificationPermission =
                                    it.notificationAccess == PriceAlertNotificationAccess.PERMISSION_REQUIRED &&
                                        !permissionWasPrompted,
                            )
                        }
                    }

                    is SaveAlertResult.Existing -> {
                        _state.update {
                            it.copy(
                                editor = null,
                                selectedAlert = result.alert,
                                notice = PriceAlertNotice.EXISTING,
                            )
                        }
                    }

                    is SaveAlertResult.Conflict -> {
                        _state.update {
                            it.copy(
                                selectedAlert = result.current,
                                notice = PriceAlertNotice.CONFLICT,
                            )
                        }
                    }
                }
            }
        }
    }

    suspend fun pause(alertId: Long): Boolean = transition(alertId, PriceAlertStatus.ENABLED)
    suspend fun resume(alertId: Long): Boolean = transition(alertId, PriceAlertStatus.PAUSED)

    private suspend fun transition(alertId: Long, status: PriceAlertStatus): Boolean {
        val alert = store.alert(alertId) ?: return false
        if (alert.status != status) return false
        val changed = if (status == PriceAlertStatus.ENABLED) {
            store.pause(alert.id, alert.revision)
        } else {
            store.resume(alert.id, alert.revision)
        }
        _state.update { it.copy(notice = if (changed) null else PriceAlertNotice.CONFLICT) }
        return changed
    }

    suspend fun delete(alertId: Long, expectedRevision: Long): Boolean {
        val deleted = store.delete(alertId, expectedRevision)
        _state.update {
            it.copy(
                selectedAlert = if (deleted && it.selectedAlert?.id == alertId) null else it.selectedAlert,
                notice = if (deleted) PriceAlertNotice.DELETED else PriceAlertNotice.CONFLICT,
            )
        }
        return deleted
    }

    private fun optionForSavedTarget(target: PriceAlertTarget): PriceAlertTargetOption =
        when (target) {
            is PriceAlertTarget.Market -> PriceAlertTargetOption(
                identity = canonicalTargetIdentity(target),
                displayName = target.displayName,
                sourceDescription = "${target.key.provider} · ${target.key.providerSymbol}",
                target = target,
                key = target.key,
            )

            is PriceAlertTarget.Formula -> PriceAlertTargetOption(
                identity = canonicalTargetIdentity(target),
                displayName = target.displayName,
                sourceDescription = target.expression,
                target = target,
            )
        }
}

internal fun marketCandidateIdentity(key: MarketKey): String {
    val canonicalKey = canonicalAlertMarketKey(key)
    return "market:${canonicalKey.provider}:${canonicalKey.providerSymbol}"
}

internal fun buildAlertFormulaTarget(item: WatchItem.Formula): PriceAlertTarget.Formula? =
    runCatching {
        val operands = item.operands.map { selection ->
            PriceAlertOperand(
                key = canonicalAlertMarketKey(selection.key),
                displayName = selection.displayName,
                symbol = selection.symbol,
                assetType = selection.assetType,
            )
        }
        PriceAlertTarget.Formula(
            displayName = item.name,
            expression = item.expression,
            operands = operands,
        )
    }.getOrNull()

internal fun resolveAlertMarketCurrency(key: MarketKey, quoteCurrency: String?): String? =
    quoteCurrency?.takeIf(String::isNotBlank)?.uppercase(Locale.ROOT) ?: nativeMarketCurrency(key)

internal fun nativeMarketCurrency(key: MarketKey): String? =
    when (key.provider.uppercase(Locale.ROOT)) {
        PortfolioCodes.ABANTETHER,
        PortfolioCodes.RAHAVARD,
        PortfolioCodes.TSETMC -> PortfolioCodes.IRT
        else -> when {
            key.providerSymbol.endsWith("-RLS", ignoreCase = true) ||
                key.providerSymbol.endsWith("IRT", ignoreCase = true) -> PortfolioCodes.IRT
            key.providerSymbol.endsWith("-USDT", ignoreCase = true) ||
                key.providerSymbol.endsWith("USDT", ignoreCase = true) -> PortfolioCodes.USDT
            key.providerSymbol.endsWith("-USD", ignoreCase = true) ||
                key.providerSymbol.endsWith("USD", ignoreCase = true) -> PortfolioCodes.USD
            else -> null
        }
    }

private suspend fun <T> loadCatalogData(block: suspend () -> T): T? =
    try {
        block()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Exception) {
        null
    }

internal suspend fun lookupAlertMarketQuote(
    savedKey: MarketKey,
    canonicalKey: MarketKey,
    lookup: suspend (MarketKey) -> WidgetQuote?,
): WidgetQuote? {
    suspend fun attempt(key: MarketKey): WidgetQuote? =
        try {
            lookup(key)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        }

    val quote = attempt(savedKey) ?: if (savedKey != canonicalKey) attempt(canonicalKey) else null
    return quote?.copy(key = canonicalKey)
}

fun priceAlertMarketTargetIdentity(key: MarketKey, @Suppress("UNUSED_PARAMETER") currency: String?): String =
    marketCandidateIdentity(key)

class PriceAlertsViewModelFactory(
    private val store: PriceAlertStore,
    private val targetCatalog: PriceAlertTargetCatalog,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(PriceAlertsViewModel::class.java))
        return PriceAlertsViewModel(store, targetCatalog) as T
    }
}
