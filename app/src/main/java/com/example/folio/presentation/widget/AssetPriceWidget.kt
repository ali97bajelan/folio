package com.example.folio.presentation.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.components.Scaffold
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Box
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.example.folio.FolioApplication
import com.example.folio.MainActivity
import com.example.folio.PortfolioCodes
import com.example.folio.R
import com.example.folio.data.network.PriceRefreshWorker
import com.example.folio.data.widget.MarketKey
import com.example.folio.data.widget.MarketSelection
import com.example.folio.data.widget.WidgetConfiguration
import com.example.folio.data.widget.WidgetKind
import com.example.folio.data.widget.WidgetQuote
import com.example.folio.data.widget.WatchItem
import com.example.folio.presentation.ThemePreferences
import com.example.folio.presentation.design.FolioSpacing
import com.example.folio.presentation.design.FolioWidgetTokens
import com.example.folio.presentation.design.isolateFinancialText
import com.example.folio.util.financialNumberFormat
import com.example.folio.util.withEnglishDigits
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.util.Locale
import kotlinx.coroutines.CancellationException

private const val ASSET_PRICE_ROW_HEIGHT_DP = 72
private const val ASSET_PRICE_COMPACT_ROW_HEIGHT_DP = 88
private const val ASSET_PRICE_COMPACT_ROW_HEIGHT_MIN_WIDGET_DP = 240
private const val ASSET_PRICE_EXPANDED_ROW_MAX_HEIGHT_DP = 88
private const val ASSET_PRICE_EXPANDED_MIN_WIDTH_DP = 320
private const val ASSET_PRICE_EXPANDED_MIN_HEIGHT_DP = 220

internal data class AssetPriceViewport(
    val visibleRows: Int,
    val heightDp: Int,
)

internal fun calculateAssetPriceViewport(
    rowCount: Int,
    widgetHeightDp: Float,
    compact: Boolean,
): AssetPriceViewport {
    if (rowCount <= 0) return AssetPriceViewport(visibleRows = 0, heightDp = 0)
    val fixedHeaderHeight = if (compact) 68f else 72f
    val verticalInsets = if (compact) 8f else FolioWidgetTokens.Spacing.compactContentVertical.value
    val rowHeight = minimumAssetPriceRowHeight(widgetHeightDp, compact)
    val availableHeight = (widgetHeightDp - fixedHeaderHeight - verticalInsets)
        .coerceAtLeast(rowHeight.toFloat())
    val fittingRows = (availableHeight / rowHeight).toInt().coerceAtLeast(1)
    val visibleRows = minOf(rowCount, fittingRows)
    val visibleRowHeight = calculateAssetPriceRowHeight(
        rowCount = visibleRows,
        widgetHeightDp = widgetHeightDp,
        compact = compact,
    )
    return AssetPriceViewport(
        visibleRows = visibleRows,
        heightDp = visibleRows * visibleRowHeight,
    )
}

private fun minimumAssetPriceRowHeight(widgetHeightDp: Float, compact: Boolean): Int =
    if (compact && widgetHeightDp >= ASSET_PRICE_COMPACT_ROW_HEIGHT_MIN_WIDGET_DP.toFloat()) {
        ASSET_PRICE_COMPACT_ROW_HEIGHT_DP
    } else {
        ASSET_PRICE_ROW_HEIGHT_DP
    }

internal fun calculateAssetPriceRowHeight(
    rowCount: Int,
    widgetHeightDp: Float,
    compact: Boolean,
): Int {
    val minimumRowHeight = minimumAssetPriceRowHeight(widgetHeightDp, compact)
    if (rowCount <= 1) return minimumRowHeight
    val fixedHeaderHeight = if (compact) 68f else 72f
    val verticalInsets = if (compact) 8f else FolioWidgetTokens.Spacing.compactContentVertical.value
    val availableHeight = (widgetHeightDp - fixedHeaderHeight - verticalInsets)
        .coerceAtLeast(minimumRowHeight.toFloat())
    return (availableHeight / rowCount)
        .toInt()
        .coerceIn(minimumRowHeight, ASSET_PRICE_EXPANDED_ROW_MAX_HEIGHT_DP)
}

class AssetPriceWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as? FolioApplication
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val initialState = loadAssetPriceWidgetRenderState(app, appWidgetId)

        provideContent {
            val revision by WidgetUpdateCoordinator.observeRequestedRevision(context)
                .collectAsState(initial = 0L)
            var state by remember(appWidgetId) { mutableStateOf(initialState) }
            LaunchedEffect(revision) {
                state = loadAssetPriceWidgetRenderState(app, appWidgetId)
            }
            val localizedContext = remember(revision) { widgetLocalizedContext(context) }
            val isUpdating by PriceRefreshWorker.observeRefreshInProgress(context)
                .collectAsState(initial = false)

            AssetPriceWidgetLayout(
                context = localizedContext,
                appWidgetId = appWidgetId,
                configuration = state.data?.configuration,
                quotes = state.data?.quotes.orEmpty(),
                isUpdating = isUpdating,
                loadFailed = state.loadFailed,
            )
        }
    }
}

@Composable
internal fun AssetPriceWidgetLayout(
    context: Context,
    appWidgetId: Int,
    configuration: WidgetConfiguration?,
    quotes: Map<MarketKey, WidgetQuote>,
    isUpdating: Boolean,
    loadFailed: Boolean,
) {
    val size = LocalSize.current
    val compact = size.width < ASSET_PRICE_EXPANDED_MIN_WIDTH_DP.dp ||
        size.height < ASSET_PRICE_EXPANDED_MIN_HEIGHT_DP.dp
    val language = com.example.folio.presentation.LanguagePreferences(context).current()
    val direction = if (language == com.example.folio.presentation.AppLanguage.PERSIAN) {
        LayoutDirection.Rtl
    } else {
        LayoutDirection.Ltr
    }
    val title = when {
        size.width >= 320.dp -> context.getString(R.string.widget_market_watch_title)
        size.width >= 240.dp -> context.getString(R.string.widget_market_watch_compact_title)
        else -> ""
    }
    val now = Instant.now()
    val displayRows = buildMarketWatchDisplayRows(
        context = context,
        configuration = configuration,
        quotes = quotes,
        isUpdating = isUpdating,
        now = now,
    )
    val sharedQuoteAt = displayRows.mapNotNull { it.quoteAt }.maxOrNull()
    val sharedQuoteAge = formatAssetPriceQuoteAge(context, sharedQuoteAt, now)
    val headerSubtitle = formatAssetPriceHeaderTimestamp(context, sharedQuoteAt, now)
    val rowsWithIndividualAges = displayRows.map { row ->
        when (row) {
            is AssetPriceWidgetDisplayRow -> row.copy(
                quoteAge = row.quoteAge.takeIf { it != null && it != sharedQuoteAge },
            )
            is MarketFormulaWidgetDisplayRow -> row.copy(
                quoteAge = row.quoteAge.takeIf { it != null && it != sharedQuoteAge },
            )
        }
    }
    val configureAction = configureWidgetAction(appWidgetId)

    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        FolioWidgetTheme(theme = ThemePreferences(context).current()) {
            Scaffold(
                modifier = GlanceModifier.fillMaxSize().cornerRadius(FolioWidgetTokens.Shape.widgetCard),
                backgroundColor = GlanceTheme.colors.surface,
                horizontalPadding = FolioWidgetTokens.Spacing.contentHorizontal,
                titleBar = {
                    MarketWatchHeader(
                        context = context,
                        appWidgetId = appWidgetId,
                        title = title,
                        subtitle = headerSubtitle.takeIf { !compact },
                        compact = compact,
                    )
                },
            ) {
                AssetPriceWidgetBody(
                    context = context,
                    appWidgetId = appWidgetId,
                    configurationRevision = configuration?.revision ?: 0L,
                    hasWatchItems = configuration?.items?.any(WatchItem::isActive) == true,
                    rows = rowsWithIndividualAges,
                    loadFailed = loadFailed,
                    configureAction = configureAction,
                    compact = compact,
                    totalHeightDp = size.height.value,
                    modifier = GlanceModifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun MarketWatchHeader(
    context: Context,
    appWidgetId: Int,
    title: String,
    subtitle: String?,
    compact: Boolean,
) {
    val openDashboard = actionStartActivity<MainActivity>()
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .padding(
                    top = if (compact) FolioWidgetTokens.Spacing.headerCompactTop
                    else FolioWidgetTokens.Spacing.headerExpandedTop,
                    bottom = FolioWidgetTokens.Spacing.headerBottom,
                ),
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(modifier = GlanceModifier.width(FolioSpacing.small))
                Box(
                    modifier = GlanceModifier
                        .size(FolioWidgetTokens.Size.actionTarget)
                        .clickable(openDashboard),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Image(
                        provider = ImageProvider(R.mipmap.ic_launcher),
                        contentDescription = context.getString(R.string.nav_dashboard),
                        modifier = GlanceModifier.size(FolioWidgetTokens.Size.dashboardIcon),
                    )
                }
                Spacer(modifier = GlanceModifier.width(FolioWidgetTokens.Spacing.tiny))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(
                        text = title,
                        maxLines = 1,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurface,
                            fontSize = if (compact) FolioWidgetTokens.Type.bodyLarge else FolioWidgetTokens.Type.titleLarge,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                    subtitle?.let {
                        Text(
                            text = it,
                            maxLines = 1,
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurfaceVariant,
                                fontSize = if (compact) FolioWidgetTokens.Type.caption else FolioWidgetTokens.Type.small,
                            ),
                        )
                    }
                }
                Spacer(modifier = GlanceModifier.width(FolioSpacing.extraSmall))
                MarketWatchActionButton(
                    icon = R.drawable.widget_refresh,
                    description = context.getString(R.string.widget_asset_price_refresh),
                    action = refreshWidgetAction(appWidgetId),
                    highlighted = true,
                )
                MarketWatchActionButton(
                    icon = R.drawable.widget_configure,
                    description = context.getString(R.string.widget_asset_price_configure),
                    action = configureWidgetAction(appWidgetId),
                    highlighted = false,
                )
            }
            Spacer(modifier = GlanceModifier.height(FolioWidgetTokens.Spacing.headerDividerGap))
            Box(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .height(FolioWidgetTokens.Size.divider)
                    .background(LocalFolioWidgetSemanticColors.current.border),
            ) {}
        }
    }
}

@Composable
private fun MarketWatchActionButton(
    icon: Int,
    description: String,
    action: Action,
    highlighted: Boolean,
) {
    val semanticColors = LocalFolioWidgetSemanticColors.current
    val backgroundColor = if (highlighted) semanticColors.gainContainer else GlanceTheme.colors.surfaceVariant
    val iconColor = if (highlighted) semanticColors.gain else GlanceTheme.colors.onSurfaceVariant
    Box(
        contentAlignment = Alignment.Center,
        modifier = GlanceModifier
            .size(FolioWidgetTokens.Size.actionTarget)
            .semantics { contentDescription = description }
            .clickable(action),
    ) {
        Box(
            modifier = GlanceModifier
                .size(FolioWidgetTokens.Size.actionButton)
                .background(backgroundColor)
                .cornerRadius(FolioWidgetTokens.Shape.actionButton),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(icon),
                contentDescription = null,
                colorFilter = ColorFilter.tint(iconColor),
                modifier = GlanceModifier.size(FolioWidgetTokens.Size.actionIcon),
            )
        }
    }
}

@Composable
private fun AssetPriceWidgetBody(
    context: Context,
    appWidgetId: Int,
    configurationRevision: Long,
    hasWatchItems: Boolean,
    rows: List<MarketWatchWidgetDisplayRow>,
    loadFailed: Boolean,
    configureAction: Action,
    compact: Boolean,
    totalHeightDp: Float,
    modifier: GlanceModifier,
) {
    if (!hasWatchItems || rows.isEmpty()) {
        Column(
            modifier = modifier
                .clickable(configureAction)
                .padding(vertical = FolioSpacing.extraSmall),
        ) {
            Text(
                text = context.getString(
                    if (loadFailed) R.string.widget_asset_price_load_error
                    else R.string.widget_asset_price_setup,
                ),
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = FolioWidgetTokens.Type.titleLarge,
                    fontWeight = FontWeight.Bold,
                ),
            )
            if (!loadFailed) {
                Text(
                    text = context.getString(R.string.widget_asset_price_setup_hint),
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = FolioWidgetTokens.Type.body),
                )
            }
        }
        return
    }

    val viewport = calculateAssetPriceViewport(rows.size, totalHeightDp, compact)
    val rowHeightDp = calculateAssetPriceRowHeight(
        rowCount = viewport.visibleRows,
        widgetHeightDp = totalHeightDp,
        compact = compact,
    )
    val listHeightDp = viewport.heightDp

    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .height(listHeightDp.dp),
    ) {
        items(
            items = rows,
            itemId = MarketWatchWidgetDisplayRow::stableId,
        ) { row ->
            when (row) {
                is AssetPriceWidgetDisplayRow -> AssetPriceQuoteRow(
                    context = context,
                    displayRow = row,
                    loadFailed = loadFailed,
                    compact = compact,
                    rowHeightDp = rowHeightDp,
                    alertAction = marketWatchAlertAction(
                        MarketWatchAlertRequest(
                            appWidgetId = appWidgetId,
                            configurationRevision = configurationRevision,
                            itemKind = row.alertItemKind,
                            itemId = row.alertItemId,
                        ),
                    ),
                )
                is MarketFormulaWidgetDisplayRow -> MarketFormulaQuoteRow(
                    context = context,
                    displayRow = row,
                    compact = compact,
                    rowHeightDp = rowHeightDp,
                    alertAction = marketWatchAlertAction(
                        MarketWatchAlertRequest(
                            appWidgetId = appWidgetId,
                            configurationRevision = configurationRevision,
                            itemKind = row.alertItemKind,
                            itemId = row.alertItemId,
                        ),
                    ),
                )
            }
        }
    }
}

@Composable
private fun MarketFormulaQuoteRow(
    context: Context,
    displayRow: MarketFormulaWidgetDisplayRow,
    compact: Boolean,
    rowHeightDp: Int,
    alertAction: Action,
) {
    val presentation = displayRow.presentation
    val value = presentation.value?.let { formulaValue ->
        formatMarketFormulaValue(formulaValue, context.resources.configuration.locales[0])
    } ?: context.getString(R.string.widget_asset_price_unavailable)
    val status = presentation.status?.let { context.getString(formulaStatusString(it)) }.orEmpty()
    val cachedAge = displayRow.quoteAge?.let {
        context.getString(R.string.widget_market_watch_cached_age, it)
    }
    val compactCachedAge = formatCompactAssetPriceQuoteAge(
        context = context,
        quotedAt = displayRow.quoteAt,
        now = Instant.now(),
    )
    val secondaryText = status.takeIf(String::isNotBlank)
        ?: displayRow.quoteAge.takeIf { compactCachedAge == null }
    val compactMeta = compactCachedAge ?: secondaryText
    val accessibleDescription = listOfNotNull(
        context.getString(R.string.price_alert_market_watch_row_action, displayRow.formula.name),
        status.takeIf(String::isNotBlank),
        cachedAge,
        value,
    ).joinToString(". ")
    val semanticColors = LocalFolioWidgetSemanticColors.current

    Box(
        modifier = GlanceModifier
            .fillMaxWidth()
            .height(rowHeightDp.dp)
            .padding(bottom = FolioSpacing.extraSmall),
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .clickable(alertAction)
                    .background(GlanceTheme.colors.surfaceVariant)
                    .cornerRadius(FolioWidgetTokens.Shape.marketWatchRow)
                    .padding(
                        horizontal = if (compact) FolioSpacing.small else FolioSpacing.medium,
                        vertical = FolioSpacing.small,
                    )
                    .semantics { contentDescription = accessibleDescription },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = GlanceModifier
                        .size(
                            if (compact) FolioWidgetTokens.Size.badgeCompact
                            else FolioWidgetTokens.Size.badgeExpanded,
                        )
                        .background(GlanceTheme.colors.secondaryContainer)
                        .cornerRadius(
                            if (compact) FolioWidgetTokens.Shape.badgeCompact
                            else FolioWidgetTokens.Shape.badgeExpanded,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "∑",
                        style = TextStyle(
                            color = GlanceTheme.colors.onSecondaryContainer,
                            fontSize = if (compact) FolioWidgetTokens.Type.titleLarge
                            else FolioWidgetTokens.Type.badge,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                }
                Spacer(modifier = GlanceModifier.width(FolioSpacing.small))
                if (compact) {
                    Column(modifier = GlanceModifier.defaultWeight()) {
                        Text(
                            text = displayRow.formula.name,
                            maxLines = 1,
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurface,
                                fontSize = FolioWidgetTokens.Type.bodyLarge,
                                fontWeight = FontWeight.Medium,
                            ),
                        )
                        Spacer(modifier = GlanceModifier.height(FolioWidgetTokens.Spacing.tiny))
                        Text(
                            text = value,
                            maxLines = 1,
                            style = TextStyle(
                                color = if (presentation.value == null) GlanceTheme.colors.onSurfaceVariant
                                else GlanceTheme.colors.onSurface,
                                fontSize = FolioWidgetTokens.Type.priceCompact,
                                fontWeight = FontWeight.Bold,
                            ),
                        )
                        compactMeta?.let { text ->
                            Spacer(modifier = GlanceModifier.height(FolioWidgetTokens.Spacing.tiny))
                            if (compactCachedAge != null) {
                                MarketWatchStateBadge(text = text, highlighted = true)
                            } else {
                                Text(
                                    text = text,
                                    maxLines = 1,
                                    style = TextStyle(
                                        color = if (presentation.status == null) GlanceTheme.colors.onSurfaceVariant
                                        else semanticColors.warning,
                                        fontSize = FolioWidgetTokens.Type.small,
                                    ),
                                )
                            }
                        }
                    }
                } else {
                    Column(modifier = GlanceModifier.defaultWeight()) {
                        Text(
                            text = displayRow.formula.name,
                            maxLines = 1,
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurface,
                                fontSize = FolioWidgetTokens.Type.titleLarge,
                                fontWeight = FontWeight.Medium,
                            ),
                        )
                        if (secondaryText != null || compactCachedAge != null) {
                            Spacer(modifier = GlanceModifier.height(FolioWidgetTokens.Spacing.tiny))
                            Row(
                                modifier = GlanceModifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                secondaryText?.let { text ->
                                    Text(
                                        text = text,
                                        modifier = GlanceModifier.defaultWeight(),
                                        maxLines = 1,
                                        style = TextStyle(
                                            color = if (presentation.status == null) GlanceTheme.colors.onSurfaceVariant
                                            else semanticColors.warning,
                                            fontSize = FolioWidgetTokens.Type.small,
                                        ),
                                    )
                                }
                                compactCachedAge?.let { text ->
                                    if (secondaryText != null) {
                                        Spacer(modifier = GlanceModifier.width(FolioSpacing.small))
                                    }
                                    MarketWatchStateBadge(text = text, highlighted = true)
                                }
                            }
                        }
                    }
                    Spacer(modifier = GlanceModifier.width(FolioSpacing.small))
                    Text(
                        text = value,
                        maxLines = 1,
                        style = TextStyle(
                            color = if (presentation.value == null) GlanceTheme.colors.onSurfaceVariant
                            else GlanceTheme.colors.onSurface,
                            fontSize = FolioWidgetTokens.Type.price,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                }
            }
        }
    }
}

private fun formulaStatusString(status: MarketFormulaStatus): Int = when (status) {
    MarketFormulaStatus.INVALID_FORMULA -> R.string.widget_formula_invalid
    MarketFormulaStatus.WAITING_FOR_PRICES -> R.string.widget_formula_waiting
    MarketFormulaStatus.PRICE_UNAVAILABLE -> R.string.widget_formula_price_unavailable
    MarketFormulaStatus.DIVISION_BY_ZERO -> R.string.widget_formula_division_by_zero
    MarketFormulaStatus.STALE -> R.string.widget_formula_stale
    MarketFormulaStatus.REFRESH_FAILED -> R.string.widget_formula_refresh_failed
}

internal data class AssetPriceWidgetRow(
    val selection: MarketSelection,
    val quote: WidgetQuote?,
) {
    val stableId: Long
        get() = if (selection.selectionId > 0L) {
            selection.selectionId
        } else {
            val hash = 31L * selection.key.provider.hashCode() + selection.key.providerSymbol.hashCode()
            (hash and Long.MAX_VALUE).coerceAtLeast(1L)
        }
}

internal fun assetPriceWidgetRows(
    markets: List<MarketSelection>,
    quotes: Map<MarketKey, WidgetQuote>,
): List<AssetPriceWidgetRow> = markets.map { selection ->
    AssetPriceWidgetRow(
        selection = selection,
        quote = quotes[selection.key]?.takeIf { it.key == selection.key },
    )
}

private sealed interface MarketWatchWidgetDisplayRow {
    val stableId: Long
    val quoteAt: Instant?
    val quoteAge: String?
    val alertItemKind: MarketWatchAlertItemKind
    val alertItemId: Long
}

private data class AssetPriceWidgetDisplayRow(
    val row: AssetPriceWidgetRow,
    val presentation: AssetPriceWidgetPresentation,
    override val quoteAge: String?,
    val changeText: String?,
) : MarketWatchWidgetDisplayRow {
    override val stableId: Long get() = row.stableId
    override val quoteAt: Instant? get() = presentation.quoteAt
    override val alertItemKind: MarketWatchAlertItemKind get() = MarketWatchAlertItemKind.MARKET
    override val alertItemId: Long get() = row.selection.selectionId
}

private data class MarketFormulaWidgetDisplayRow(
    val formula: WatchItem.Formula,
    val presentation: MarketFormulaPresentation,
    override val quoteAge: String?,
) : MarketWatchWidgetDisplayRow {
    override val stableId: Long get() = -formula.formulaId - 1L
    override val quoteAt: Instant? get() = presentation.quoteAt
    override val alertItemKind: MarketWatchAlertItemKind get() = MarketWatchAlertItemKind.FORMULA
    override val alertItemId: Long get() = formula.formulaId
}

private fun buildMarketWatchDisplayRows(
    context: Context,
    configuration: WidgetConfiguration?,
    quotes: Map<MarketKey, WidgetQuote>,
    isUpdating: Boolean,
    now: Instant,
): List<MarketWatchWidgetDisplayRow> = configuration?.items.orEmpty()
    .filter(WatchItem::isActive)
    .map { item ->
    when (item) {
        is WatchItem.Market -> {
            val row = AssetPriceWidgetRow(
                selection = item.selection,
                quote = quotes[item.selection.key]?.takeIf { it.key == item.selection.key },
            )
            val presentation = presentAssetPriceQuote(row.quote, isUpdating, now)
            AssetPriceWidgetDisplayRow(
                row = row,
                presentation = presentation,
                quoteAge = formatAssetPriceQuoteAge(context, presentation.quoteAt, now),
                changeText = formatAssetPriceChange(context, presentation.changePercent),
            )
        }
        is WatchItem.Formula -> {
            val presentation = presentMarketFormula(item, quotes, now)
            MarketFormulaWidgetDisplayRow(
                formula = item,
                presentation = presentation,
                quoteAge = formatAssetPriceQuoteAge(context, presentation.quoteAt, now),
            )
        }
    }
}

@Composable
private fun AssetPriceQuoteRow(
    context: Context,
    displayRow: AssetPriceWidgetDisplayRow,
    loadFailed: Boolean,
    compact: Boolean,
    rowHeightDp: Int,
    alertAction: Action,
) {
    val selection = displayRow.row.selection
    val presentation = displayRow.presentation
    val provider = assetPriceProviderLabel(context, selection.key.provider)
    val symbol = selection.symbol.trim().ifBlank { selection.key.providerSymbol }
    val displayName = selection.displayName.trim().takeUnless {
        it.equals(symbol, ignoreCase = true) ||
            selection.key.provider.equals(PortfolioCodes.NOBITEX, ignoreCase = true)
    }
    val amount = presentation.price?.let { price ->
        formatAssetPriceAmount(
            price = price,
            currency = requireNotNull(presentation.currency),
            tomanCurrencyLabel = context.getString(R.string.widget_asset_price_currency_irt),
            locale = context.resources.configuration.locales[0] ?: Locale.getDefault(),
        )
    }
    val amountParts = amount?.let { formatted ->
        val separator = formatted.lastIndexOf(' ')
        if (separator > 0) formatted.substring(0, separator) to formatted.substring(separator + 1)
        else formatted to null
    }
    val priceValue = amountParts?.first ?: context.getString(R.string.widget_asset_price_unavailable)
    val currency = amountParts?.second
    val status = assetPriceQuoteStatus(context, presentation, loadFailed)
    val cachedAge = displayRow.quoteAge?.let {
        context.getString(R.string.widget_market_watch_cached_age, it)
    }
    val compactCachedAge = formatCompactAssetPriceQuoteAge(
        context = context,
        quotedAt = displayRow.quoteAt,
        now = Instant.now(),
    )
    val stateText = listOf(status.takeIf(String::isNotBlank), cachedAge)
        .filterNotNull()
        .joinToString(" · ")
        .ifBlank { null }
    val badgeStateText = compactCachedAge ?: status.takeIf(String::isNotBlank)
    val isWarning = loadFailed || presentation.refreshFailed || presentation.unsupported ||
        presentation.freshness == AssetPriceQuoteFreshness.STALE
    val compactMeta = if (isWarning && status.isNotBlank()) status else provider
    val wide = !compact
    val accessibilityTitle = listOfNotNull(symbol, displayName).joinToString(" · ")
    val rowDescription = listOfNotNull(
        context.getString(R.string.price_alert_market_watch_row_action, accessibilityTitle),
        provider,
        stateText,
        amount ?: context.getString(R.string.widget_asset_price_unavailable),
        displayRow.changeText,
    ).joinToString(". ")
    val cardModifier = GlanceModifier
        .fillMaxSize()
        .clickable(alertAction)
        .background(GlanceTheme.colors.surfaceVariant)
        .cornerRadius(FolioWidgetTokens.Shape.marketWatchRow)
        .padding(
            horizontal = if (compact) FolioSpacing.small else FolioSpacing.medium,
            vertical = FolioSpacing.small,
        )
        .semantics { contentDescription = rowDescription }

    Box(
        modifier = GlanceModifier
            .fillMaxWidth()
            .height(rowHeightDp.dp)
            .padding(bottom = FolioSpacing.extraSmall),
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            if (wide) {
                Row(
                    modifier = cardModifier,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MarketWatchBadge(selection = selection, compact = false)
                    Spacer(modifier = GlanceModifier.width(FolioWidgetTokens.Spacing.marketRowBadgeGap))
                    Column(modifier = GlanceModifier.defaultWeight()) {
                        MarketWatchIdentity(symbol, displayName, compact = false)
                        Spacer(modifier = GlanceModifier.height(FolioSpacing.extraSmall))
                        MarketWatchProviderState(
                            provider = provider,
                            stateText = badgeStateText,
                            highlighted = badgeStateText != null,
                        )
                    }
                    Spacer(modifier = GlanceModifier.width(FolioSpacing.small))
                    Column(horizontalAlignment = Alignment.End) {
                        MarketWatchPrice(priceValue, currency, compact = false)
                        displayRow.changeText?.let { changeText ->
                            Spacer(modifier = GlanceModifier.height(FolioSpacing.extraSmall))
                            MarketWatchChangeChip(
                                text = changeText,
                                change = presentation.changePercent,
                                compact = false,
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = cardModifier,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MarketWatchBadge(selection = selection, compact = true)
                    Spacer(modifier = GlanceModifier.width(FolioSpacing.small))
                    Column(modifier = GlanceModifier.defaultWeight()) {
                        MarketWatchIdentity(symbol, displayName, compact = true)
                        Spacer(modifier = GlanceModifier.height(FolioWidgetTokens.Spacing.tiny))
                        MarketWatchPrice(priceValue, currency, compact = true)
                        Spacer(modifier = GlanceModifier.height(FolioWidgetTokens.Spacing.tiny))
                        Row(
                            modifier = GlanceModifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = compactMeta,
                                modifier = GlanceModifier.defaultWeight(),
                                maxLines = 1,
                                style = TextStyle(
                                    color = if (isWarning) LocalFolioWidgetSemanticColors.current.warning
                                    else GlanceTheme.colors.onSurfaceVariant,
                                    fontSize = FolioWidgetTokens.Type.small,
                                ),
                            )
                            displayRow.changeText?.let { changeText ->
                                Spacer(modifier = GlanceModifier.width(FolioWidgetTokens.Spacing.stateHorizontal))
                                MarketWatchChangeChip(
                                    text = changeText,
                                    change = presentation.changePercent,
                                    compact = true,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}



@Composable
private fun MarketWatchBadge(
    selection: MarketSelection,
    compact: Boolean,
) {
    val symbol = selection.symbol.uppercase(Locale.ROOT)
    val semanticColors = LocalFolioWidgetSemanticColors.current
    val (glyph, backgroundColor, foregroundColor) = when {
        symbol.contains("BTC") -> Triple(
            "₿",
            semanticColors.warningContainer,
            semanticColors.warning,
        )
        symbol.contains("USDT") -> Triple(
            "₮",
            semanticColors.gainContainer,
            semanticColors.gain,
        )
        selection.assetType == PortfolioCodes.USD -> Triple(
            "\$",
            GlanceTheme.colors.tertiaryContainer,
            GlanceTheme.colors.onTertiaryContainer,
        )
        selection.assetType == PortfolioCodes.GOLD -> Triple(
            "✦",
            semanticColors.warningContainer,
            semanticColors.warning,
        )
        selection.assetType == PortfolioCodes.SILVER -> Triple(
            "◇",
            GlanceTheme.colors.surfaceVariant,
            GlanceTheme.colors.onSurfaceVariant,
        )
        else -> Triple(
            selection.symbol.trim().firstOrNull()?.uppercase() ?: "•",
            GlanceTheme.colors.surfaceVariant,
            GlanceTheme.colors.onSurfaceVariant,
        )
    }
    Box(
        modifier = GlanceModifier
            .size(if (compact) FolioWidgetTokens.Size.badgeCompact else FolioWidgetTokens.Size.badgeExpanded)
            .background(backgroundColor)
            .cornerRadius(if (compact) FolioWidgetTokens.Shape.badgeCompact else FolioWidgetTokens.Shape.badgeExpanded),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = glyph,
            style = TextStyle(
                color = foregroundColor,
                fontSize = if (compact) FolioWidgetTokens.Type.titleLarge else FolioWidgetTokens.Type.badge,
                fontWeight = FontWeight.Bold,
            ),
        )
    }
}

@Composable
private fun MarketWatchIdentity(
    symbol: String,
    displayName: String?,
    compact: Boolean,
) {
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = isolateFinancialText(symbol),
            maxLines = 1,
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = if (compact) FolioWidgetTokens.Type.bodyLarge else FolioWidgetTokens.Type.titleLarge,
                fontWeight = FontWeight.Medium,
            ),
        )
        displayName?.let { name ->
            Spacer(modifier = GlanceModifier.width(FolioWidgetTokens.Spacing.stateHorizontal))
            Text(
                text = name,
                modifier = GlanceModifier.defaultWeight(),
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = if (compact) FolioWidgetTokens.Type.small else FolioWidgetTokens.Type.body,
                ),
            )
        }
    }
}

@Composable
private fun MarketWatchProviderState(
    provider: String,
    stateText: String?,
    highlighted: Boolean,
) {
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = provider,
            maxLines = 1,
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = FolioWidgetTokens.Type.body,
            ),
        )
        stateText?.let { text ->
            Spacer(modifier = GlanceModifier.width(FolioSpacing.small))
            MarketWatchStateBadge(text = text, highlighted = highlighted)
        }
    }
}

@Composable
private fun MarketWatchStateBadge(
    text: String,
    highlighted: Boolean,
) {
    Box(
        modifier = GlanceModifier
            .background(
                if (highlighted) LocalFolioWidgetSemanticColors.current.warningContainer
                else GlanceTheme.colors.surface,
            )
            .cornerRadius(FolioWidgetTokens.Shape.stateChip)
            .padding(
                horizontal = FolioWidgetTokens.Spacing.tiny,
                vertical = FolioWidgetTokens.Spacing.stateVertical,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            maxLines = 1,
            style = TextStyle(
                color = if (highlighted) LocalFolioWidgetSemanticColors.current.warning
                else GlanceTheme.colors.onSurfaceVariant,
                fontSize = FolioWidgetTokens.Type.caption,
                fontWeight = FontWeight.Medium,
            ),
        )
    }
}

@Composable
private fun MarketWatchPrice(
    priceValue: String,
    currency: String?,
    compact: Boolean,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = isolateFinancialText(priceValue),
            maxLines = 1,
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = if (compact) FolioWidgetTokens.Type.priceCompact else FolioWidgetTokens.Type.price,
                fontWeight = FontWeight.Bold,
            ),
        )
        currency?.let {
            Spacer(modifier = GlanceModifier.width(FolioSpacing.extraSmall))
            Text(
                text = isolateFinancialText(it),
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = if (compact) FolioWidgetTokens.Type.caption else FolioWidgetTokens.Type.small,
                    fontWeight = FontWeight.Medium,
                ),
            )
        }
    }
}

@Composable
private fun MarketWatchChangeChip(
    text: String,
    change: java.math.BigDecimal?,
    compact: Boolean,
) {
    val amount = change ?: java.math.BigDecimal.ZERO
    val semanticColors = LocalFolioWidgetSemanticColors.current
    val foreground = when {
        amount.signum() > 0 -> semanticColors.gain
        amount.signum() < 0 -> semanticColors.loss
        else -> GlanceTheme.colors.onSurfaceVariant
    }
    val backgroundColor = when {
        amount.signum() > 0 -> semanticColors.gainContainer
        amount.signum() < 0 -> semanticColors.lossContainer
        else -> GlanceTheme.colors.surface
    }
    Box(
        modifier = GlanceModifier
            .background(backgroundColor)
            .cornerRadius(FolioWidgetTokens.Shape.changeChip)
            .padding(
                horizontal = if (compact) FolioWidgetTokens.Spacing.changeChipCompactHorizontal
                else FolioWidgetTokens.Spacing.changeChipExpandedHorizontal,
                vertical = FolioWidgetTokens.Spacing.changeChipVertical,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            maxLines = 1,
            style = TextStyle(
                color = foreground,
                fontSize = if (compact) FolioWidgetTokens.Type.small else FolioWidgetTokens.Type.body,
                fontWeight = FontWeight.Bold,
            ),
        )
    }
}

private fun formatAssetPriceChange(context: Context, change: java.math.BigDecimal?): String? {
    if (change == null) return null
    val locale = context.resources.configuration.locales[0] ?: Locale.getDefault()
    val formatter = financialNumberFormat(
        locale = locale,
        minimumFractionDigits = 2,
        maximumFractionDigits = 2,
    )
    val sign = if (change.signum() > 0) "+" else ""
    return context.getString(
        R.string.widget_asset_price_change_percent,
        "$sign${formatter.format(change)}",
    )
}

private fun assetPriceQuoteStatus(
    context: Context,
    presentation: AssetPriceWidgetPresentation,
    loadFailed: Boolean,
): String = when {
    loadFailed -> context.getString(R.string.widget_asset_price_load_error)
    presentation.unsupported -> context.getString(R.string.widget_asset_price_unsupported)
    presentation.refreshFailed && presentation.price == null ->
        context.getString(R.string.widget_asset_price_refresh_failed_unavailable)
    presentation.refreshFailed -> context.getString(R.string.widget_asset_price_refresh_failed)
    presentation.isUpdating -> context.getString(R.string.widget_asset_price_updating)
    presentation.freshness == AssetPriceQuoteFreshness.STALE ->
        context.getString(R.string.widget_asset_price_stale)
    else -> ""
}

private data class LoadedAssetPriceWidgetState(
    val configuration: WidgetConfiguration?,
    val quotes: Map<MarketKey, WidgetQuote>,
)

private data class AssetPriceWidgetRenderState(
    val data: LoadedAssetPriceWidgetState?,
    val loadFailed: Boolean,
)

private suspend fun loadAssetPriceWidgetRenderState(
    app: FolioApplication?,
    appWidgetId: Int,
): AssetPriceWidgetRenderState {
    if (app == null) return AssetPriceWidgetRenderState(data = null, loadFailed = true)
    return try {
        AssetPriceWidgetRenderState(
            data = loadAssetPriceWidgetState(app, appWidgetId),
            loadFailed = false,
        )
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Exception) {
        AssetPriceWidgetRenderState(data = null, loadFailed = true)
    }
}

private suspend fun loadAssetPriceWidgetState(
    app: FolioApplication,
    appWidgetId: Int,
): LoadedAssetPriceWidgetState {
    repeat(2) {
        val snapshot = app.widgetRepository.marketWatchSnapshot(appWidgetId)
        val loaded = snapshot?.configuration
            ?.takeIf { it.kind == WidgetKind.ASSET_PRICE }
        val latest = app.widgetRepository.configuration(appWidgetId)
            ?.takeIf { it.kind == WidgetKind.ASSET_PRICE }
        if (loaded == null && latest == null) {
            return LoadedAssetPriceWidgetState(configuration = null, quotes = emptyMap())
        }
        if (isCurrentAssetPriceConfiguration(loaded, latest)) {
            return LoadedAssetPriceWidgetState(
                configuration = loaded,
                quotes = snapshot?.quotes.orEmpty(),
            )
        }
    }

    val snapshot = app.widgetRepository.marketWatchSnapshot(appWidgetId)
    val loaded = snapshot?.configuration?.takeIf { it.kind == WidgetKind.ASSET_PRICE }
    val latest = app.widgetRepository.configuration(appWidgetId)
        ?.takeIf { it.kind == WidgetKind.ASSET_PRICE }
    return if (isCurrentAssetPriceConfiguration(loaded, latest)) {
        LoadedAssetPriceWidgetState(
            configuration = loaded,
            quotes = snapshot?.quotes.orEmpty(),
        )
    } else {
        LoadedAssetPriceWidgetState(configuration = latest, quotes = emptyMap())
    }
}

private fun assetPriceProviderLabel(context: Context, provider: String): String =
    context.getString(
        when (provider) {
            PortfolioCodes.NOBITEX -> R.string.widget_asset_price_provider_nobitex
            PortfolioCodes.WALLEX -> R.string.widget_asset_price_provider_wallex
            PortfolioCodes.ABANTETHER -> R.string.widget_asset_price_provider_abantether
            PortfolioCodes.TSETMC -> R.string.widget_asset_price_provider_tsetmc
            PortfolioCodes.RAHAVARD -> R.string.widget_asset_price_provider_rahavard
            else -> R.string.widget_asset_price_provider_unknown
        },
    )

private fun formatCompactAssetPriceQuoteAge(
    context: Context,
    quotedAt: Instant?,
    now: Instant,
): String? {
    if (quotedAt == null) return null
    val elapsed = Duration.between(quotedAt, now).coerceAtLeast(Duration.ZERO)
    if (elapsed < Duration.ofMinutes(1)) return null
    val ageLabel = when {
        elapsed < Duration.ofHours(1) -> context.getString(
            R.string.widget_market_watch_age_minutes_compact,
            elapsed.toMinutes().coerceAtLeast(1).toInt(),
        )
        elapsed < Duration.ofDays(1) -> context.getString(
            R.string.widget_market_watch_age_hours_compact,
            elapsed.toHours().toInt(),
        )
        elapsed < Duration.ofDays(3) -> context.getString(
            R.string.widget_market_watch_age_days_compact,
            elapsed.toDays().toInt(),
        )
        else -> return context.getString(R.string.widget_market_watch_cached)
    }
    return context.getString(R.string.widget_market_watch_cached_age_compact, ageLabel)
}

private fun formatAssetPriceQuoteAge(
    context: Context,
    quotedAt: Instant?,
    now: Instant,
): String? {
    if (quotedAt == null) return null
    val elapsed = Duration.between(quotedAt, now).coerceAtLeast(Duration.ZERO)
    return when {
        elapsed < Duration.ofMinutes(1) -> context.getString(R.string.last_updated_just_now)
        elapsed < Duration.ofHours(1) -> context.resources.getQuantityString(
            R.plurals.last_updated_minutes_ago,
            elapsed.toMinutes().toInt(),
            elapsed.toMinutes().toInt(),
        )
        elapsed < Duration.ofDays(1) -> context.resources.getQuantityString(
            R.plurals.last_updated_hours_ago,
            elapsed.toHours().toInt(),
            elapsed.toHours().toInt(),
        )
        elapsed < Duration.ofDays(3) -> context.resources.getQuantityString(
            R.plurals.last_updated_days_ago,
            elapsed.toDays().toInt(),
            elapsed.toDays().toInt(),
        )
        else -> assetPriceDateFormat.format(quotedAt)
    }
}

private fun formatAssetPriceHeaderTimestamp(
    context: Context,
    quotedAt: Instant?,
    now: Instant,
): String? {
    if (quotedAt == null) return null

    val zone = ZoneId.systemDefault()
    val locale = (context.resources.configuration.locales[0] ?: Locale.getDefault()).withEnglishDigits()
    val quoteTime = quotedAt.atZone(zone)
    val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", locale)
        .withDecimalStyle(DecimalStyle.of(locale))
    return if (quoteTime.toLocalDate() == now.atZone(zone).toLocalDate()) {
        context.getString(R.string.widget_market_watch_today_at, timeFormatter.format(quoteTime))
    } else {
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", locale)
            .withDecimalStyle(DecimalStyle.of(locale))
            .format(quoteTime)
    }
}

private val assetPriceDateFormat = DateTimeFormatter
    .ofPattern("yyyy-MM-dd HH:mm", Locale.US)
    .withZone(ZoneId.systemDefault())
