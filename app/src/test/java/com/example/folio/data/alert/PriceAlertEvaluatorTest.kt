package com.example.folio.data.alert

import com.example.folio.PortfolioCodes
import com.example.folio.data.widget.MarketKey
import com.example.folio.data.widget.QuoteStatus
import com.example.folio.data.widget.WidgetQuote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant

class PriceAlertEvaluatorTest {
    @Test
    fun upper_threshold_matches_equality_and_overshoot_only() {
        val target = BigDecimal("100")

        assertFalse(PriceAlertEvaluator.matches(PriceAlertCondition.AT_OR_ABOVE, BigDecimal("99"), target))
        assertTrue(PriceAlertEvaluator.matches(PriceAlertCondition.AT_OR_ABOVE, BigDecimal("100"), target))
        assertTrue(PriceAlertEvaluator.matches(PriceAlertCondition.AT_OR_ABOVE, BigDecimal("100.00"), target))
        assertTrue(PriceAlertEvaluator.matches(PriceAlertCondition.AT_OR_ABOVE, BigDecimal("101"), target))
    }

    @Test
    fun lower_threshold_matches_equality_and_undershoot_only() {
        val target = BigDecimal("100")

        assertFalse(PriceAlertEvaluator.matches(PriceAlertCondition.AT_OR_BELOW, BigDecimal("101"), target))
        assertTrue(PriceAlertEvaluator.matches(PriceAlertCondition.AT_OR_BELOW, BigDecimal("100"), target))
        assertTrue(PriceAlertEvaluator.matches(PriceAlertCondition.AT_OR_BELOW, BigDecimal("99"), target))
    }

    @Test
    fun market_observation_matches_provider_symbol_aliases_and_keeps_native_unit() {
        val target = marketTarget(providerSymbol = "BTC-USDT")
        val sampledKey = MarketKey(PortfolioCodes.NOBITEX, "BTCUSDT")
        val quoteTime = NOW.minusSeconds(30)

        val result = PriceAlertEvaluator.observe(
            target = target,
            samples = mapOf(sampledKey to quote(sampledKey, "99.50", PortfolioCodes.USDT, quoteTime)),
            now = NOW,
        )

        val ready = assertReady(result)
        assertEquals(BigDecimal("99.50"), ready.value)
        assertEquals(PortfolioCodes.USDT, ready.unit)
        assertEquals(quoteTime, ready.quoteAt)
    }

    @Test
    fun formula_observation_canonicalizes_provider_symbol_aliases_for_price_lookup() {
        val target = formulaTarget("@1 * 2", "BTC-USDT")
        val sampledKey = MarketKey(PortfolioCodes.NOBITEX, "BTCUSDT")
        val result = PriceAlertEvaluator.observe(
            target,
            mapOf(sampledKey to quote(sampledKey, "100", PortfolioCodes.USDT, NOW)),
            NOW,
        )

        val ready = assertReady(result)
        assertEquals(BigDecimal("200"), ready.value)
        assertEquals(PortfolioCodes.USDT, ready.unit)
    }

    @Test
    fun missing_or_failed_market_samples_never_use_a_cached_price() {
        val key = MarketKey(PortfolioCodes.NOBITEX, "BTCUSDT")
        val target = marketTarget()

        val missing = PriceAlertEvaluator.observe(target, emptyMap(), NOW)
        val failed = PriceAlertEvaluator.observe(
            target,
            mapOf(key to quote(key, "99", PortfolioCodes.USDT, NOW, status = QuoteStatus.FAILED)),
            NOW,
        )

        assertEquals(AlertObservationWaitReason.MISSING_SAMPLE, assertWaiting(missing).reason)
        assertEquals(AlertObservationWaitReason.QUOTE_FAILED, assertWaiting(failed).reason)
    }

    @Test
    fun missing_source_timestamp_uses_success_time_and_accepts_exact_six_hour_cutoff() {
        val key = MarketKey(PortfolioCodes.NOBITEX, "BTCUSDT")
        val cutoff = NOW.minus(Duration.ofHours(6))
        val result = PriceAlertEvaluator.observe(
            marketTarget(),
            mapOf(key to quote(key, "100", PortfolioCodes.USDT, quoteAt = null, lastSuccessAt = cutoff)),
            NOW,
        )

        assertEquals(cutoff, assertReady(result).quoteAt)
    }

    @Test
    fun market_observation_rejects_a_quote_older_than_six_hours_by_one_millisecond() {
        val key = MarketKey(PortfolioCodes.NOBITEX, "BTCUSDT")
        val tooOld = NOW.minus(Duration.ofHours(6)).minusMillis(1)
        val result = PriceAlertEvaluator.observe(
            marketTarget(),
            mapOf(key to quote(key, "100", PortfolioCodes.USDT, tooOld)),
            NOW,
        )

        assertEquals(AlertObservationWaitReason.QUOTE_STALE, assertWaiting(result).reason)
    }

    @Test
    fun market_observation_rejects_future_source_time() {
        val key = MarketKey(PortfolioCodes.NOBITEX, "BTCUSDT")
        val result = PriceAlertEvaluator.observe(
            marketTarget(),
            mapOf(key to quote(key, "100", PortfolioCodes.USDT, NOW.plusMillis(1))),
            NOW,
        )

        assertEquals(AlertObservationWaitReason.QUOTE_FUTURE, assertWaiting(result).reason)
    }

    @Test
    fun market_observation_rejects_a_quote_in_the_wrong_native_unit() {
        val key = MarketKey(PortfolioCodes.NOBITEX, "BTCUSDT")
        val result = PriceAlertEvaluator.observe(
            marketTarget(expectedCurrency = PortfolioCodes.USDT),
            mapOf(key to quote(key, "100", PortfolioCodes.IRT, NOW)),
            NOW,
        )

        assertEquals(AlertObservationWaitReason.UNIT_MISMATCH, assertWaiting(result).reason)
    }

    @Test
    fun formula_evaluation_preserves_zero_and_negative_results() {
        val key = MarketKey(PortfolioCodes.NOBITEX, "BTCUSDT")
        val target = formulaTarget("@1 - 100", "BTCUSDT")

        val zero = PriceAlertEvaluator.observe(
            target,
            mapOf(key to quote(key, "100", PortfolioCodes.USDT, NOW)),
            NOW,
        )
        val negative = PriceAlertEvaluator.observe(
            target,
            mapOf(key to quote(key, "99", PortfolioCodes.USDT, NOW)),
            NOW,
        )

        assertEquals(BigDecimal.ZERO, assertReady(zero).value)
        assertEquals(BigDecimal("-1"), assertReady(negative).value)
    }

    @Test
    fun formula_observation_uses_the_oldest_operand_time() {
        val firstKey = MarketKey(PortfolioCodes.NOBITEX, "BTCUSDT")
        val secondKey = MarketKey(PortfolioCodes.NOBITEX, "ETHUSDT")
        val oldestTime = NOW.minus(Duration.ofMinutes(5))
        val result = PriceAlertEvaluator.observe(
            formulaTarget("@1 + @2", "BTCUSDT", "ETHUSDT"),
            mapOf(
                firstKey to quote(firstKey, "10", PortfolioCodes.USDT, NOW.minusSeconds(1)),
                secondKey to quote(secondKey, "20", PortfolioCodes.USDT, oldestTime),
            ),
            NOW,
        )

        val ready = assertReady(result)
        assertEquals(BigDecimal("30"), ready.value)
        assertEquals(oldestTime, ready.quoteAt)
    }

    @Test
    fun formula_observation_rejects_mixed_native_units() {
        val usdtKey = MarketKey(PortfolioCodes.NOBITEX, "BTCUSDT")
        val irtKey = MarketKey(PortfolioCodes.NOBITEX, "ETHIRT")
        val result = PriceAlertEvaluator.observe(
            formulaTarget("@1 + @2", "BTCUSDT", "ETHIRT"),
            mapOf(
                usdtKey to quote(usdtKey, "10", PortfolioCodes.USDT, NOW),
                irtKey to quote(irtKey, "20", PortfolioCodes.IRT, NOW),
            ),
            NOW,
        )

        assertEquals(AlertObservationWaitReason.UNIT_MISMATCH, assertWaiting(result).reason)
    }

    @Test
    fun formula_waits_when_any_operand_failed_in_the_current_refresh() {
        val firstKey = MarketKey(PortfolioCodes.NOBITEX, "BTCUSDT")
        val secondKey = MarketKey(PortfolioCodes.NOBITEX, "ETHUSDT")
        val result = PriceAlertEvaluator.observe(
            formulaTarget("@1 + @2", "BTCUSDT", "ETHUSDT"),
            mapOf(
                firstKey to quote(firstKey, "10", PortfolioCodes.USDT, NOW),
                secondKey to quote(secondKey, "20", PortfolioCodes.USDT, NOW, status = QuoteStatus.FAILED),
            ),
            NOW,
        )

        assertEquals(AlertObservationWaitReason.QUOTE_FAILED, assertWaiting(result).reason)
    }

    @Test
    fun formula_waits_on_division_by_zero() {
        val key = MarketKey(PortfolioCodes.NOBITEX, "BTCUSDT")
        val result = PriceAlertEvaluator.observe(
            formulaTarget("@1 / 0", "BTCUSDT"),
            mapOf(key to quote(key, "100", PortfolioCodes.USDT, NOW)),
            NOW,
        )

        assertEquals(AlertObservationWaitReason.DIVISION_BY_ZERO, assertWaiting(result).reason)
    }

    private fun marketTarget(
        providerSymbol: String = "BTCUSDT",
        expectedCurrency: String = PortfolioCodes.USDT,
    ) = PriceAlertTarget.Market(
        key = MarketKey(PortfolioCodes.NOBITEX, providerSymbol),
        expectedCurrency = expectedCurrency,
        displayName = "Bitcoin",
        symbol = "BTC",
        assetType = PortfolioCodes.CRYPTO,
    )

    private fun formulaTarget(expression: String, vararg symbols: String) =
        PriceAlertTarget.Formula(
            displayName = "Formula",
            expression = expression,
            operands = symbols.mapIndexed { index, symbol ->
                PriceAlertOperand(
                    key = MarketKey(PortfolioCodes.NOBITEX, symbol),
                    displayName = "Market $index",
                    symbol = "M$index",
                    assetType = PortfolioCodes.CRYPTO,
                )
            },
        )

    private fun quote(
        key: MarketKey,
        price: String,
        currency: String,
        quoteAt: Instant?,
        lastSuccessAt: Instant = quoteAt ?: NOW,
        status: QuoteStatus = QuoteStatus.AVAILABLE,
    ) = WidgetQuote(
        key = key,
        price = BigDecimal(price),
        currency = currency,
        quoteAt = quoteAt,
        lastSuccessAt = lastSuccessAt,
        lastAttemptAt = NOW,
        status = status,
    )

    private fun assertReady(result: AlertObservationResult): AlertObservationResult.Ready {
        assertTrue("Expected a ready observation, got $result", result is AlertObservationResult.Ready)
        return result as AlertObservationResult.Ready
    }

    private fun assertWaiting(result: AlertObservationResult): AlertObservationResult.Waiting {
        assertTrue("Expected a waiting result, got $result", result is AlertObservationResult.Waiting)
        return result as AlertObservationResult.Waiting
    }

    private companion object {
        val NOW: Instant = Instant.parse("2026-12-03T20:00:00Z")
    }
}
