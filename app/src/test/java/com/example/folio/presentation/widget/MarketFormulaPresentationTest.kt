package com.example.folio.presentation.widget

import com.example.folio.PortfolioCodes
import com.example.folio.data.widget.MarketKey
import com.example.folio.data.widget.MarketSelection
import com.example.folio.data.widget.QuoteStatus
import com.example.folio.data.widget.WidgetQuote
import com.example.folio.data.widget.WatchItem
import java.math.BigDecimal
import java.time.Instant
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarketFormulaPresentationTest {
    private val now = Instant.parse("2026-11-29T12:00:00Z")
    private val bitcoin = selection("BTC-USDT", "Bitcoin", "BTC")
    private val ethereum = selection("ETH-USDT", "Ethereum", "ETH")

    @Test
    fun computes_negative_values_and_uses_oldest_input_timestamp() {
        val older = now.minusSeconds(120)
        val newer = now.minusSeconds(30)
        val presentation = presentMarketFormula(
            formula("@1 - @2", bitcoin, ethereum),
            mapOf(
                bitcoin.key to quote(bitcoin, "10", older),
                ethereum.key to quote(ethereum, "20", newer),
            ),
            now,
        )

        assertEquals(BigDecimal("-10"), presentation.value)
        assertEquals(older, presentation.quoteAt)
        assertNull(presentation.status)
        assertEquals(2, presentation.inputs.size)
    }

    @Test
    fun zero_is_a_valid_result_and_zero_divisor_is_a_formula_error() {
        val quotes = mapOf(
            bitcoin.key to quote(bitcoin, "10", now),
            ethereum.key to quote(ethereum, "10", now),
        )

        val zero = presentMarketFormula(formula("@1 - @2", bitcoin, ethereum), quotes, now)
        val divisionByZero = presentMarketFormula(
            formula("@1 / (@2 - @2)", bitcoin, ethereum),
            quotes,
            now,
        )

        assertEquals(BigDecimal.ZERO, zero.value)
        assertNull(zero.status)
        assertEquals(MarketFormulaStatus.DIVISION_BY_ZERO, divisionByZero.status)
        assertNull(divisionByZero.value)
    }

    @Test
    fun failed_cached_input_keeps_result_and_failure_precedes_stale() {
        val failedQuote = quote(bitcoin, "10", now.minusSeconds(8 * 60 * 60)).copy(
            status = QuoteStatus.FAILED,
            lastAttemptAt = now,
            lastError = "offline",
        )
        val staleQuote = quote(ethereum, "2", now.minusSeconds(7 * 60 * 60))

        val presentation = presentMarketFormula(
            formula("@1 / @2", bitcoin, ethereum),
            mapOf(bitcoin.key to failedQuote, ethereum.key to staleQuote),
            now,
        )

        assertEquals(BigDecimal("5"), presentation.value)
        assertEquals(MarketFormulaStatus.REFRESH_FAILED, presentation.status)
        assertEquals(failedQuote.quoteAt, presentation.quoteAt)
    }

    @Test
    fun stale_usable_input_keeps_result_and_reports_stale() {
        val presentation = presentMarketFormula(
            formula("@1 + @2", bitcoin, ethereum),
            mapOf(
                bitcoin.key to quote(bitcoin, "10", now.minusSeconds(7 * 60 * 60)),
                ethereum.key to quote(ethereum, "2", now.minusSeconds(30)),
            ),
            now,
        )

        assertEquals(BigDecimal("12"), presentation.value)
        assertEquals(MarketFormulaStatus.STALE, presentation.status)
    }

    @Test
    fun attempted_missing_input_takes_priority_over_an_unattempted_input() {
        val attemptedMissing = WidgetQuote(
            key = bitcoin.key,
            price = null,
            currency = null,
            quoteAt = null,
            lastSuccessAt = null,
            lastAttemptAt = now,
            status = QuoteStatus.FAILED,
            lastError = "offline",
        )

        val waiting = presentMarketFormula(
            formula("@1 + @2", bitcoin, ethereum),
            mapOf(ethereum.key to quote(ethereum, "2", now)),
            now,
        )
        val unavailable = presentMarketFormula(
            formula("@1 + @2", bitcoin, ethereum),
            mapOf(bitcoin.key to attemptedMissing),
            now,
        )

        assertEquals(MarketFormulaStatus.WAITING_FOR_PRICES, waiting.status)
        assertEquals(MarketFormulaStatus.PRICE_UNAVAILABLE, unavailable.status)
        assertNull(unavailable.value)
    }

    @Test
    fun corrupt_formula_is_isolated_from_a_healthy_neighbor() {
        val quotes = mapOf(bitcoin.key to quote(bitcoin, "15", now))
        val invalid = presentMarketFormula(formula("@1 +", bitcoin), quotes, now)
        val healthy = presentMarketFormula(formula("@1", bitcoin), quotes, now)

        assertEquals(MarketFormulaStatus.INVALID_FORMULA, invalid.status)
        assertEquals(BigDecimal("15"), healthy.value)
        assertNull(healthy.status)
    }

    @Test
    fun formats_eight_significant_digits_and_scientific_thresholds_by_locale() {
        assertEquals("1.2345679E-7", formatMarketFormulaValue(BigDecimal("0.000000123456789"), Locale.US))
        assertEquals("1.2345679E9", formatMarketFormulaValue(BigDecimal("1234567890"), Locale.US))
        assertEquals("1.234,5", formatMarketFormulaValue(BigDecimal("1234.5"), Locale.GERMANY))
        assertEquals("0", formatMarketFormulaValue(BigDecimal.ZERO, Locale.US))
    }

    private fun formula(expression: String, vararg operands: MarketSelection) = WatchItem.Formula(
        formulaId = 0L,
        name = "Test",
        expression = expression,
        operands = operands.toList(),
    )

    private fun selection(symbol: String, name: String, shortSymbol: String) = MarketSelection(
        key = MarketKey(PortfolioCodes.NOBITEX, symbol),
        displayName = name,
        symbol = shortSymbol,
        assetType = PortfolioCodes.CRYPTO,
    )

    private fun quote(selection: MarketSelection, price: String, at: Instant) = WidgetQuote(
        key = selection.key,
        price = BigDecimal(price),
        currency = PortfolioCodes.USDT,
        quoteAt = at,
        lastSuccessAt = at,
        lastAttemptAt = at,
        status = QuoteStatus.AVAILABLE,
    )
}
