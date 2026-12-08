package com.example.folio.presentation.widget

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Notifications
import com.example.folio.PortfolioCodes
import com.example.folio.R
import com.example.folio.data.widget.MarketSelection
import com.example.folio.data.widget.WatchItem
import com.example.folio.data.widget.WidgetConfiguration
import com.example.folio.data.widget.WidgetKind
import com.example.folio.presentation.components.MarketInstrumentPicker
import com.example.folio.presentation.design.FolioButtonRow
import com.example.folio.presentation.design.FolioCard
import com.example.folio.presentation.design.FolioSegmentedSelector
import com.example.folio.presentation.design.FolioIconAction
import com.example.folio.presentation.design.FolioIconSize
import com.example.folio.presentation.design.FolioListRow
import com.example.folio.presentation.design.FolioMinimumTouchTarget
import com.example.folio.presentation.design.FolioMessageKind
import com.example.folio.presentation.design.FolioPage
import com.example.folio.presentation.design.FolioTopBar
import com.example.folio.presentation.design.FolioPrimaryButton
import com.example.folio.presentation.design.FolioSecondaryButton
import com.example.folio.presentation.design.FolioSelector
import com.example.folio.presentation.design.FolioStateMessage
import com.example.folio.presentation.design.FolioSpacing
import com.example.folio.presentation.design.FolioWindowTokens
import com.example.folio.presentation.design.FolioShapeTokens
import com.example.folio.presentation.design.isolateFinancialText
import kotlin.math.roundToInt

@Composable
internal fun WidgetConfigurationScreen(
    state: WidgetConfigurationUiState,
    onCurrencyChanged: (String) -> Unit,
    onHideTotalChanged: (Boolean) -> Unit,
    onRefreshIntervalSelectionChanged: (Int?) -> Unit,
    onCustomRefreshIntervalChanged: (String) -> Unit,
    onAssetTypeChanged: (String) -> Unit,
    onProviderChanged: (String) -> Unit,
    onQueryChanged: (String) -> Unit,
    onProviderSymbolChanged: (String) -> Unit,
    onMarketSelectionChanged: (MarketSelection?) -> Unit,
    onAddMarket: () -> Unit,
    onOpenAssetEditor: () -> Unit,
    onCancelAssetEditor: () -> Unit,
    onMoveItem: (Int, Int) -> Unit,
    onRemoveItem: (Long) -> Unit,
    onSetItemActive: (Long, Boolean) -> Unit,
    onOpenSavedItemAlerts: (MarketWatchAlertRequest) -> Unit,
    onOpenFormulaEditor: (Int?) -> Unit,
    onFormulaNameChanged: (String) -> Unit,
    onFormulaAssetTypeChanged: (String) -> Unit,
    onFormulaExpressionChanged: (String, Int) -> Unit,
    onInsertFormulaText: (String) -> Unit,
    onInsertFormulaMarket: (MarketSelection) -> Unit,
    onRemoveFormulaOperand: (Int) -> Unit,
    onApplyFormulaDraft: () -> Unit,
    onCancelFormulaEdit: () -> Unit,
    onRefreshFormulaPreview: () -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    val editingFormula = state.formulaDraft != null
    val addingAsset = state.assetEditorOpen
    val title = when {
        editingFormula -> stringResource(R.string.widget_formula_editor_title)
        addingAsset -> stringResource(R.string.widget_add_asset)
        state.kind == WidgetKind.PORTFOLIO -> stringResource(R.string.widget_configure_portfolio_title)
        state.kind == WidgetKind.ASSET_PRICE -> stringResource(R.string.widget_market_watch_title)
        else -> stringResource(R.string.widget_config_loading)
    }
    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        FolioTopBar(
            title = title,
            onBack = when {
                editingFormula -> onCancelFormulaEdit
                addingAsset -> onCancelAssetEditor
                else -> onCancel
            },
            backDescription = stringResource(
                when {
                    editingFormula -> R.string.widget_formula_cancel
                    addingAsset -> R.string.cancel
                    else -> R.string.back
                },
            ),
        )
        if (!state.isLoading && !state.loadError && state.kind == WidgetKind.ASSET_PRICE &&
            !editingFormula && !addingAsset
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = FolioWindowTokens.Content.formMaxWidth)
                    .fillMaxWidth()
                    .align(Alignment.CenterHorizontally)
                    .padding(horizontal = FolioSpacing.large, vertical = FolioSpacing.small),
                verticalArrangement = Arrangement.spacedBy(FolioSpacing.small),
            ) {
                FolioCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = FolioSpacing.medium,
                ) {
                    PriceOptions(
                        state = state,
                        onMoveItem = onMoveItem,
                        onRemoveItem = onRemoveItem,
                        onSetItemActive = onSetItemActive,
                        onOpenSavedItemAlerts = onOpenSavedItemAlerts,
                        onOpenFormulaEditor = onOpenFormulaEditor,
                        onOpenAssetEditor = onOpenAssetEditor,
                        bounded = true,
                    )
                }
                FolioCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = FolioSpacing.medium,
                ) {
                    RefreshIntervalOptions(
                        state = state,
                        onSelectionChanged = onRefreshIntervalSelectionChanged,
                        onCustomIntervalChanged = onCustomRefreshIntervalChanged,
                    )
                }
            }
        } else FolioPage(
            title = title,
            modifier = Modifier.weight(1f),
            showHeading = false,
            contentTopSpacing = FolioSpacing.small,
            contentMaxWidth = FolioWindowTokens.Content.formMaxWidth,
        ) {

        when {
            state.isLoading -> FolioStateMessage(
                message = stringResource(R.string.widget_config_loading),
                kind = FolioMessageKind.Loading,
                modifier = Modifier.fillMaxWidth(),
            )

            state.loadError -> FolioStateMessage(
                message = stringResource(R.string.widget_config_load_error),
                kind = FolioMessageKind.Error,
                modifier = Modifier.fillMaxWidth(),
            )

            state.formulaDraft != null -> FolioCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = FolioSpacing.medium,
            ) {
                MarketFormulaEditor(
                    draft = state.formulaDraft,
                    onNameChanged = onFormulaNameChanged,
                    onExpressionChanged = onFormulaExpressionChanged,
                    onInsertText = onInsertFormulaText,
                    onInsertMarket = onInsertFormulaMarket,
                    onAssetTypeChanged = onFormulaAssetTypeChanged,
                    onRemoveOperand = onRemoveFormulaOperand,
                    onRefreshPreview = onRefreshFormulaPreview,
                )
            }

            state.assetEditorOpen -> FolioCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = FolioSpacing.medium,
            ) {
                AssetOptions(
                    state = state,
                    onAssetTypeChanged = onAssetTypeChanged,
                    onProviderChanged = onProviderChanged,
                    onQueryChanged = onQueryChanged,
                    onProviderSymbolChanged = onProviderSymbolChanged,
                    onMarketSelectionChanged = onMarketSelectionChanged,
                )
            }

            state.kind == WidgetKind.PORTFOLIO -> FolioCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = FolioSpacing.medium,
            ) {
                PortfolioOptions(
                    state = state,
                    onCurrencyChanged = onCurrencyChanged,
                    onHideTotalChanged = onHideTotalChanged,
                )
            }

            state.kind == WidgetKind.ASSET_PRICE -> FolioCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = FolioSpacing.medium,
            ) {
                PriceOptions(
                    state = state,
                    onMoveItem = onMoveItem,
                    onRemoveItem = onRemoveItem,
                    onSetItemActive = onSetItemActive,
                    onOpenSavedItemAlerts = onOpenSavedItemAlerts,
                    onOpenFormulaEditor = onOpenFormulaEditor,
                    onOpenAssetEditor = onOpenAssetEditor,
                )
            }
        }

            if (!state.isLoading && !state.loadError && state.kind != null &&
                state.formulaDraft == null && !state.assetEditorOpen
            ) {
                FolioCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = FolioSpacing.medium,
                ) {
                    RefreshIntervalOptions(
                        state = state,
                        onSelectionChanged = onRefreshIntervalSelectionChanged,
                        onCustomIntervalChanged = onCustomRefreshIntervalChanged,
                    )
                }
            }
        }
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = FolioWindowTokens.Content.formMaxWidth)
                    .fillMaxWidth()
                    .padding(horizontal = FolioSpacing.large)
                    .padding(bottom = FolioSpacing.large),
                verticalArrangement = Arrangement.spacedBy(FolioSpacing.extraSmall),
            ) {
                if (state.saveError) {
                FolioStateMessage(
                    message = stringResource(R.string.widget_config_save_error),
                    kind = FolioMessageKind.Error,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            when {
                editingFormula -> {
                    FolioButtonRow {
                        FolioPrimaryButton(
                            text = stringResource(R.string.widget_formula_done),
                            onClick = onApplyFormulaDraft,
                            enabled = state.canApplyFormula && !state.isSaving,
                            modifier = Modifier.weight(1f),
                        )
                        FolioSecondaryButton(
                            text = stringResource(R.string.widget_formula_cancel),
                            onClick = onCancelFormulaEdit,
                            enabled = !state.isSaving,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                addingAsset -> {
                    FolioButtonRow {
                        FolioPrimaryButton(
                            text = stringResource(R.string.widget_add_selected_asset),
                            onClick = onAddMarket,
                            enabled = state.canAddMarket && !state.isSaving,
                            modifier = Modifier.weight(1f),
                        )
                        FolioSecondaryButton(
                            text = stringResource(R.string.cancel),
                            onClick = onCancelAssetEditor,
                            enabled = !state.isSaving,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                else -> {
                    FolioButtonRow {
                        FolioPrimaryButton(
                            text = stringResource(R.string.save),
                            onClick = onSave,
                            enabled = state.canSave,
                            modifier = Modifier.weight(1f),
                        )
                        FolioSecondaryButton(
                            text = stringResource(R.string.cancel),
                            onClick = onCancel,
                            enabled = !state.isSaving,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            }
        }
    }
}

private const val DEFAULT_CUSTOM_INTERVAL_VALUE = 15
private const val MAX_CUSTOM_INTERVAL_MINUTES = 59
private const val MAX_CUSTOM_INTERVAL_HOURS = 24

@Composable
private fun RefreshIntervalOptions(
    state: WidgetConfigurationUiState,
    onSelectionChanged: (Int?) -> Unit,
    onCustomIntervalChanged: (String) -> Unit,
) {
    var customIntervalDialogOpen by rememberSaveable { mutableStateOf(value = false) }
    var customIntervalValue by rememberSaveable { mutableIntStateOf(DEFAULT_CUSTOM_INTERVAL_VALUE) }
    var customIntervalUsesHours by rememberSaveable { mutableStateOf(value = false) }

    fun openCustomIntervalDialog() {
        val currentMinutes = state.refreshIntervalMinutes
            .takeIf { state.isCustomRefreshInterval }
            ?: DEFAULT_CUSTOM_INTERVAL_VALUE
        when {
            currentMinutes in 1..MAX_CUSTOM_INTERVAL_MINUTES -> {
                customIntervalValue = currentMinutes
                customIntervalUsesHours = false
            }

            currentMinutes % 60 == 0 &&
                currentMinutes / 60 in 1..MAX_CUSTOM_INTERVAL_HOURS -> {
                customIntervalValue = currentMinutes / 60
                customIntervalUsesHours = true
            }

            else -> {
                customIntervalValue = DEFAULT_CUSTOM_INTERVAL_VALUE
                customIntervalUsesHours = false
            }
        }
        customIntervalDialogOpen = true
    }

    val maximumCustomIntervalValue = if (customIntervalUsesHours) {
        MAX_CUSTOM_INTERVAL_HOURS
    } else {
        MAX_CUSTOM_INTERVAL_MINUTES
    }

    Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.small)) {
        FolioSegmentedSelector(
            options = listOf(5, 15, 60, null),
            selected = if (state.isCustomRefreshInterval) null else state.refreshIntervalMinutes,
            onSelected = { minutes ->
                if (minutes == null) {
                    openCustomIntervalDialog()
                } else {
                    onSelectionChanged(minutes)
                }
            },
            label = stringResource(R.string.widget_refresh_interval_label),
            optionLabel = { minutes ->
                when (minutes) {
                    5 -> stringResource(R.string.widget_refresh_interval_5_minutes)
                    15 -> stringResource(R.string.widget_refresh_interval_15_minutes)
                    60 -> stringResource(R.string.widget_refresh_interval_1_hour)
                    else -> stringResource(R.string.widget_refresh_interval_custom)
                }
            },
        )
        Text(
            text = stringResource(R.string.widget_refresh_interval_shared_help),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (customIntervalDialogOpen) {
        AlertDialog(
            onDismissRequest = { customIntervalDialogOpen = false },
            title = { Text(stringResource(R.string.widget_refresh_interval_custom_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.small)) {
                    Text(
                        text = customIntervalValue.toString(),
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.displaySmall,
                    )
                    Slider(
                        value = customIntervalValue.toFloat(),
                        onValueChange = { customIntervalValue = it.roundToInt() },
                        valueRange = 1f..maximumCustomIntervalValue.toFloat(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FolioSegmentedSelector(
                        options = listOf(false, true),
                        selected = customIntervalUsesHours,
                        onSelected = { useHours ->
                            customIntervalUsesHours = useHours
                            customIntervalValue = customIntervalValue.coerceAtMost(
                                if (useHours) MAX_CUSTOM_INTERVAL_HOURS else MAX_CUSTOM_INTERVAL_MINUTES,
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                        optionLabel = { useHours ->
                            stringResource(
                                if (useHours) {
                                    R.string.widget_refresh_interval_custom_hours
                                } else {
                                    R.string.widget_refresh_interval_custom_minutes
                                },
                            )
                        },
                    )
                }
            },
            confirmButton = {
                FolioPrimaryButton(
                    text = stringResource(R.string.widget_refresh_interval_custom_confirm),
                    onClick = {
                        val multiplier = if (customIntervalUsesHours) 60 else 1
                        onCustomIntervalChanged((customIntervalValue * multiplier).toString())
                        customIntervalDialogOpen = false
                    },
                )
            },
            dismissButton = {
                TextButton(onClick = { customIntervalDialogOpen = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun PortfolioOptions(
    state: WidgetConfigurationUiState,
    onCurrencyChanged: (String) -> Unit,
    onHideTotalChanged: (Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.small)) {
        FolioSegmentedSelector(
            options = listOf(PortfolioCodes.IRT, PortfolioCodes.USD),
            selected = state.currency,
            onSelected = onCurrencyChanged,
            label = stringResource(R.string.widget_currency_label),
            optionLabel = { currency ->
                when (currency) {
                    PortfolioCodes.IRT -> stringResource(R.string.widget_currency_irt)
                    else -> stringResource(R.string.widget_currency_usd)
                }
            },
        )

        FolioListRow(
            modifier = Modifier.fillMaxWidth(),
            content = {
                Text(
                    text = stringResource(R.string.widget_hide_total),
                    style = MaterialTheme.typography.bodyLarge,
                )
            },
            trailing = {
                Switch(
                    checked = state.hideTotal,
                    onCheckedChange = onHideTotalChanged,
                )
            },
        )
    }
}

@Composable
private fun PriceOptions(
    state: WidgetConfigurationUiState,
    onMoveItem: (Int, Int) -> Unit,
    onRemoveItem: (Long) -> Unit,
    onSetItemActive: (Long, Boolean) -> Unit,
    onOpenSavedItemAlerts: (MarketWatchAlertRequest) -> Unit,
    onOpenFormulaEditor: (Int?) -> Unit,
    onOpenAssetEditor: () -> Unit,
    bounded: Boolean = false,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(FolioSpacing.small),
    ) {
        Text(
            text = stringResource(R.string.widget_formula_items),
            style = MaterialTheme.typography.titleSmall,
        )
        if (state.items.isEmpty()) {
            FolioStateMessage(
                message = stringResource(R.string.widget_market_required),
                kind = FolioMessageKind.Empty,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            Text(
                text = stringResource(R.string.widget_reorder_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            WidgetItemList(
                modifier = if (bounded) Modifier.weight(1f, fill = false) else Modifier,
                bounded = bounded,
                items = state.items,
                savedConfiguration = state.savedConfiguration,
                alertTargetIdentities = state.alertTargetIdentities,
                onMove = onMoveItem,
                onRemove = onRemoveItem,
                onSetActive = onSetItemActive,
                onOpenSavedItemAlerts = onOpenSavedItemAlerts,
                onEditFormula = onOpenFormulaEditor,
            )
        }
        FolioButtonRow {
            FolioSecondaryButton(
                text = stringResource(R.string.widget_formula_add),
                onClick = { onOpenFormulaEditor(null) },
                modifier = Modifier.weight(1f),
            )
            FolioSecondaryButton(
                text = stringResource(R.string.widget_add_asset),
                onClick = onOpenAssetEditor,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun AssetOptions(
    state: WidgetConfigurationUiState,
    onAssetTypeChanged: (String) -> Unit,
    onProviderChanged: (String) -> Unit,
    onQueryChanged: (String) -> Unit,
    onProviderSymbolChanged: (String) -> Unit,
    onMarketSelectionChanged: (MarketSelection?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.small)) {
        AssetTypeSelector(
            selected = state.assetType,
            onSelected = onAssetTypeChanged,
        )
        MarketInstrumentPicker(
            assetType = state.assetType,
            initialSelection = state.market,
            initialSelectionValidated = state.marketValidated,
            initialProvider = state.provider.takeIf(String::isNotBlank),
            initialQuery = state.query,
            initialProviderSymbol = state.providerSymbol,
            onSelectionChanged = onMarketSelectionChanged,
            onProviderChanged = onProviderChanged,
            onQueryChanged = onQueryChanged,
            onProviderSymbolChanged = onProviderSymbolChanged,
            onManualSelectionValidated = onMarketSelectionChanged,
        )
        val pending = state.market?.takeIf { state.marketValidated }
        if (pending == null) {
            FolioStateMessage(
                message = stringResource(R.string.widget_market_add_prompt),
                kind = FolioMessageKind.Info,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            val alreadyAdded = state.marketDuplicate
            val pendingMessage = if (alreadyAdded) {
                stringResource(R.string.widget_market_duplicate, pending.displayName)
            } else {
                stringResource(
                    R.string.widget_market_selected,
                    isolateFinancialText(pending.symbol),
                    pending.displayName,
                )
            }
            FolioStateMessage(
                message = pendingMessage,
                kind = if (alreadyAdded) FolioMessageKind.Info else FolioMessageKind.Empty,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private const val MAX_VISIBLE_WIDGET_ITEMS = 5
private val MAX_WIDGET_ITEM_LIST_HEIGHT =
    FolioMinimumTouchTarget * MAX_VISIBLE_WIDGET_ITEMS.toFloat() +
        FolioSpacing.extraSmall * (MAX_VISIBLE_WIDGET_ITEMS * 2).toFloat() +
        FolioSpacing.small * (MAX_VISIBLE_WIDGET_ITEMS - 1).toFloat()

@Composable
private fun WidgetItemList(
    modifier: Modifier = Modifier,
    bounded: Boolean = false,
    items: List<WidgetConfigurationItemDraft>,
    savedConfiguration: WidgetConfiguration?,
    alertTargetIdentities: Set<String>,
    onMove: (Int, Int) -> Unit,
    onRemove: (Long) -> Unit,
    onSetActive: (Long, Boolean) -> Unit,
    onOpenSavedItemAlerts: (MarketWatchAlertRequest) -> Unit,
    onEditFormula: (Int?) -> Unit,
) {
    val listState = rememberLazyListState()
    var draggedId by remember { mutableStateOf<Long?>(null) }
    var draggedCenterY by remember { mutableFloatStateOf(0f) }
    val currentItems by rememberUpdatedState(items)
    val currentOnMove by rememberUpdatedState(onMove)
    val scrollbarTrackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
    val scrollbarThumbColor = MaterialTheme.colorScheme.primary
    val canScroll = listState.canScrollBackward || listState.canScrollForward
    val itemsRemaining by remember(listState) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val lastFullyVisibleItem = layoutInfo.visibleItemsInfo.lastOrNull { item ->
                item.offset + item.size <= layoutInfo.viewportEndOffset
            }
            if (layoutInfo.totalItemsCount == 0) {
                0
            } else if (lastFullyVisibleItem == null) {
                layoutInfo.totalItemsCount
            } else {
                (layoutInfo.totalItemsCount - lastFullyVisibleItem.index - 1).coerceAtLeast(0)
            }
        }
    }

    Column(modifier = modifier) {
    LazyColumn(
        state = listState,
        modifier = (if (bounded) Modifier.weight(1f, fill = false) else Modifier)
            .fillMaxWidth()
            .heightIn(max = MAX_WIDGET_ITEM_LIST_HEIGHT)
            .drawWithContent {
                drawContent()

                val layoutInfo = listState.layoutInfo
                val visibleItems = layoutInfo.visibleItemsInfo
                if (
                    visibleItems.isNotEmpty() &&
                    (listState.canScrollBackward || listState.canScrollForward) &&
                    size.height > 0f
                ) {
                    val itemSpacing = FolioSpacing.small.toPx()
                    val averageItemExtent = visibleItems.sumOf { it.size }.toFloat() /
                        visibleItems.size + itemSpacing
                    val contentHeight = (averageItemExtent * layoutInfo.totalItemsCount - itemSpacing)
                        .coerceAtLeast(size.height + 1f)
                    val minimumThumbHeight = 24.dp.toPx().coerceAtMost(size.height)
                    val thumbHeight = (size.height * size.height / contentHeight)
                        .coerceIn(minimumThumbHeight, size.height)
                    val scrollRange = (contentHeight - size.height).coerceAtLeast(1f)
                    val firstVisibleItem = visibleItems.first()
                    val estimatedScrollOffset = (
                        firstVisibleItem.index * averageItemExtent - firstVisibleItem.offset
                    ).coerceIn(0f, scrollRange)
                    val thumbTop = (size.height - thumbHeight) *
                        (estimatedScrollOffset / scrollRange)
                    val strokeWidth = 4.dp.toPx()
                    val x = if (layoutDirection == LayoutDirection.Ltr) {
                        size.width - strokeWidth
                    } else {
                        strokeWidth
                    }

                    drawLine(
                        color = scrollbarTrackColor,
                        start = Offset(x, strokeWidth / 2f),
                        end = Offset(x, size.height - strokeWidth / 2f),
                        strokeWidth = strokeWidth,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = scrollbarThumbColor,
                        start = Offset(x, thumbTop + strokeWidth / 2f),
                        end = Offset(x, thumbTop + thumbHeight - strokeWidth / 2f),
                        strokeWidth = strokeWidth,
                        cap = StrokeCap.Round,
                    )
                }
            },
        verticalArrangement = Arrangement.spacedBy(FolioSpacing.small),
    ) {
        itemsIndexed(items, key = { _, row -> row.draftId }) { index, row ->
            val providerText = when (val item = row.item) {
                is WatchItem.Market -> stringResource(providerLabel(item.selection.key.provider))
                is WatchItem.Formula -> item.operands
                    .map { it.key.provider }
                    .distinct()
                    .map { stringResource(providerLabel(it)) }
                    .joinToString(" · ")
            }
            val title = when (val item = row.item) {
                is WatchItem.Market -> marketNameWithoutProvider(item.selection, providerText)
                is WatchItem.Formula -> item.name
            }
            val switchDescription = stringResource(
                if (row.item.isActive) R.string.widget_item_deactivate else R.string.widget_item_activate,
                title,
            )
            val isFormula = row.item is WatchItem.Formula
            val alertIsEligible = isEligibleMarketWatchAlertItem(row.item)
            val alertRequest = if (alertIsEligible) {
                marketWatchAlertRequestForSavedItem(savedConfiguration, row.item)
            } else null
            val alertTargetIdentity = marketWatchAlertTargetIdentity(row.item)
            val hasPriceAlert = alertTargetIdentity != null &&
                alertTargetIdentity in alertTargetIdentities
            val alertState = stringResource(
                if (hasPriceAlert) R.string.price_alert_status_set else R.string.price_alert_status_not_set,
            )
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .zIndex(if (draggedId == row.draftId) 1f else 0f)
                    .graphicsLayer {
                        val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == row.draftId }
                        if (draggedId == row.draftId && info != null) {
                            translationY = draggedCenterY - (info.offset + info.size / 2f)
                            shadowElevation = 8.dp.toPx()
                        }
                    }
                    .pointerInput(row.draftId) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == row.draftId }?.let {
                                    draggedId = row.draftId
                                    draggedCenterY = it.offset + it.size / 2f
                                }
                            },
                            onDragEnd = { draggedId = null },
                            onDragCancel = { draggedId = null },
                            onDrag = { change, amount ->
                                change.consume()
                                if (draggedId == row.draftId) {
                                    draggedCenterY += amount.y
                                    val target = listState.layoutInfo.visibleItemsInfo.firstOrNull {
                                        draggedCenterY in it.offset.toFloat()..(it.offset + it.size).toFloat()
                                    }?.index
                                    val current = currentItems.indexOfFirst { it.draftId == row.draftId }
                                    if (target != null && current >= 0 && target != current &&
                                        currentItems.getOrNull(target)?.item?.isActive == currentItems[current].item.isActive
                                    ) {
                                        currentOnMove(current, target)
                                    }
                                }
                            },
                        )
                    },
                shape = FolioShapeTokens.medium,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.14f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                ),
            ) {
                FolioListRow(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = if (isFormula) ({ onEditFormula(index) }) else null,
                    leading = {
                        Text(
                            text = if (isFormula) "ƒx" else "•",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.titleMedium,
                        )
                    },
                    trailing = {
                        if (alertIsEligible || hasPriceAlert) {
                            FolioIconAction(
                                onClick = { alertRequest?.let(onOpenSavedItemAlerts) },
                                icon = Icons.Default.Notifications,
                                contentDescription = stringResource(R.string.price_alert_market_watch_row_action, title),
                                modifier = Modifier.semantics { stateDescription = alertState },
                                enabled = alertRequest != null,
                                tint = if (hasPriceAlert) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Switch(
                            checked = row.item.isActive,
                            onCheckedChange = { onSetActive(row.draftId, it) },
                            modifier = Modifier.semantics { contentDescription = switchDescription },
                        )
                        FolioIconAction(
                            onClick = { onRemove(row.draftId) },
                            icon = Icons.Default.Delete,
                            contentDescription = stringResource(R.string.widget_item_remove, title),
                        )
                    },
                    verticalPadding = FolioSpacing.extraSmall,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (row.item.isActive) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                    Text(
                        text = providerText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                    if (alertIsEligible && alertRequest == null) {
                        Text(
                            text = stringResource(R.string.price_alert_market_watch_save_first),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }}
    }
    if (canScroll) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            Text(
                text = pluralStringResource(
                    R.plurals.widget_items_remaining,
                    itemsRemaining,
                    itemsRemaining,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    }
}

@Composable
private fun ReorderArrowIcon(pointingUp: Boolean, enabled: Boolean) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
        alpha = if (enabled) 1f else 0.38f,
    )
    val inwardOffset = if (pointingUp) 4.dp else (-4).dp
    Canvas(modifier = Modifier.offset(x = inwardOffset).size(16.dp)) {
        val centerX = size.width / 2f
        val strokeWidth = 1.6.dp.toPx()
        val headY = if (pointingUp) size.height * 0.24f else size.height * 0.76f
        val shaftStartY = if (pointingUp) size.height * 0.76f else size.height * 0.24f
        val headBaseY = if (pointingUp) size.height * 0.48f else size.height * 0.52f
        val headLeftX = size.width * 0.22f
        val headRightX = size.width * 0.78f

        drawLine(
            color = color,
            start = Offset(centerX, shaftStartY),
            end = Offset(centerX, headY),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = Offset(headLeftX, headBaseY),
            end = Offset(centerX, headY),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = Offset(headRightX, headBaseY),
            end = Offset(centerX, headY),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round,
        )
    }
}

internal fun marketNameWithoutProvider(
    selection: MarketSelection,
    providerName: String,
): String {
    val cleanName = selection.displayName
        .replace(providerName, "", ignoreCase = true)
        .trim()
        .trim { character -> character.isWhitespace() || character in "·•-–—:" }
    return cleanName.ifBlank { selection.symbol }
}

internal fun providerLabel(provider: String): Int = when (provider) {
    PortfolioCodes.NOBITEX -> R.string.widget_asset_price_provider_nobitex
    PortfolioCodes.WALLEX -> R.string.widget_asset_price_provider_wallex
    PortfolioCodes.ABANTETHER -> R.string.widget_asset_price_provider_abantether
    PortfolioCodes.TSETMC -> R.string.widget_asset_price_provider_tsetmc
    PortfolioCodes.RAHAVARD -> R.string.widget_asset_price_provider_rahavard
    else -> R.string.widget_asset_price_provider_unknown
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReorderableMarketList(
    markets: List<MarketSelection>,
    onMove: (Int, Int) -> Unit,
    onRemove: (com.example.folio.data.widget.MarketKey) -> Unit,
) {
    val listState = rememberLazyListState()
    var draggedKey by remember { mutableStateOf<String?>(null) }
    var draggedCenterY by remember { mutableFloatStateOf(0f) }
    val currentMarkets by rememberUpdatedState(markets)
    val currentOnMove by rememberUpdatedState(onMove)

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 360.dp),
        userScrollEnabled = draggedKey == null,
    ) {
        itemsIndexed(
            items = markets,
            key = { _, selected -> marketReorderKey(selected) },
        ) { _, selected ->
            val key = marketReorderKey(selected)
            val isDragged = draggedKey == key
            FolioListRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .zIndex(if (isDragged) 1f else 0f)
                    .graphicsLayer {
                        val itemInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
                        if (isDragged && itemInfo != null) {
                            translationY = draggedCenterY - (itemInfo.offset + itemInfo.size / 2f)
                            shadowElevation = 8.dp.toPx()
                        } else {
                            translationY = 0f
                            shadowElevation = 0f
                        }
                    }
                    .pointerInput(key) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
                                if (info != null) {
                                    draggedKey = key
                                    draggedCenterY = info.offset + info.size / 2f
                                }
                            },
                            onDragEnd = { draggedKey = null },
                            onDragCancel = { draggedKey = null },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                if (draggedKey == key) {
                                    draggedCenterY += dragAmount.y
                                    val targetIndex = listState.layoutInfo.visibleItemsInfo
                                        .firstOrNull { info ->
                                            draggedCenterY >= info.offset &&
                                                draggedCenterY <= info.offset + info.size
                                        }
                                        ?.index
                                    val currentIndex = currentMarkets.indexOfFirst {
                                        marketReorderKey(it) == key
                                    }
                                    if (targetIndex != null && currentIndex >= 0 && targetIndex != currentIndex) {
                                        currentOnMove(currentIndex, targetIndex)
                                    }
                                }
                            },
                        )
                    },
                leading = {
                    val handleDescription = stringResource(
                        R.string.widget_reorder_asset,
                        selected.displayName,
                    )
                    val handleColor = MaterialTheme.colorScheme.onSurfaceVariant
                    Canvas(
                        modifier = Modifier
                            .size(FolioIconSize.large)
                            .semantics { contentDescription = handleDescription },
                    ) {
                        val radius = 1.5.dp.toPx()
                        val xLeft = size.width * 0.35f
                        val xRight = size.width * 0.65f
                        for (row in 0..2) {
                            val y = size.height * (0.25f + row * 0.25f)
                            drawCircle(
                                color = handleColor,
                                radius = radius,
                                center = Offset(xLeft, y),
                            )
                            drawCircle(
                                color = handleColor,
                                radius = radius,
                                center = Offset(xRight, y),
                            )
                        }
                    }
                },
                trailing = {
                    val removeDescription = stringResource(
                        R.string.widget_remove_asset,
                        selected.displayName,
                    )
                    FolioIconAction(
                        onClick = { onRemove(selected.key) },
                        icon = Icons.Default.Close,
                        contentDescription = removeDescription,
                    )
                },
                verticalPadding = FolioSpacing.extraSmall,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.extraSmall)) {
                    Text(
                        text = stringResource(
                            R.string.widget_market_selected,
                            isolateFinancialText(selected.symbol),
                            selected.displayName,
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        text = stringResource(
                            when (selected.key.provider) {
                                PortfolioCodes.NOBITEX -> R.string.widget_asset_price_provider_nobitex
                                PortfolioCodes.WALLEX -> R.string.widget_asset_price_provider_wallex
                                PortfolioCodes.ABANTETHER -> R.string.widget_asset_price_provider_abantether
                                PortfolioCodes.TSETMC -> R.string.widget_asset_price_provider_tsetmc
                                PortfolioCodes.RAHAVARD -> R.string.widget_asset_price_provider_rahavard
                                else -> R.string.widget_asset_price_provider_unknown
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun marketReorderKey(selection: MarketSelection): String =
    "${selection.key.provider}\u0000${selection.key.providerSymbol}"

@Composable
internal fun AssetTypeSelector(
    selected: String,
    onSelected: (String) -> Unit,
) {
    val assetTypes = listOf(
        PortfolioCodes.FIXED_INCOME,
        PortfolioCodes.USD,
        PortfolioCodes.CRYPTO,
        PortfolioCodes.IRAN_STOCK,
        PortfolioCodes.US_STOCK,
        PortfolioCodes.GOLD,
        PortfolioCodes.SILVER,
        PortfolioCodes.MANUAL,
    )
    FolioSelector(
        options = assetTypes,
        selected = selected,
        onSelected = { assetType ->
            if (assetType != selected) onSelected(assetType)
        },
        label = stringResource(R.string.widget_asset_type_label),
        optionLabel = { assetTypeLabel(it) },
    )
}

@Composable
private fun assetTypeLabel(assetType: String): String = stringResource(
    when (assetType) {
        PortfolioCodes.FIXED_INCOME -> R.string.type_fixed_income
        PortfolioCodes.USD -> R.string.type_usd
        PortfolioCodes.CRYPTO -> R.string.type_crypto
        PortfolioCodes.IRAN_STOCK -> R.string.type_iran_stock
        PortfolioCodes.US_STOCK -> R.string.type_us_stock
        PortfolioCodes.GOLD -> R.string.type_gold
        PortfolioCodes.SILVER -> R.string.type_silver
        else -> R.string.type_manual
    },
)
