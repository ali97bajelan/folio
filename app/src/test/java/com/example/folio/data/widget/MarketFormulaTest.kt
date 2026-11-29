package com.example.folio.data.widget

import com.example.folio.PortfolioCodes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class MarketFormulaTest {
    private val a = market("A")
    private val b = market("B")
    private val c = market("C")

    @Test
    fun multiplication_has_precedence_over_addition_and_subtraction() {
        assertDecimal("4", value("@1 - @2 * @3", listOf(a, b, c), "20", "4", "4"))
    }

    @Test
    fun parentheses_override_operator_precedence() {
        assertDecimal("64", value("(@1 - @2) * @3", listOf(a, b, c), "20", "4", "4"))
    }

    @Test
    fun operators_of_the_same_precedence_evaluate_left_to_right() {
        assertDecimal("1.25", value("@1 / @2 / @3", listOf(a, b, c), "20", "4", "4"))
    }

    @Test
    fun repeated_references_reuse_the_same_operand_slot() {
        assertDecimal("40", value("@1 + @1", listOf(a), "20"))
    }

    @Test
    fun hyphenated_market_pairs_remain_single_operands() {
        val btcIrt = market("BTC-IRT")
        val btcUsdt = market("BTC-USDT")

        assertDecimal(
            "105000",
            value("@1 / @2", listOf(btcIrt, btcUsdt), "10500000000", "100000"),
        )
    }

    @Test
    fun same_symbol_from_different_providers_is_kept_as_distinct_inputs() {
        val first = market("12345", PortfolioCodes.NOBITEX)
        val second = market("12345", PortfolioCodes.TSETMC)

        assertDecimal("2", value("@1 / @2", listOf(first, second), "10", "5"))
    }

    @Test
    fun unknown_operand_reference_is_rejected_with_its_position() {
        val expression = "@2"

        val error = parseError(expression, listOf(a))

        assertEquals(FormulaParseErrorCode.UNKNOWN_REFERENCE, error.code)
        assertEquals(0, error.position)
    }

    @Test
    fun trailing_operator_is_reported_as_a_missing_operand() {
        val expression = "@1 +"

        val error = parseError(expression, listOf(a))

        assertEquals(FormulaParseErrorCode.MISSING_OPERAND, error.code)
        assertEquals(expression.length, error.position)
    }

    @Test
    fun adjacent_operands_are_rejected_as_implicit_multiplication() {
        val expression = "@1 (@2)"

        val error = parseError(expression, listOf(a, b))

        assertEquals(FormulaParseErrorCode.UNEXPECTED_TOKEN, error.code)
        assertTrue(error.position in expression.indices)
    }

    @Test
    fun mismatched_parentheses_are_rejected() {
        val expression = "(@1 + @2"

        val error = parseError(expression, listOf(a, b))

        assertEquals(FormulaParseErrorCode.UNBALANCED_PARENTHESES, error.code)
        assertTrue(error.position in 0..expression.length)
    }

    @Test
    fun empty_expression_is_rejected() {
        val error = parseError("  ", emptyList())

        assertEquals(FormulaParseErrorCode.EMPTY_EXPRESSION, error.code)
    }

    @Test
    fun expression_over_64_tokens_is_rejected() {
        val expression = List(33) { "@1" }.joinToString(" + ")

        val error = parseError(expression, listOf(a))

        assertEquals(FormulaParseErrorCode.TOO_MANY_TOKENS, error.code)
    }

    @Test
    fun formula_with_more_than_16_distinct_markets_is_rejected() {
        val operands = (1..17).map { market("M$it") }
        val expression = operands.indices.joinToString(" + ") { "@${it + 1}" }

        val error = parseError(expression, operands)

        assertEquals(FormulaParseErrorCode.TOO_MANY_MARKETS, error.code)
    }

    @Test
    fun duplicate_canonical_operands_are_rejected() {
        val duplicate = market("A")

        val error = parseError("@1 + @2", listOf(a, duplicate))

        assertEquals(FormulaParseErrorCode.DUPLICATE_MARKET, error.code)
    }

    @Test
    fun unused_operand_slots_are_rejected() {
        val error = parseError("@1", listOf(a, b))

        assertEquals(FormulaParseErrorCode.UNUSED_MARKET, error.code)
    }

    @Test
    fun a_valid_expression_reports_all_missing_prices_before_arithmetic() {
        val formula = parsedFormula("@1 / (@2 - @3)", listOf(a, b, c))

        val result = evaluateMarketFormula(formula, mapOf(a.key to BigDecimal("20")))

        assertTrue(result is FormulaEvaluation.MissingPrices)
        assertEquals(listOf(b, c), (result as FormulaEvaluation.MissingPrices).markets)
    }

    @Test
    fun calculated_zero_divisor_is_reported() {
        val result = evaluation("@1 / (@2 - @2)", listOf(a, b), "20", "4")

        assertTrue(result is FormulaEvaluation.DivisionByZero)
    }

    @Test
    fun zero_is_a_valid_formula_result() {
        assertDecimal("0", value("@1 - @1", listOf(a), "20"))
    }

    @Test
    fun negative_results_are_valid() {
        assertDecimal("-16", value("@2 - @1", listOf(a, b), "20", "4"))
    }

    @Test
    fun formula_item_requires_a_nonblank_name_of_at_most_40_characters() {
        assertThrows(IllegalArgumentException::class.java) {
            formulaItem(name = "  ")
        }
        assertThrows(IllegalArgumentException::class.java) {
            formulaItem(name = "x".repeat(41))
        }
        assertEquals(0L, formulaItem(name = "Valid name").formulaId)
    }

    private fun value(
        expression: String,
        operands: List<MarketSelection>,
        vararg prices: String,
    ): BigDecimal {
        val formula = parsedFormula(expression, operands)
        val result = evaluateMarketFormula(
            formula,
            operands.zip(prices).associate { (market, price) -> market.key to BigDecimal(price) },
        )
        assertTrue("Expected a value, got $result", result is FormulaEvaluation.Value)
        return (result as FormulaEvaluation.Value).value
    }

    private fun evaluation(
        expression: String,
        operands: List<MarketSelection>,
        vararg prices: String,
    ): FormulaEvaluation {
        val formula = parsedFormula(expression, operands)
        return evaluateMarketFormula(
            formula,
            operands.zip(prices).associate { (market, price) -> market.key to BigDecimal(price) },
        )
    }

    private fun parsedFormula(
        expression: String,
        operands: List<MarketSelection>,
    ): ParsedMarketFormula = when (val result = parseMarketFormula(expression, operands)) {
        is FormulaParseResult.Parsed -> result.formula
        is FormulaParseResult.Invalid -> throw AssertionError("Expected valid expression, got ${result.error}")
    }

    private fun parseError(
        expression: String,
        operands: List<MarketSelection>,
    ): FormulaParseError = when (val result = parseMarketFormula(expression, operands)) {
        is FormulaParseResult.Parsed -> throw AssertionError("Expected invalid expression: $expression")
        is FormulaParseResult.Invalid -> result.error
    }

    private fun formulaItem(name: String) = WatchItem.Formula(
        formulaId = 0L,
        name = name,
        expression = "@1",
        operands = listOf(a),
    )

    private fun market(symbol: String, provider: String = PortfolioCodes.NOBITEX) = MarketSelection(
        key = MarketKey(provider = provider, providerSymbol = symbol),
        displayName = symbol,
        symbol = symbol,
        assetType = PortfolioCodes.CRYPTO,
    )

    private fun assertDecimal(expected: String, actual: BigDecimal) {
        assertEquals(0, BigDecimal(expected).compareTo(actual))
    }
}
