package com.example.folio.presentation.widget

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.folio.PortfolioCodes
import com.example.folio.data.alert.PriceAlertStore
import com.example.folio.data.network.MarketQuoteClient
import com.example.folio.data.network.PriceResult
import com.example.folio.data.network.widgetQuoteForAttempt
import com.example.folio.data.widget.FormulaParseError
import com.example.folio.data.widget.FormulaParseResult
import com.example.folio.data.widget.MarketKey
import com.example.folio.data.widget.MarketSelection
import com.example.folio.data.widget.QuoteStatus
import com.example.folio.data.widget.parseMarketFormula
import com.example.folio.data.widget.DEFAULT_WIDGET_REFRESH_INTERVAL_MINUTES
import com.example.folio.data.widget.MAX_WIDGET_REFRESH_INTERVAL_MINUTES
import com.example.folio.data.widget.MIN_WIDGET_REFRESH_INTERVAL_MINUTES
import com.example.folio.data.widget.WidgetConfiguration
import com.example.folio.data.widget.WidgetKind
import com.example.folio.data.widget.WidgetQuote
import com.example.folio.data.widget.WidgetRepository
import com.example.folio.data.widget.WatchItem
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

private const val DEFAULT_CUSTOM_REFRESH_INTERVAL_MINUTES = 15

private fun parseRefreshIntervalMinutes(value: String): Int? {
    val normalized = buildString {
        value.trim().forEach { character ->
            val digit = character.digitToIntOrNull() ?: return null
            append(('0'.code + digit).toChar())
        }
    }
    return normalized.toIntOrNull()
}

internal data class WidgetConfigurationItemDraft(
    val draftId: Long,
    val item: WatchItem,
)

private fun WatchItem.withActiveStatus(isActive: Boolean): WatchItem = when (this) {
    is WatchItem.Market -> copy(isActive = isActive)
    is WatchItem.Formula -> copy(isActive = isActive)
}

private fun insertInActiveGroup(
    items: List<WidgetConfigurationItemDraft>,
    row: WidgetConfigurationItemDraft,
): List<WidgetConfigurationItemDraft> {
    val activeItems = items.filter { it.item.isActive }
    val inactiveItems = items.filterNot { it.item.isActive }
    return if (row.item.isActive) activeItems + row + inactiveItems else activeItems + inactiveItems + row
}

internal data class WidgetFormulaEditorDraft(
    val itemIndex: Int?,
    val itemDraftId: Long,
    val formulaId: Long,
    val name: String,
    val expression: String,
    val operands: List<MarketSelection>,
    val cursor: Int,
    val assetType: String = PortfolioCodes.CRYPTO,
    val previewQuotes: Map<MarketKey, WidgetQuote> = emptyMap(),
    val preview: MarketFormulaPresentation? = null,
    val parseError: FormulaParseError? = null,
    val limitReached: Boolean = false,
    val isRefreshing: Boolean = false,
    val previewRefreshFailed: Boolean = false,
    val requestId: Long = 0L,
) {
    val canApply: Boolean
        get() = name.isNotBlank() && name.length <= 40 &&
            parseMarketFormula(expression, operands) is FormulaParseResult.Parsed
}

internal data class WidgetConfigurationUiState(
    val appWidgetId: Int? = null,
    val kind: WidgetKind? = null,
    val initialized: Boolean = false,
    val isLoading: Boolean = true,
    val currency: String = PortfolioCodes.IRT,
    val hideTotal: Boolean = false,
    val refreshIntervalMinutes: Int = DEFAULT_WIDGET_REFRESH_INTERVAL_MINUTES,
    val isCustomRefreshInterval: Boolean = false,
    val customRefreshIntervalText: String = DEFAULT_CUSTOM_REFRESH_INTERVAL_MINUTES.toString(),
    val items: List<WidgetConfigurationItemDraft> = emptyList(),
    val nextDraftId: Long = 1L,
    val formulaDraft: WidgetFormulaEditorDraft? = null,
    val assetEditorOpen: Boolean = false,
    val assetType: String = PortfolioCodes.CRYPTO,
    val provider: String = "",
    val query: String = "",
    val providerSymbol: String = "",
    val market: MarketSelection? = null,
    val marketValidated: Boolean = false,
    val marketDuplicate: Boolean = false,
    val isSaving: Boolean = false,
    val saveError: Boolean = false,
    val loadError: Boolean = false,
    val savedConfiguration: WidgetConfiguration? = null,
    val alertTargetIdentities: Set<String> = emptySet(),
) {
    val markets: List<MarketSelection>
        get() = items.mapNotNull { (it.item as? WatchItem.Market)?.selection }

    val canApplyFormula: Boolean
        get() = formulaDraft?.canApply == true

    val canAddMarket: Boolean
        get() = assetEditorOpen && marketValidated && market != null && !marketDuplicate

    val canSave: Boolean
        get() = initialized && !isLoading && !isSaving && !loadError &&
            isRefreshIntervalValid && formulaDraft == null && !assetEditorOpen && (when (kind) {
            WidgetKind.PORTFOLIO -> true
            WidgetKind.ASSET_PRICE -> items.isNotEmpty()
            null -> false
        })

    val isRefreshIntervalValid: Boolean
        get() = if (isCustomRefreshInterval) {
            parseRefreshIntervalMinutes(customRefreshIntervalText)?.let {
                it in MIN_WIDGET_REFRESH_INTERVAL_MINUTES..MAX_WIDGET_REFRESH_INTERVAL_MINUTES
            } == true
        } else {
            refreshIntervalMinutes in MIN_WIDGET_REFRESH_INTERVAL_MINUTES..MAX_WIDGET_REFRESH_INTERVAL_MINUTES
        }
}

internal class WidgetConfigurationViewModel(
    private val repository: WidgetRepository,
    private val savedStateHandle: SavedStateHandle,
    private val fetchPreviewQuotes: suspend (Set<MarketKey>) -> Map<MarketKey, Result<PriceResult>> =
        MarketQuoteClient()::fetchAll,
    priceAlertStore: PriceAlertStore? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(readSavedState())
    val state: StateFlow<WidgetConfigurationUiState> = _state.asStateFlow()
    private var previewJob: Job? = null
    private var previewRequestSequence = 0L

    init {
        priceAlertStore?.let { alertStore ->
            viewModelScope.launch {
                alertStore.observeAlerts()
                    .map { alerts ->
                        alerts.asSequence()
                            .mapNotNull { marketWatchAlertTargetIdentity(it.target) }
                            .toSet()
                    }
                    .distinctUntilChanged()
                    .collect { identities ->
                        update { it.copy(alertTargetIdentities = identities) }
                    }
            }
        }
    }

    fun initialize(appWidgetId: Int, kind: WidgetKind, existing: WidgetConfiguration?) {
        require(appWidgetId > 0)
        val savedConfiguration = existing?.takeIf {
            it.appWidgetId == appWidgetId &&
                it.kind == kind &&
                it.retainedAt == null &&
                it.revision > 0L
        }
        val current = _state.value
        if (current.initialized && current.appWidgetId == appWidgetId && current.kind == kind) {
            setState(
                current.copy(
                    isLoading = false,
                    isSaving = false,
                    savedConfiguration = savedConfiguration,
                ),
            )
            return
        }

        val hasMatchingRestoredDraft =
            savedStateHandle.get<Boolean>(KEY_INITIALIZED) == true &&
                savedStateHandle.get<Int>(KEY_WIDGET_ID) == appWidgetId &&
                savedStateHandle.get<String>(KEY_KIND) == kind.name
        if (hasMatchingRestoredDraft) {
            setState(current.copy(isLoading = false, savedConfiguration = savedConfiguration))
            return
        }

        val saved = existing?.takeIf { it.kind == kind }
        val isClonedConfiguration = saved != null && saved.appWidgetId != appWidgetId
        val draftItems = saved?.items.orEmpty().mapIndexed { index, item ->
            val draftItem = if (isClonedConfiguration && item is WatchItem.Formula) {
                item.copy(formulaId = 0L)
            } else {
                item
            }
            WidgetConfigurationItemDraft(draftId = index + 1L, item = draftItem)
        }
        setState(
            WidgetConfigurationUiState(
                appWidgetId = appWidgetId,
                kind = kind,
                initialized = true,
                isLoading = false,
                currency = saved?.currency ?: PortfolioCodes.IRT,
                hideTotal = saved?.hideTotal ?: false,
                refreshIntervalMinutes = saved?.refreshIntervalMinutes
                    ?: DEFAULT_WIDGET_REFRESH_INTERVAL_MINUTES,
                isCustomRefreshInterval = saved?.refreshIntervalMinutes?.let { it !in REFRESH_INTERVAL_PRESETS }
                    ?: false,
                customRefreshIntervalText = saved?.refreshIntervalMinutes
                    ?.takeIf { it !in REFRESH_INTERVAL_PRESETS }
                    ?.toString()
                    ?: DEFAULT_CUSTOM_REFRESH_INTERVAL_MINUTES.toString(),
                items = draftItems,
                nextDraftId = draftItems.size + 1L,
                savedConfiguration = savedConfiguration,
                alertTargetIdentities = current.alertTargetIdentities,
                assetType = saved?.market?.assetType ?: PortfolioCodes.CRYPTO,
                provider = "",
            ),
        )
    }

    fun markLoadFailed() {
        update { it.copy(isLoading = false, loadError = true) }
    }

    fun updateCurrency(currency: String) {
        require(currency == PortfolioCodes.IRT || currency == PortfolioCodes.USD)
        if (_state.value.kind != WidgetKind.PORTFOLIO) return
        update { it.copy(currency = currency, saveError = false) }
    }

    fun updateHideTotal(hidden: Boolean) {
        if (_state.value.kind != WidgetKind.PORTFOLIO) return
        update { it.copy(hideTotal = hidden, saveError = false) }
    }

    fun updateRefreshIntervalSelection(minutes: Int?) {
        val current = _state.value
        if (minutes == null) {
            val customText = current.customRefreshIntervalText
                .takeIf(String::isNotBlank)
                ?: DEFAULT_CUSTOM_REFRESH_INTERVAL_MINUTES.toString()
            val customMinutes = parseRefreshIntervalMinutes(customText)
                ?.takeIf { it in MIN_WIDGET_REFRESH_INTERVAL_MINUTES..MAX_WIDGET_REFRESH_INTERVAL_MINUTES }
                ?: DEFAULT_CUSTOM_REFRESH_INTERVAL_MINUTES
            update {
                it.copy(
                    refreshIntervalMinutes = customMinutes,
                    isCustomRefreshInterval = true,
                    customRefreshIntervalText = customText,
                    saveError = false,
                )
            }
        } else {
            require(minutes in REFRESH_INTERVAL_PRESETS)
            update {
                it.copy(
                    refreshIntervalMinutes = minutes,
                    isCustomRefreshInterval = false,
                    saveError = false,
                )
            }
        }
    }

    fun updateCustomRefreshInterval(value: String) {
        val parsed = parseRefreshIntervalMinutes(value)?.takeIf {
            it in MIN_WIDGET_REFRESH_INTERVAL_MINUTES..MAX_WIDGET_REFRESH_INTERVAL_MINUTES
        }
        update {
            it.copy(
                customRefreshIntervalText = value,
                refreshIntervalMinutes = parsed ?: it.refreshIntervalMinutes,
                isCustomRefreshInterval = true,
                saveError = false,
            )
        }
    }

    fun updateAssetType(assetType: String) {
        if (_state.value.kind != WidgetKind.ASSET_PRICE || _state.value.assetType == assetType) return
        update {
            it.copy(
                assetType = assetType,
                provider = "",
                query = "",
                providerSymbol = "",
                market = null,
                marketValidated = false,
                saveError = false,
            )
        }
    }

    fun updateProvider(provider: String) {
        if (_state.value.kind != WidgetKind.ASSET_PRICE || _state.value.provider == provider) return
        update {
            it.copy(
                provider = provider,
                query = "",
                providerSymbol = "",
                market = null,
                marketValidated = false,
                saveError = false,
            )
        }
    }

    fun updateQuery(query: String) {
        update { it.copy(query = query, saveError = false) }
    }

    fun updateProviderSymbol(providerSymbol: String) {
        update {
            it.copy(
                providerSymbol = providerSymbol,
                market = null,
                marketValidated = false,
                saveError = false,
            )
        }
    }

    fun updateMarketSelection(selection: MarketSelection?) {
        update {
            it.copy(
                assetType = selection?.assetType ?: it.assetType,
                provider = selection?.key?.provider ?: it.provider,
                providerSymbol = selection?.key?.providerSymbol ?: it.providerSymbol,
                market = selection,
                marketValidated = selection != null,
                saveError = false,
            )
        }
    }

    fun openAssetEditor() {
        val current = _state.value
        if (current.kind != WidgetKind.ASSET_PRICE || current.formulaDraft != null) return
        update {
            it.copy(
                assetEditorOpen = true,
                provider = "",
                query = "",
                providerSymbol = "",
                market = null,
                marketValidated = false,
                saveError = false,
            )
        }
    }

    fun cancelAssetEditor() {
        if (!_state.value.assetEditorOpen) return
        update {
            it.copy(
                assetEditorOpen = false,
                provider = "",
                query = "",
                providerSymbol = "",
                market = null,
                marketValidated = false,
                saveError = false,
            )
        }
    }

    fun addPendingMarket() {
        val current = _state.value
        val selection = current.market?.takeIf { current.marketValidated } ?: return
        if (current.marketDuplicate) return
        val canonical = canonicalKey(selection.key)
        val marketRow = WidgetConfigurationItemDraft(
            draftId = current.nextDraftId,
            item = WatchItem.Market(selection.copy(key = canonical)),
        )
        update {
            it.copy(
                items = insertInActiveGroup(it.items, marketRow),
                nextDraftId = it.nextDraftId + 1L,
                assetEditorOpen = false,
                market = null,
                marketValidated = false,
                provider = "",
                query = "",
                providerSymbol = "",
                saveError = false,
            )
        }
    }

    fun removeMarket(key: MarketKey) {
        update { current ->
            current.copy(
                items = current.items.filterNot { row ->
                    val market = row.item as? WatchItem.Market
                    market != null && canonicalKey(market.selection.key) == canonicalKey(key)
                },
                saveError = false,
            )
        }
    }

    fun removeItem(draftId: Long) {
        update { current ->
            current.copy(
                items = current.items.filterNot { it.draftId == draftId },
                saveError = false,
            )
        }
    }

    fun setItemActive(draftId: Long, isActive: Boolean) {
        update { current ->
            val row = current.items.firstOrNull { it.draftId == draftId } ?: return@update current
            if (row.item.isActive == isActive) {
                current
            } else {
                val updatedRow = row.copy(item = row.item.withActiveStatus(isActive))
                val remainingItems = current.items.filterNot { it.draftId == draftId }
                current.copy(
                    items = insertInActiveGroup(remainingItems, updatedRow),
                    saveError = false,
                )
            }
        }
    }

    fun moveMarket(fromIndex: Int, toIndex: Int) {
        val rows = _state.value.items.mapIndexedNotNull { index, row ->
            if (row.item is WatchItem.Market) index else null
        }
        if (fromIndex !in rows.indices || toIndex !in rows.indices) return
        moveItem(rows[fromIndex], rows[toIndex])
    }

    fun moveItem(fromIndex: Int, toIndex: Int) {
        update { current ->
            if (current.kind != WidgetKind.ASSET_PRICE ||
                fromIndex !in current.items.indices ||
                toIndex !in current.items.indices ||
                fromIndex == toIndex ||
                current.items[fromIndex].item.isActive != current.items[toIndex].item.isActive
            ) {
                current
            } else {
                val reordered = current.items.toMutableList()
                val moved = reordered.removeAt(fromIndex)
                reordered.add(toIndex, moved)
                current.copy(items = reordered, saveError = false)
            }
        }
    }

    fun openFormulaEditor(itemIndex: Int?) {
        val current = _state.value
        if (current.kind != WidgetKind.ASSET_PRICE) return
        val editing = itemIndex?.let { index ->
            current.items.getOrNull(index)?.let { row ->
                (row.item as? WatchItem.Formula)?.let { row to it }
            }
        }
        if (itemIndex != null && editing == null) return
        val draftId = editing?.first?.draftId ?: current.nextDraftId
        val formula = editing?.second
        previewJob?.cancel()
        update {
            it.copy(
                formulaDraft = WidgetFormulaEditorDraft(
                    itemIndex = editing?.let { itemIndex },
                    itemDraftId = draftId,
                    formulaId = formula?.formulaId ?: 0L,
                    name = formula?.name.orEmpty(),
                    expression = formula?.expression.orEmpty(),
                    operands = formula?.operands.orEmpty(),
                    cursor = formula?.expression?.length ?: 0,
                ),
                saveError = false,
            )
        }
    }

    fun updateFormulaName(name: String) {
        updateFormulaDraft { draft -> draft.copy(name = name, limitReached = false) }
    }

    fun updateFormulaAssetType(assetType: String) {
        updateFormulaDraft { it.copy(assetType = assetType) }
    }

    fun updateFormulaExpression(expression: String, cursor: Int = expression.length) {
        previewJob?.cancel()
        previewJob = null
        updateFormulaDraft { draft ->
            draft.copy(
                expression = expression,
                cursor = cursor.coerceIn(0, expression.length),
                preview = presentMarketFormula(
                    item = draft.toFormula(expression = expression),
                    quotes = draft.previewQuotes,
                    now = Instant.now(),
                ),
                parseError = (parseMarketFormula(expression, draft.operands) as? FormulaParseResult.Invalid)?.error,
                limitReached = false,
                isRefreshing = false,
                previewRefreshFailed = false,
            )
        }
    }

    fun insertFormulaText(token: String) {
        val draft = _state.value.formulaDraft ?: return
        val cursor = draft.cursor.coerceIn(0, draft.expression.length)
        val insertion = " $token "
        val updated = draft.expression.substring(0, cursor) + insertion + draft.expression.substring(cursor)
        updateFormulaExpression(updated, cursor + insertion.length)
    }

    fun insertFormulaMarket(selection: MarketSelection) {
        val draft = _state.value.formulaDraft ?: return
        val canonical = selection.copy(key = canonicalKey(selection.key))
        val slot = draft.operands.indexOfFirst { it.key == canonical.key }.takeIf { it >= 0 }
            ?: if (draft.operands.size < 16) draft.operands.size else {
                updateFormulaDraft { it.copy(limitReached = true) }
                return
            }
        val operands = if (slot < draft.operands.size) draft.operands
        else draft.operands + canonical
        val cursor = draft.cursor.coerceIn(0, draft.expression.length)
        val insertion = " @${slot + 1} "
        val expression = draft.expression.substring(0, cursor) + insertion + draft.expression.substring(cursor)
        updateFormulaDraft { it.copy(operands = operands) }
        updateFormulaExpression(expression, cursor + insertion.length)
    }

    fun removeFormulaOperand(slot: Int) {
        val draft = _state.value.formulaDraft ?: return
        if (slot !in draft.operands.indices) return
        val removedSlot = slot + 1
        val removed = draft.operands[slot]
        val operands = draft.operands.filterNot { it.key == removed.key }
        val expression = Regex("@([0-9]+)").replace(draft.expression) { match ->
            val reference = match.groupValues[1].toIntOrNull() ?: return@replace match.value
            when {
                reference == removedSlot -> ""
                reference > removedSlot -> "@${reference - 1}"
                else -> match.value
            }
        }
        updateFormulaDraft { it.copy(operands = operands) }
        updateFormulaExpression(expression, expression.length)
    }

    fun applyFormulaDraft() {
        val current = _state.value
        val draft = current.formulaDraft ?: return
        if (!draft.canApply) return
        val formulaIsActive = draft.itemIndex
            ?.let { current.items.getOrNull(it)?.item?.isActive }
            ?: true
        val formula = WatchItem.Formula(
            formulaId = draft.formulaId,
            name = draft.name.trim(),
            expression = draft.expression,
            operands = draft.operands,
            isActive = formulaIsActive,
        )
        var updatedItems = current.items
        if (draft.itemIndex == null) {
            updatedItems = insertInActiveGroup(
                updatedItems,
                WidgetConfigurationItemDraft(draft.itemDraftId, formula),
            )
        } else {
            val index = draft.itemIndex
            if (index !in updatedItems.indices || updatedItems[index].draftId != draft.itemDraftId) return
            updatedItems = updatedItems.toMutableList().apply {
                this[index] = this[index].copy(item = formula)
            }
        }
        previewJob?.cancel()
        previewJob = null
        update {
            it.copy(
                items = updatedItems,
                nextDraftId = maxOf(it.nextDraftId, draft.itemDraftId + 1L),
                formulaDraft = null,
                saveError = false,
            )
        }
    }

    fun cancelFormulaEdit() {
        previewJob?.cancel()
        previewJob = null
        update { it.copy(formulaDraft = null) }
    }

    suspend fun refreshFormulaPreviewFromCache() {
        val draft = _state.value.formulaDraft ?: return
        previewJob?.cancel()
        val requestJob = currentCoroutineContext().job
        previewJob = requestJob
        val requestId = nextPreviewRequestId(draft)
        try {
            val cached = loadCachedQuotes(draft.operands.map { it.key }.toSet())
            publishPreviewIfCurrent(draft, requestId, cached, isRefreshing = false)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            publishPreviewIfCurrent(draft, requestId, emptyMap(), isRefreshing = false)
        } finally {
            if (previewJob === requestJob) previewJob = null
        }
    }

    suspend fun refreshFormulaPreview() {
        val draft = _state.value.formulaDraft ?: return
        previewJob?.cancel()
        val requestJob = currentCoroutineContext().job
        previewJob = requestJob
        val requestId = nextPreviewRequestId(draft)
        val keys = draft.operands.map { canonicalKey(it.key) }.toSet()
        updateFormulaDraft { it.copy(isRefreshing = true, requestId = requestId, parseError = null) }
        var oldQuotes = draft.previewQuotes
        try {
            oldQuotes = loadCachedQuotes(keys) + oldQuotes
            val attemptedAt = Instant.now()
            val results = fetchPreviewQuotes(keys)
            val completedAt = Instant.now()
            val merged = keys.associate { canonical ->
                val savedKey = draft.operands.first { canonicalKey(it.key) == canonical }.key
                val result = results[canonical] ?: Result.failure(IllegalStateException("No preview result"))
                val incoming = widgetQuoteForAttempt(canonical, result, attemptedAt, completedAt)
                savedKey to mergePreviewQuote(savedKey, oldQuotes[canonical] ?: oldQuotes[savedKey], incoming)
            }
            publishPreviewIfCurrent(
                draft,
                requestId,
                merged,
                isRefreshing = false,
                previewRefreshFailed = false,
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            publishPreviewIfCurrent(
                draft,
                requestId,
                oldQuotes,
                isRefreshing = false,
                previewRefreshFailed = true,
            )
        } finally {
            if (previewJob === requestJob) previewJob = null
        }
    }

    private fun updateFormulaDraft(transform: (WidgetFormulaEditorDraft) -> WidgetFormulaEditorDraft) {
        update { current ->
            val draft = current.formulaDraft ?: return@update current
            val transformed = transform(draft)
            current.copy(
                formulaDraft = transformed.copy(
                    parseError = (parseMarketFormula(
                        transformed.expression,
                        transformed.operands,
                    ) as? FormulaParseResult.Invalid)?.error,
                    preview = presentMarketFormula(
                        item = transformed.toFormula(),
                        quotes = transformed.previewQuotes,
                        now = Instant.now(),
                    ),
                ),
                saveError = false,
            )
        }
    }

    private fun nextPreviewRequestId(draft: WidgetFormulaEditorDraft): Long {
        previewRequestSequence = maxOf(previewRequestSequence, draft.requestId) + 1L
        val requestId = previewRequestSequence
        updateFormulaDraft { it.copy(requestId = requestId) }
        return requestId
    }

    private suspend fun loadCachedQuotes(keys: Set<MarketKey>): Map<MarketKey, WidgetQuote> =
        keys.mapNotNull { key ->
            val quote = repository.quote(key)?.takeIf { it.key == key }
            quote?.let { key to it }
        }.toMap()

    private fun publishPreviewIfCurrent(
        original: WidgetFormulaEditorDraft,
        requestId: Long,
        quotes: Map<MarketKey, WidgetQuote>,
        isRefreshing: Boolean,
        previewRefreshFailed: Boolean = false,
    ) {
        val active = _state.value.formulaDraft ?: return
        if (active.itemDraftId != original.itemDraftId ||
            active.expression != original.expression ||
            active.requestId != requestId
        ) return
        updateFormulaDraft {
            val merged = it.previewQuotes + quotes
            it.copy(
                previewQuotes = merged,
                isRefreshing = isRefreshing,
                previewRefreshFailed = previewRefreshFailed,
                preview = presentMarketFormula(it.toFormula(), merged, Instant.now()),
            )
        }
    }

    private fun mergePreviewQuote(
        key: MarketKey,
        cached: WidgetQuote?,
        incoming: WidgetQuote,
    ): WidgetQuote {
        val exactIncoming = incoming.copy(key = key)
        if (exactIncoming.status != QuoteStatus.FAILED || cached?.lastSuccessAt == null || cached.price == null) {
            return exactIncoming
        }
        return cached.copy(
            key = key,
            lastAttemptAt = exactIncoming.lastAttemptAt,
            status = QuoteStatus.FAILED,
            lastError = exactIncoming.lastError,
        )
    }

    private fun WidgetFormulaEditorDraft.toFormula(
        expression: String = this.expression,
    ) = WatchItem.Formula(
        formulaId = formulaId,
        name = name.ifBlank { "Formula" },
        expression = expression,
        operands = operands,
    )

    private fun canonicalKey(key: MarketKey): MarketKey =
        runCatching {
            MarketQuoteClient().canonicalKey(key.provider, key.providerSymbol)
        }.getOrElse {
            MarketKey(key.provider.trim().uppercase(), key.providerSymbol.trim())
        }

    suspend fun save(): WidgetConfiguration? {
        val current = _state.value
        if (!current.canSave) return null

        setState(current.copy(isSaving = true, saveError = false))
        return try {
            val saved = repository.save(current.toConfiguration())
            update { it.copy(isSaving = false) }
            saved
        } catch (cancellation: CancellationException) {
            update { it.copy(isSaving = false) }
            throw cancellation
        } catch (_: Exception) {
            update { it.copy(isSaving = false, saveError = true) }
            null
        }
    }

    private fun update(transform: (WidgetConfigurationUiState) -> WidgetConfigurationUiState) {
        setState(transform(_state.value))
    }

    private fun setState(newValue: WidgetConfigurationUiState) {
        val value = withMarketDuplicate(newValue)
        _state.value = value
        savedStateHandle[KEY_WIDGET_ID] = value.appWidgetId
        savedStateHandle[KEY_KIND] = value.kind?.name
        savedStateHandle[KEY_INITIALIZED] = value.initialized
        savedStateHandle[KEY_CURRENCY] = value.currency
        savedStateHandle[KEY_HIDE_TOTAL] = value.hideTotal
        savedStateHandle[KEY_REFRESH_INTERVAL_MINUTES] = value.refreshIntervalMinutes
        savedStateHandle[KEY_IS_CUSTOM_REFRESH_INTERVAL] = value.isCustomRefreshInterval
        savedStateHandle[KEY_CUSTOM_REFRESH_INTERVAL_TEXT] = value.customRefreshIntervalText
        savedStateHandle[KEY_ASSET_TYPE] = value.assetType
        savedStateHandle[KEY_ASSET_EDITOR_OPEN] = value.assetEditorOpen
        savedStateHandle[KEY_PROVIDER] = value.provider
        savedStateHandle[KEY_QUERY] = value.query
        savedStateHandle[KEY_PROVIDER_SYMBOL] = value.providerSymbol
        savedStateHandle[KEY_MARKET_VALIDATED] = value.marketValidated
        savedStateHandle[KEY_LOAD_ERROR] = value.loadError
        savedStateHandle[KEY_MARKET_PROVIDER] = value.market?.key?.provider
        savedStateHandle[KEY_MARKET_PROVIDER_SYMBOL] = value.market?.key?.providerSymbol
        savedStateHandle[KEY_MARKET_DISPLAY_NAME] = value.market?.displayName
        savedStateHandle[KEY_MARKET_SYMBOL] = value.market?.symbol
        savedStateHandle[KEY_MARKET_ASSET_TYPE] = value.market?.assetType
        savedStateHandle[KEY_SELECTED_PROVIDERS] = ArrayList(value.markets.map { it.key.provider })
        savedStateHandle[KEY_SELECTED_SYMBOLS] = ArrayList(value.markets.map { it.key.providerSymbol })
        savedStateHandle[KEY_SELECTED_NAMES] = ArrayList(value.markets.map { it.displayName })
        savedStateHandle[KEY_SELECTED_ASSET_SYMBOLS] = ArrayList(value.markets.map { it.symbol })
        savedStateHandle[KEY_SELECTED_TYPES] = ArrayList(value.markets.map { it.assetType })
        savedStateHandle[KEY_ITEMS] = ArrayList(value.items.map(::encodeItemDraft))
        savedStateHandle[KEY_NEXT_DRAFT_ID] = value.nextDraftId
        val editor = value.formulaDraft
        savedStateHandle[KEY_FORMULA_EDITOR_OPEN] = editor != null
        savedStateHandle[KEY_FORMULA_EDITOR_INDEX] = editor?.itemIndex ?: -1
        savedStateHandle[KEY_FORMULA_EDITOR_DRAFT_ID] = editor?.itemDraftId
        savedStateHandle[KEY_FORMULA_EDITOR_ID] = editor?.formulaId
        savedStateHandle[KEY_FORMULA_EDITOR_NAME] = editor?.name
        savedStateHandle[KEY_FORMULA_EDITOR_EXPRESSION] = editor?.expression
        savedStateHandle[KEY_FORMULA_EDITOR_OPERANDS] = editor?.let { encodeSelections(it.operands) }
        savedStateHandle[KEY_FORMULA_EDITOR_CURSOR] = editor?.cursor
        savedStateHandle[KEY_FORMULA_EDITOR_ASSET_TYPE] = editor?.assetType
        savedStateHandle[KEY_FORMULA_EDITOR_LIMIT] = editor?.limitReached ?: false
        savedStateHandle[KEY_FORMULA_EDITOR_REQUEST_ID] = editor?.requestId
    }

    private fun withMarketDuplicate(value: WidgetConfigurationUiState): WidgetConfigurationUiState {
        val pending = value.market?.takeIf { value.marketValidated }
            ?: return value.copy(marketDuplicate = false)
        val canonical = canonicalKey(pending.key)
        val duplicate = value.markets.any { canonicalKey(it.key) == canonical }
        return value.copy(marketDuplicate = duplicate)
    }

    private fun readSavedState(): WidgetConfigurationUiState {
        val marketProvider = savedStateHandle.get<String>(KEY_MARKET_PROVIDER)
        val marketProviderSymbol = savedStateHandle.get<String>(KEY_MARKET_PROVIDER_SYMBOL)
        val displayName = savedStateHandle.get<String>(KEY_MARKET_DISPLAY_NAME)
        val symbol = savedStateHandle.get<String>(KEY_MARKET_SYMBOL)
        val assetType = savedStateHandle.get<String>(KEY_MARKET_ASSET_TYPE)
        val market = if (
            marketProvider != null && marketProviderSymbol != null &&
            displayName != null && symbol != null && assetType != null
        ) {
            MarketSelection(
                key = MarketKey(marketProvider, marketProviderSymbol),
                displayName = displayName,
                symbol = symbol,
                assetType = assetType,
            )
        } else {
            null
        }
        val providers = savedStateHandle.get<ArrayList<String>>(KEY_SELECTED_PROVIDERS).orEmpty()
        val symbols = savedStateHandle.get<ArrayList<String>>(KEY_SELECTED_SYMBOLS).orEmpty()
        val names = savedStateHandle.get<ArrayList<String>>(KEY_SELECTED_NAMES).orEmpty()
        val assetSymbols = savedStateHandle.get<ArrayList<String>>(KEY_SELECTED_ASSET_SYMBOLS).orEmpty()
        val types = savedStateHandle.get<ArrayList<String>>(KEY_SELECTED_TYPES).orEmpty()
        val legacyMarkets = providers.indices.mapNotNull { index ->
            if (index >= symbols.size || index >= names.size || index >= assetSymbols.size || index >= types.size) {
                null
            } else {
                MarketSelection(
                    key = MarketKey(providers[index], symbols[index]),
                    displayName = names[index],
                    symbol = assetSymbols[index],
                    assetType = types[index],
                )
            }
        }
        val rows = savedStateHandle.get<ArrayList<String>>(KEY_ITEMS)
            ?.mapNotNull(::decodeItemDraft)
            ?: legacyMarkets.ifEmpty { listOfNotNull(market) }
                .mapIndexed { index, selection ->
                    WidgetConfigurationItemDraft(index + 1L, WatchItem.Market(selection))
                }
        val nextDraftId = savedStateHandle.get<Long>(KEY_NEXT_DRAFT_ID)
            ?: ((rows.maxOfOrNull(WidgetConfigurationItemDraft::draftId) ?: 0L) + 1L)
        val expression = savedStateHandle.get<String>(KEY_FORMULA_EDITOR_EXPRESSION).orEmpty()
        val operands = savedStateHandle.get<String>(KEY_FORMULA_EDITOR_OPERANDS)
            ?.let(::decodeSelections)
            .orEmpty()
        val editor = if (savedStateHandle.get<Boolean>(KEY_FORMULA_EDITOR_OPEN) == true) {
            WidgetFormulaEditorDraft(
                itemIndex = savedStateHandle.get<Int>(KEY_FORMULA_EDITOR_INDEX)?.takeIf { it >= 0 },
                itemDraftId = savedStateHandle.get<Long>(KEY_FORMULA_EDITOR_DRAFT_ID) ?: nextDraftId,
                formulaId = savedStateHandle.get<Long>(KEY_FORMULA_EDITOR_ID) ?: 0L,
                name = savedStateHandle.get<String>(KEY_FORMULA_EDITOR_NAME).orEmpty(),
                expression = expression,
                operands = operands,
                cursor = (savedStateHandle.get<Int>(KEY_FORMULA_EDITOR_CURSOR) ?: expression.length)
                    .coerceIn(0, expression.length),
                assetType = savedStateHandle.get<String>(KEY_FORMULA_EDITOR_ASSET_TYPE) ?: PortfolioCodes.CRYPTO,
                parseError = (parseMarketFormula(expression, operands) as? FormulaParseResult.Invalid)?.error,
                limitReached = savedStateHandle.get<Boolean>(KEY_FORMULA_EDITOR_LIMIT) ?: false,
                requestId = savedStateHandle.get<Long>(KEY_FORMULA_EDITOR_REQUEST_ID) ?: 0L,
            ).let { draft ->
                draft.copy(preview = presentMarketFormula(draft.toFormula(), emptyMap(), Instant.now()))
            }
        } else {
            null
        }

        return withMarketDuplicate(
            WidgetConfigurationUiState(
                appWidgetId = savedStateHandle.get<Int>(KEY_WIDGET_ID),
                kind = savedStateHandle.get<String>(KEY_KIND)?.let { runCatching { WidgetKind.valueOf(it) }.getOrNull() },
                initialized = savedStateHandle.get<Boolean>(KEY_INITIALIZED) ?: false,
                isLoading = savedStateHandle.get<Boolean>(KEY_INITIALIZED) != true,
                currency = savedStateHandle.get<String>(KEY_CURRENCY) ?: PortfolioCodes.IRT,
                hideTotal = savedStateHandle.get<Boolean>(KEY_HIDE_TOTAL) ?: false,
                refreshIntervalMinutes = savedStateHandle.get<Int>(KEY_REFRESH_INTERVAL_MINUTES)
                    ?: DEFAULT_WIDGET_REFRESH_INTERVAL_MINUTES,
                isCustomRefreshInterval = savedStateHandle.get<Boolean>(KEY_IS_CUSTOM_REFRESH_INTERVAL) ?: false,
                customRefreshIntervalText = savedStateHandle.get<String>(KEY_CUSTOM_REFRESH_INTERVAL_TEXT)
                    ?: DEFAULT_CUSTOM_REFRESH_INTERVAL_MINUTES.toString(),
                items = rows,
                nextDraftId = nextDraftId,
                formulaDraft = editor,
                assetEditorOpen = savedStateHandle.get<Boolean>(KEY_ASSET_EDITOR_OPEN) ?: false,
                assetType = savedStateHandle.get<String>(KEY_ASSET_TYPE) ?: market?.assetType ?: PortfolioCodes.CRYPTO,
                provider = savedStateHandle.get<String>(KEY_PROVIDER).orEmpty(),
                query = savedStateHandle.get<String>(KEY_QUERY).orEmpty(),
                providerSymbol = savedStateHandle.get<String>(KEY_PROVIDER_SYMBOL).orEmpty(),
                market = market,
                marketValidated = savedStateHandle.get<Boolean>(KEY_MARKET_VALIDATED) ?: (market != null),
                loadError = savedStateHandle.get<Boolean>(KEY_LOAD_ERROR) ?: false,
            ),
        )
    }

    private fun encodeItemDraft(row: WidgetConfigurationItemDraft): String = when (val item = row.item) {
        is WatchItem.Market -> encodeFields(
            listOf(
                "market",
                row.draftId.toString(),
                item.selection.key.provider,
                item.selection.key.providerSymbol,
                item.selection.displayName,
                item.selection.symbol,
                item.selection.assetType,
                item.selection.selectionId.toString(),
                item.isActive.toString(),
            ),
        )
        is WatchItem.Formula -> encodeFields(
            listOf(
                "formula",
                row.draftId.toString(),
                item.formulaId.toString(),
                item.name,
                item.expression,
                encodeSelections(item.operands),
                item.isActive.toString(),
            ),
        )
    }

    private fun decodeItemDraft(encoded: String): WidgetConfigurationItemDraft? = runCatching {
        val fields = decodeFields(encoded)
        when (fields[0]) {
            "market" -> WidgetConfigurationItemDraft(
                draftId = fields[1].toLong(),
                item = WatchItem.Market(
                    MarketSelection(
                        key = MarketKey(fields[2], fields[3]),
                        displayName = fields[4],
                        symbol = fields[5],
                        assetType = fields[6],
                        selectionId = fields[7].toLong(),
                    ),
                    isActive = fields.getOrNull(8)?.toBooleanStrictOrNull() ?: true,
                ),
            )
            "formula" -> WidgetConfigurationItemDraft(
                draftId = fields[1].toLong(),
                item = WatchItem.Formula(
                    formulaId = fields[2].toLong(),
                    name = fields[3],
                    expression = fields[4],
                    operands = decodeSelections(fields[5]),
                    isActive = fields.getOrNull(6)?.toBooleanStrictOrNull() ?: true,
                ),
            )
            else -> null
        }
    }.getOrNull()

    private fun encodeSelections(selections: List<MarketSelection>): String =
        selections.joinToString(";") { selection ->
            encodeFields(
                listOf(
                    selection.key.provider,
                    selection.key.providerSymbol,
                    selection.displayName,
                    selection.symbol,
                    selection.assetType,
                    selection.selectionId.toString(),
                ),
            )
        }

    private fun decodeSelections(encoded: String): List<MarketSelection> =
        encoded.split(';').filter(String::isNotEmpty).mapNotNull { selection ->
            runCatching {
                val fields = decodeFields(selection)
                MarketSelection(
                    key = MarketKey(fields[0], fields[1]),
                    displayName = fields[2],
                    symbol = fields[3],
                    assetType = fields[4],
                    selectionId = fields[5].toLong(),
                )
            }.getOrNull()
        }

    private fun encodeFields(fields: List<String>): String =
        fields.joinToString("|") { URLEncoder.encode(it, StandardCharsets.UTF_8.name()) }

    private fun decodeFields(encoded: String): List<String> =
        encoded.split('|').map { URLDecoder.decode(it, StandardCharsets.UTF_8.name()) }

    private fun WidgetConfigurationUiState.toConfiguration(): WidgetConfiguration =
        WidgetConfiguration(
            appWidgetId = requireNotNull(appWidgetId),
            kind = requireNotNull(kind),
            currency = currency,
            hideTotal = hideTotal,
            items = if (kind == WidgetKind.ASSET_PRICE) items.map(WidgetConfigurationItemDraft::item) else emptyList(),
            revision = 0,
            refreshIntervalMinutes = if (isCustomRefreshInterval) {
                requireNotNull(parseRefreshIntervalMinutes(customRefreshIntervalText))
            } else {
                refreshIntervalMinutes
            },
        )

    private companion object {
        val REFRESH_INTERVAL_PRESETS = setOf(5, 15, 60)
        const val KEY_REFRESH_INTERVAL_MINUTES = "widget_configuration.refresh_interval_minutes"
        const val KEY_IS_CUSTOM_REFRESH_INTERVAL = "widget_configuration.is_custom_refresh_interval"
        const val KEY_CUSTOM_REFRESH_INTERVAL_TEXT = "widget_configuration.custom_refresh_interval_text"
        const val KEY_WIDGET_ID = "widget_configuration.widget_id"
        const val KEY_KIND = "widget_configuration.kind"
        const val KEY_INITIALIZED = "widget_configuration.initialized"
        const val KEY_CURRENCY = "widget_configuration.currency"
        const val KEY_HIDE_TOTAL = "widget_configuration.hide_total"
        const val KEY_ASSET_TYPE = "widget_configuration.asset_type"
        const val KEY_ASSET_EDITOR_OPEN = "widget_configuration.asset_editor.open"
        const val KEY_PROVIDER = "widget_configuration.provider"
        const val KEY_QUERY = "widget_configuration.query"
        const val KEY_PROVIDER_SYMBOL = "widget_configuration.provider_symbol"
        const val KEY_MARKET_PROVIDER = "widget_configuration.market.provider"
        const val KEY_MARKET_PROVIDER_SYMBOL = "widget_configuration.market.provider_symbol"
        const val KEY_MARKET_DISPLAY_NAME = "widget_configuration.market.display_name"
        const val KEY_MARKET_SYMBOL = "widget_configuration.market.symbol"
        const val KEY_MARKET_ASSET_TYPE = "widget_configuration.market.asset_type"
        const val KEY_MARKET_VALIDATED = "widget_configuration.market_validated"
        const val KEY_SELECTED_PROVIDERS = "widget_configuration.selected.providers"
        const val KEY_SELECTED_SYMBOLS = "widget_configuration.selected.symbols"
        const val KEY_SELECTED_NAMES = "widget_configuration.selected.names"
        const val KEY_SELECTED_ASSET_SYMBOLS = "widget_configuration.selected.asset_symbols"
        const val KEY_SELECTED_TYPES = "widget_configuration.selected.asset_types"
        const val KEY_ITEMS = "widget_configuration.items"
        const val KEY_NEXT_DRAFT_ID = "widget_configuration.next_draft_id"
        const val KEY_FORMULA_EDITOR_OPEN = "widget_configuration.formula_editor.open"
        const val KEY_FORMULA_EDITOR_INDEX = "widget_configuration.formula_editor.index"
        const val KEY_FORMULA_EDITOR_DRAFT_ID = "widget_configuration.formula_editor.draft_id"
        const val KEY_FORMULA_EDITOR_ID = "widget_configuration.formula_editor.id"
        const val KEY_FORMULA_EDITOR_NAME = "widget_configuration.formula_editor.name"
        const val KEY_FORMULA_EDITOR_EXPRESSION = "widget_configuration.formula_editor.expression"
        const val KEY_FORMULA_EDITOR_OPERANDS = "widget_configuration.formula_editor.operands"
        const val KEY_FORMULA_EDITOR_CURSOR = "widget_configuration.formula_editor.cursor"
        const val KEY_FORMULA_EDITOR_ASSET_TYPE = "widget_configuration.formula_editor.asset_type"
        const val KEY_FORMULA_EDITOR_LIMIT = "widget_configuration.formula_editor.limit"
        const val KEY_FORMULA_EDITOR_REQUEST_ID = "widget_configuration.formula_editor.request_id"
        const val KEY_LOAD_ERROR = "widget_configuration.load_error"
    }
}

internal fun resolveWidgetKind(
    appPackage: String,
    providerPackage: String,
    providerClass: String,
): WidgetKind? {
    if (providerPackage != appPackage) return null
    return when (providerClass) {
        "$appPackage.presentation.widget.PortfolioWidgetReceiver" -> WidgetKind.PORTFOLIO
        "$appPackage.presentation.widget.AssetPriceWidgetReceiver" -> WidgetKind.ASSET_PRICE
        else -> null
    }
}
