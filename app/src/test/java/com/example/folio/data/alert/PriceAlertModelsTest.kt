package com.example.folio.data.alert

import com.example.folio.PortfolioCodes
import com.example.folio.data.widget.MarketKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.math.BigDecimal

class PriceAlertModelsTest {
    @Test
    fun market_aliases_share_a_canonical_target_identity() {
        val compact = marketTarget("BTCUSDT")
        val dashed = marketTarget("BTC-USDT")

        assertEquals(canonicalTargetIdentity(compact), canonicalTargetIdentity(dashed))
    }

    @Test
    fun formula_aliases_share_a_canonical_target_identity() {
        val compact = formulaTarget("BTCUSDT")
        val dashed = formulaTarget("BTC-USDT")

        assertEquals(canonicalTargetIdentity(compact), canonicalTargetIdentity(dashed))
    }

    @Test
    fun market_alert_threshold_must_be_positive() {
        assertThrows(IllegalArgumentException::class.java) {
            PriceAlertDraft(
                target = marketTarget("BTCUSDT"),
                condition = PriceAlertCondition.AT_OR_ABOVE,
                threshold = BigDecimal.ZERO,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            PriceAlertDraft(
                target = marketTarget("BTCUSDT"),
                condition = PriceAlertCondition.AT_OR_BELOW,
                threshold = BigDecimal("-0.01"),
            )
        }
    }

    @Test
    fun formula_alert_threshold_accepts_zero_and_negative_values() {
        val target = formulaTarget("BTCUSDT")

        assertEquals(
            BigDecimal.ZERO,
            PriceAlertDraft(target, PriceAlertCondition.AT_OR_ABOVE, BigDecimal.ZERO).threshold,
        )
        assertEquals(
            BigDecimal("-1.25"),
            PriceAlertDraft(target, PriceAlertCondition.AT_OR_BELOW, BigDecimal("-1.25")).threshold,
        )
    }

    @Test
    fun only_delivered_and_blocked_statuses_are_terminal() {
        assertEquals(false, isTerminalDeliveryStatus(PriceAlertDeliveryStatus.PENDING))
        assertEquals(true, isTerminalDeliveryStatus(PriceAlertDeliveryStatus.DELIVERED))
        assertEquals(true, isTerminalDeliveryStatus(PriceAlertDeliveryStatus.BLOCKED))
    }

    private fun marketTarget(providerSymbol: String) = PriceAlertTarget.Market(
        key = MarketKey(PortfolioCodes.NOBITEX, providerSymbol),
        expectedCurrency = PortfolioCodes.USDT,
        displayName = "Bitcoin",
        symbol = "BTC",
        assetType = PortfolioCodes.CRYPTO,
    )

    private fun formulaTarget(providerSymbol: String) = PriceAlertTarget.Formula(
        displayName = "BTC doubled",
        expression = "@1 * 2",
        operands = listOf(
            PriceAlertOperand(
                key = MarketKey(PortfolioCodes.NOBITEX, providerSymbol),
                displayName = "Bitcoin",
                symbol = "BTC",
                assetType = PortfolioCodes.CRYPTO,
            ),
        ),
    )
}
