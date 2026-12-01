package com.example.folio.data.widget

import com.example.folio.PortfolioCodes
import java.math.BigDecimal
import java.time.Instant

const val DEFAULT_WIDGET_REFRESH_INTERVAL_MINUTES = 60
const val MIN_WIDGET_REFRESH_INTERVAL_MINUTES = 5
const val MAX_WIDGET_REFRESH_INTERVAL_MINUTES = 10_080

enum class WidgetKind {
    PORTFOLIO,
    ASSET_PRICE,
}

data class MarketKey(
    val provider: String,
    val providerSymbol: String,
)

data class MarketSelection(
    val key: MarketKey,
    val displayName: String,
    val symbol: String,
    val assetType: String,
    val selectionId: Long = 0L,
)

sealed interface WatchItem {
    val isActive: Boolean

    data class Market(
        val selection: MarketSelection,
        override val isActive: Boolean = true,
    ) : WatchItem

    data class Formula(
        val formulaId: Long,
        val name: String,
        val expression: String,
        val operands: List<MarketSelection>,
        override val isActive: Boolean = true,
    ) : WatchItem {
        init {
            require(formulaId >= 0L) { "Formula id cannot be negative." }
            require(name.isNotBlank() && name.length <= 40) {
                "Formula name must contain 1 to 40 characters."
            }
        }
    }
}

data class WidgetConfiguration(
    val appWidgetId: Int,
    val kind: WidgetKind,
    val currency: String,
    val hideTotal: Boolean,
    val items: List<WatchItem>,
    val revision: Long,
    val retainedAt: Long? = null,
    val refreshIntervalMinutes: Int = DEFAULT_WIDGET_REFRESH_INTERVAL_MINUTES,
) {
    constructor(
        appWidgetId: Int,
        kind: WidgetKind,
        currency: String,
        hideTotal: Boolean,
        market: MarketSelection?,
        revision: Long,
    ) : this(
        appWidgetId = appWidgetId,
        kind = kind,
        currency = currency,
        hideTotal = hideTotal,
        items = listOfNotNull(market?.let(WatchItem::Market)),
        revision = revision,
    )

    val markets: List<MarketSelection>
        get() = items.filterIsInstance<WatchItem.Market>().map(WatchItem.Market::selection)

    val market: MarketSelection? get() = markets.firstOrNull()

    val quoteKeys: Set<MarketKey>
        get() = buildSet {
            items.filter(WatchItem::isActive).forEach { item ->
                when (item) {
                    is WatchItem.Market -> add(item.selection.key)
                    is WatchItem.Formula -> item.operands.forEach { add(it.key) }
                }
            }
        }
}

enum class QuoteStatus {
    NEVER_LOADED,
    AVAILABLE,
    FAILED,
    UNSUPPORTED,
}

data class WidgetQuote(
    val key: MarketKey,
    val price: BigDecimal?,
    val currency: String?,
    val quoteAt: Instant?,
    val lastSuccessAt: Instant?,
    val lastAttemptAt: Instant?,
    val status: QuoteStatus,
    val lastError: String? = null,
    val previousPrice: BigDecimal? = null,
    val changePercent: BigDecimal? = null,
)

data class MarketWatchSnapshot(
    val configuration: WidgetConfiguration,
    val quotes: Map<MarketKey, WidgetQuote>,
) {
    val revision: Long get() = configuration.revision
    val keys: Set<MarketKey> get() = configuration.quoteKeys
}

data class WidgetPortfolioSnapshot(
    val total: BigDecimal?,
    val typeValues: Map<String, BigDecimal>,
    val missingCount: Int,
    val isEmpty: Boolean,
    val valuedAt: Instant?,
    val generatedAt: Instant,
)

private val supportedMarketProviders = setOf(
    PortfolioCodes.NOBITEX,
    PortfolioCodes.WALLEX,
    PortfolioCodes.ABANTETHER,
    PortfolioCodes.TSETMC,
    PortfolioCodes.RAHAVARD,
)

internal fun WidgetConfiguration.validate() {
    require(appWidgetId > 0) { "Widget id must be positive." }
    require(refreshIntervalMinutes in MIN_WIDGET_REFRESH_INTERVAL_MINUTES..MAX_WIDGET_REFRESH_INTERVAL_MINUTES) {
        "Widget refresh interval must be between 5 minutes and 7 days."
    }
    require(currency == PortfolioCodes.IRT || currency == PortfolioCodes.USD) {
        "Widget currency must be IRT or USD."
    }

    when (kind) {
        WidgetKind.PORTFOLIO -> require(items.isEmpty()) {
            "Portfolio widgets cannot contain watch items."
        }

        WidgetKind.ASSET_PRICE -> {
            require(!hideTotal) { "Asset price widgets cannot hide a portfolio total." }
            require(items.isNotEmpty()) { "Market watch widgets require at least one item." }
            val marketKeys = mutableSetOf<MarketKey>()
            items.forEach { item ->
                when (item) {
                    is WatchItem.Market -> {
                        item.selection.validate()
                        require(marketKeys.add(item.selection.key)) {
                            "A market can only appear once in the item list."
                        }
                    }

                    is WatchItem.Formula -> {
                        item.operands.forEach(MarketSelection::validate)
                        require(parseMarketFormula(item.expression, item.operands) is FormulaParseResult.Parsed) {
                            "Formula expression is invalid."
                        }
                    }
                }
            }
        }
    }
}

private fun MarketSelection.validate() {
    key.validate()
    require(displayName.isNotBlank()) { "Market display name cannot be blank." }
    require(symbol.isNotBlank()) { "Market symbol cannot be blank." }
    require(assetType.isNotBlank()) { "Market asset type cannot be blank." }
}

internal fun MarketKey.validate() {
    require(provider in supportedMarketProviders) { "Unsupported market provider: $provider" }
    require(providerSymbol.isNotBlank() && providerSymbol == providerSymbol.trim()) {
        "Provider symbol must be nonblank and trimmed."
    }
}

internal fun WidgetQuote.validate() {
    key.validate()
    when (status) {
        QuoteStatus.AVAILABLE -> {
            require(price != null && price.signum() > 0) { "Available quotes require a positive price." }
            require(!currency.isNullOrBlank() && currency == currency.trim()) {
                "Available quotes require a trimmed currency."
            }
            require(lastSuccessAt != null) { "Available quotes require a success timestamp." }
            require(lastAttemptAt != null) { "Available quotes require an attempt timestamp." }
        }

        QuoteStatus.FAILED, QuoteStatus.UNSUPPORTED ->
            require(lastAttemptAt != null) { "Failed attempts require an attempt timestamp." }

        QuoteStatus.NEVER_LOADED -> error("Never-loaded quotes cannot be persisted.")
    }
}

/**
 * Applies a quote attempt without allowing delayed responses to roll back fresher cache state.
 * A failed attempt updates status/error metadata while retaining the latest successful value.
 */
internal fun mergeWidgetQuote(previous: WidgetQuote?, incoming: WidgetQuote): WidgetQuote? {
    incoming.validate()
    require(previous == null || previous.key == incoming.key) {
        "Quotes with different market identities cannot be merged."
    }

    val previousAttempt = previous?.lastAttemptAt
    val incomingAttempt = incoming.lastAttemptAt
    if (previousAttempt != null && incomingAttempt != null && incomingAttempt.isBefore(previousAttempt)) {
        return null
    }

    if (incoming.status == QuoteStatus.AVAILABLE) {
        val incomingSuccess = requireNotNull(incoming.lastSuccessAt)
        val previousSuccess = previous?.lastSuccessAt
        if (previousSuccess != null && incomingSuccess.isBefore(previousSuccess)) return null
        return incoming.copy(
            lastError = null,
            previousPrice = incoming.previousPrice,
            changePercent = incoming.changePercent,
        )
    }

    return incoming.copy(
        price = previous?.price,
        currency = previous?.currency,
        quoteAt = previous?.quoteAt,
        lastSuccessAt = previous?.lastSuccessAt,
        lastError = incoming.lastError ?: incoming.status.name,
        previousPrice = previous?.previousPrice,
        changePercent = previous?.changePercent,
    )
}
