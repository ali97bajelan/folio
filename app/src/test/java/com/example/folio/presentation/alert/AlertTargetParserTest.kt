package com.example.folio.presentation.alert

import com.example.folio.data.alert.PriceAlertOperand
import com.example.folio.data.alert.PriceAlertTarget
import com.example.folio.data.widget.MarketKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.util.Locale

class AlertTargetParserTest {
    @Test
    fun persianDecimalDigitsAndSeparatorBecomeCanonicalBigDecimal() {
        val result = parseAlertThreshold(
            input = "۱۲۳٫۵",
            locale = Locale.forLanguageTag("fa"),
            target = market(),
        )

        assertEquals(BigDecimal("123.5"), (result as AlertThresholdResult.Valid).value)
    }

    @Test
    fun marketThresholdMustBePositive() {
        assertEquals(
            AlertThresholdError.MUST_BE_POSITIVE,
            (parseAlertThreshold("0", Locale.US, market()) as AlertThresholdResult.Invalid).error,
        )
    }

    @Test
    fun formulaThresholdMayBeNegative() {
        val result = parseAlertThreshold("-۱۲٫۵", Locale.forLanguageTag("fa"), formula())

        assertEquals(BigDecimal("-12.5"), (result as AlertThresholdResult.Valid).value)
    }

    @Test
    fun formulaThresholdMayBeZero() {
        val result = parseAlertThreshold("۰", Locale.forLanguageTag("fa"), formula())

        assertEquals(BigDecimal.ZERO, (result as AlertThresholdResult.Valid).value)
    }

    @Test
    fun groupingSeparatorsAreRejectedAsAmbiguous() {
        val result = parseAlertThreshold("1,234.56", Locale.US, market())

        assertEquals(
            AlertThresholdError.AMBIGUOUS_GROUPING,
            (result as AlertThresholdResult.Invalid).error,
        )
    }

    @Test
    fun unsupportedMarketCurrencyIsRejected() {
        val result = parseAlertThreshold("123.5", Locale.US, market(currency = "BTC"))

        assertEquals(
            AlertThresholdError.UNKNOWN_MARKET_CURRENCY,
            (result as AlertThresholdResult.Invalid).error,
        )
    }

    @Test
    fun exponentNotationIsRejected() {
        val result = parseAlertThreshold("1e3", Locale.US, market())

        assertTrue(result is AlertThresholdResult.Invalid)
    }

    @Test
    fun periodIsRejectedWhenItIsTheLocaleGroupingSeparator() {
        val locale = Locale.GERMANY

        assertEquals(
            AlertThresholdError.AMBIGUOUS_GROUPING,
            (parseAlertThreshold("1.234", locale, market()) as AlertThresholdResult.Invalid).error,
        )
        assertEquals(
            BigDecimal("1.234"),
            (parseAlertThreshold("1,234", locale, market()) as AlertThresholdResult.Valid).value,
        )
    }

    @Test
    fun formattingPreservesThresholdPrecisionBeyondTwelveFractionDigits() {
        assertEquals(
            "0.0000000000001",
            formatAlertValue(BigDecimal("0.0000000000001"), Locale.US),
        )
    }

    private fun market(currency: String = "USDT") = PriceAlertTarget.Market(
        key = MarketKey("NOBITEX", "BTC-USDT"),
        expectedCurrency = currency,
        displayName = "Bitcoin",
        symbol = "BTC",
        assetType = "CRYPTO",
    )

    private fun formula() = PriceAlertTarget.Formula(
        displayName = "Spread",
        expression = "@1 - @2",
        operands = listOf(
            PriceAlertOperand(MarketKey("NOBITEX", "BTC-USDT"), "Bitcoin", "BTC", "CRYPTO"),
            PriceAlertOperand(MarketKey("NOBITEX", "ETH-USDT"), "Ethereum", "ETH", "CRYPTO"),
        ),
    )
}
