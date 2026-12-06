package com.example.folio.presentation.widget

import com.example.folio.data.widget.FormulaEvaluation
import com.example.folio.data.widget.FormulaParseResult
import com.example.folio.data.widget.MarketKey
import com.example.folio.data.widget.MarketSelection
import com.example.folio.data.widget.WidgetQuote
import com.example.folio.data.widget.WatchItem
import com.example.folio.data.widget.evaluateMarketFormula
import com.example.folio.data.widget.parseMarketFormula
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.time.Instant
import java.util.Locale
import com.example.folio.util.withEnglishDigits

internal enum class MarketFormulaStatus {
    INVALID_FORMULA,
    WAITING_FOR_PRICES,
    PRICE_UNAVAILABLE,
    DIVISION_BY_ZERO,
    STALE,
    REFRESH_FAILED,
}

internal data class MarketFormulaInputPresentation(
    val selection: MarketSelection,
    val quote: WidgetQuote?,
    val presentation: AssetPriceWidgetPresentation,
)

internal data class MarketFormulaPresentation(
    val value: BigDecimal?,
    val quoteAt: Instant?,
    val status: MarketFormulaStatus?,
    val inputs: List<MarketFormulaInputPresentation>,
)

/** Builds a widget/editor presentation while keeping each input's quote and currency visible. */
internal fun presentMarketFormula(
    item: WatchItem.Formula,
    quotes: Map<MarketKey, WidgetQuote>,
    now: Instant,
): MarketFormulaPresentation {
    val inputs = item.operands.distinctBy { it.key }.map { selection ->
        val quote = quotes[selection.key]?.takeIf { it.key == selection.key }
        MarketFormulaInputPresentation(
            selection = selection,
            quote = quote,
            presentation = presentAssetPriceQuote(quote, isUpdating = false, now = now),
        )
    }

    val parsed = parseMarketFormula(item.expression, item.operands)
    if (parsed !is FormulaParseResult.Parsed) {
        return MarketFormulaPresentation(
            value = null,
            quoteAt = null,
            status = MarketFormulaStatus.INVALID_FORMULA,
            inputs = inputs,
        )
    }

    val missingInputs = inputs.filter { it.presentation.price == null }
    if (missingInputs.isNotEmpty()) {
        val attemptedMissingInput = missingInputs.any { input ->
            input.quote?.lastAttemptAt != null
        }
        return MarketFormulaPresentation(
            value = null,
            quoteAt = null,
            status = if (attemptedMissingInput) {
                MarketFormulaStatus.PRICE_UNAVAILABLE
            } else {
                MarketFormulaStatus.WAITING_FOR_PRICES
            },
            inputs = inputs,
        )
    }

    val prices = inputs.associate { input ->
        input.selection.key to requireNotNull(input.presentation.price)
    }
    return when (val evaluation = evaluateMarketFormula(parsed.formula, prices)) {
        is FormulaEvaluation.MissingPrices -> MarketFormulaPresentation(
            value = null,
            quoteAt = null,
            status = MarketFormulaStatus.WAITING_FOR_PRICES,
            inputs = inputs,
        )

        is FormulaEvaluation.DivisionByZero -> MarketFormulaPresentation(
            value = null,
            quoteAt = null,
            status = MarketFormulaStatus.DIVISION_BY_ZERO,
            inputs = inputs,
        )

        is FormulaEvaluation.Value -> {
            val quoteAt = inputs.mapNotNull { it.presentation.quoteAt }.minOrNull()
            val status = when {
                inputs.any { it.presentation.refreshFailed } -> MarketFormulaStatus.REFRESH_FAILED
                inputs.any { it.presentation.freshness == AssetPriceQuoteFreshness.STALE } ->
                    MarketFormulaStatus.STALE
                else -> null
            }
            MarketFormulaPresentation(
                value = evaluation.value,
                quoteAt = quoteAt,
                status = status,
                inputs = inputs,
            )
        }
    }
}

/** Formats a derived value to at most eight significant digits in the requested locale. */
internal fun formatMarketFormulaValue(value: BigDecimal, locale: Locale): String {
    val displayLocale = locale.withEnglishDigits()
    val rounded = value.round(MARKET_FORMULA_DISPLAY_CONTEXT).stripTrailingZeros()
    if (rounded.signum() == 0) return NumberFormat.getNumberInstance(displayLocale).format(BigDecimal.ZERO)

    val magnitude = rounded.abs()
    if (magnitude < SCIENTIFIC_LOWER_BOUND || magnitude >= SCIENTIFIC_UPPER_BOUND) {
        return DecimalFormat("0.#######E0", DecimalFormatSymbols.getInstance(displayLocale)).apply {
            roundingMode = RoundingMode.HALF_UP
            isGroupingUsed = false
            minimumIntegerDigits = 1
            maximumIntegerDigits = 1
            minimumFractionDigits = 0
            maximumFractionDigits = 7
        }.format(rounded)
    }

    val formatter = NumberFormat.getNumberInstance(displayLocale).apply {
        maximumFractionDigits = rounded.scale().coerceAtLeast(0)
        minimumFractionDigits = 0
        roundingMode = RoundingMode.HALF_UP
    }
    return formatter.format(rounded)
}

private val MARKET_FORMULA_DISPLAY_CONTEXT = MathContext(8, RoundingMode.HALF_UP)
private val SCIENTIFIC_LOWER_BOUND = BigDecimal("0.000001")
private val SCIENTIFIC_UPPER_BOUND = BigDecimal("1000000000")
