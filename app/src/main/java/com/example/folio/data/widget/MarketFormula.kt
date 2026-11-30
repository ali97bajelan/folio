package com.example.folio.data.widget

import java.math.BigDecimal
import java.math.MathContext

/**
 * A successfully parsed formula. Expression positions in its instructions are zero-based character
 * offsets into [expression].
 */
class ParsedMarketFormula internal constructor(
    val expression: String,
    val operands: List<MarketSelection>,
    internal val instructions: List<Instruction>,
)

sealed interface FormulaParseResult {
    data class Parsed(val formula: ParsedMarketFormula) : FormulaParseResult
    data class Invalid(val error: FormulaParseError) : FormulaParseResult
}

data class FormulaParseError(
    val code: FormulaParseErrorCode,
    /** Zero-based character offset; an end-of-input error may point to expression.length. */
    val position: Int,
)

enum class FormulaParseErrorCode {
    EMPTY_EXPRESSION,
    INVALID_CHARACTER,
    UNKNOWN_REFERENCE,
    MISSING_OPERAND,
    UNEXPECTED_TOKEN,
    UNBALANCED_PARENTHESES,
    TOO_MANY_TOKENS,
    TOO_MANY_MARKETS,
    DUPLICATE_MARKET,
    UNUSED_MARKET,
}

sealed interface FormulaEvaluation {
    data class Value(val value: BigDecimal) : FormulaEvaluation
    data class MissingPrices(val markets: List<MarketSelection>) : FormulaEvaluation
    data class DivisionByZero(val position: Int) : FormulaEvaluation
}

internal sealed interface Instruction {
    data class Operand(val slot: Int) : Instruction
    data class Constant(val value: BigDecimal) : Instruction
    data class Operator(val symbol: Char, val position: Int) : Instruction
}

private sealed interface Lexeme {
    val position: Int

    data class Operand(val slot: Int, override val position: Int) : Lexeme
    data class Constant(val value: BigDecimal, override val position: Int) : Lexeme
    data class Operator(val symbol: Char, override val position: Int) : Lexeme
    data class LeftParenthesis(override val position: Int) : Lexeme
    data class RightParenthesis(override val position: Int) : Lexeme
}

private sealed interface ScanResult {
    data class Tokens(val lexemes: List<Lexeme>) : ScanResult
    data class Error(val error: FormulaParseError) : ScanResult
}

private const val MAX_FORMULA_TOKENS = 64
private const val MAX_FORMULA_MARKETS = 16
private val formulaMathContext = MathContext.DECIMAL128

/**
 * Parses the canonical formula syntax. Market references use one-based slots such as @1, and
 * decimal constants can be entered directly. Operators and parentheses are individual tokens;
 * whitespace is optional.
 */
fun parseMarketFormula(
    expression: String,
    operands: List<MarketSelection>,
): FormulaParseResult {
    val lexemes = when (val scanned = scan(expression)) {
        is ScanResult.Error -> return FormulaParseResult.Invalid(scanned.error)
        is ScanResult.Tokens -> scanned.lexemes
    }
    if (lexemes.isEmpty()) {
        return invalid(FormulaParseErrorCode.EMPTY_EXPRESSION, 0)
    }

    val distinctKeys = operands.map { it.key }.distinct()
    if (distinctKeys.size > MAX_FORMULA_MARKETS) {
        return invalid(FormulaParseErrorCode.TOO_MANY_MARKETS, 0)
    }

    val seenSlots = mutableSetOf<Int>()
    for (lexeme in lexemes) {
        if (lexeme is Lexeme.Operand) {
            if (lexeme.slot !in 1..operands.size) {
                return invalid(FormulaParseErrorCode.UNKNOWN_REFERENCE, lexeme.position)
            }
            seenSlots += lexeme.slot
        }
    }

    val firstSlotByKey = mutableMapOf<MarketKey, Int>()
    operands.forEachIndexed { index, market ->
        val slot = index + 1
        val previousSlot = firstSlotByKey.putIfAbsent(market.key, slot)
        if (previousSlot != null) {
            val duplicatePosition = lexemes
                .filterIsInstance<Lexeme.Operand>()
                .firstOrNull { it.slot == slot }
                ?.position ?: 0
            return invalid(FormulaParseErrorCode.DUPLICATE_MARKET, duplicatePosition)
        }
    }

    if (operands.indices.any { it + 1 !in seenSlots }) {
        return invalid(
            FormulaParseErrorCode.UNUSED_MARKET,
            lexemes.lastOrNull()?.position ?: expression.length,
        )
    }

    return toPostfix(expression, operands, lexemes)
}

private fun scan(expression: String): ScanResult {
    val lexemes = mutableListOf<Lexeme>()
    var index = 0
    while (index < expression.length) {
        val character = expression[index]
        if (character.isWhitespace()) {
            index++
            continue
        }
        if (character in '0'..'9' ||
            (character == '.' && expression.getOrNull(index + 1) in '0'..'9')
        ) {
            val start = index
            while (index < expression.length && expression[index] in '0'..'9') index++
            if (index < expression.length && expression[index] == '.') {
                index++
                while (index < expression.length && expression[index] in '0'..'9') index++
            }
            val value = expression.substring(start, index).toBigDecimalOrNull()
                ?: return scanError(FormulaParseErrorCode.INVALID_CHARACTER, start)
            appendLexeme(lexemes, Lexeme.Constant(value, start))?.let { return it }
            continue
        }
        when (character) {
            '+', '-', '*', '/' -> {
                appendLexeme(lexemes, Lexeme.Operator(character, index))?.let { return it }
                index++
            }

            '(' -> {
                appendLexeme(lexemes, Lexeme.LeftParenthesis(index))?.let { return it }
                index++
            }

            ')' -> {
                appendLexeme(lexemes, Lexeme.RightParenthesis(index))?.let { return it }
                index++
            }

            '@' -> {
                val start = index
                index++
                val digitsStart = index
                while (index < expression.length && expression[index] in '0'..'9') index++
                if (digitsStart == index) {
                    return scanError(FormulaParseErrorCode.INVALID_CHARACTER, start)
                }
                val slot = expression.substring(digitsStart, index).toIntOrNull()
                    ?: return scanError(FormulaParseErrorCode.UNKNOWN_REFERENCE, start)
                if (slot <= 0) {
                    return scanError(FormulaParseErrorCode.UNKNOWN_REFERENCE, start)
                }
                appendLexeme(lexemes, Lexeme.Operand(slot, start))?.let { return it }
            }

            else -> return scanError(FormulaParseErrorCode.INVALID_CHARACTER, index)
        }
    }
    return ScanResult.Tokens(lexemes)
}

private fun appendLexeme(lexemes: MutableList<Lexeme>, lexeme: Lexeme): ScanResult.Error? {
    if (lexemes.size == MAX_FORMULA_TOKENS) {
        return ScanResult.Error(
            FormulaParseError(
                code = FormulaParseErrorCode.TOO_MANY_TOKENS,
                position = lexeme.position,
            ),
        )
    }
    lexemes += lexeme
    return null
}

private fun scanError(code: FormulaParseErrorCode, position: Int) =
    ScanResult.Error(FormulaParseError(code = code, position = position))

private fun toPostfix(
    expression: String,
    operands: List<MarketSelection>,
    lexemes: List<Lexeme>,
): FormulaParseResult {
    val output = mutableListOf<Instruction>()
    val operators = mutableListOf<Lexeme>()
    val openPositions = mutableListOf<Int>()
    var expectsOperand = true

    for (lexeme in lexemes) {
        when (lexeme) {
            is Lexeme.Operand -> {
                if (!expectsOperand) {
                    return invalid(FormulaParseErrorCode.UNEXPECTED_TOKEN, lexeme.position)
                }
                output += Instruction.Operand(lexeme.slot)
                expectsOperand = false
            }

            is Lexeme.Constant -> {
                if (!expectsOperand) {
                    return invalid(FormulaParseErrorCode.UNEXPECTED_TOKEN, lexeme.position)
                }
                output += Instruction.Constant(lexeme.value)
                expectsOperand = false
            }

            is Lexeme.LeftParenthesis -> {
                if (!expectsOperand) {
                    return invalid(FormulaParseErrorCode.UNEXPECTED_TOKEN, lexeme.position)
                }
                operators += lexeme
                openPositions += lexeme.position
                expectsOperand = true
            }

            is Lexeme.RightParenthesis -> {
                if (openPositions.isEmpty()) {
                    return invalid(FormulaParseErrorCode.UNBALANCED_PARENTHESES, lexeme.position)
                }
                if (expectsOperand) {
                    return invalid(FormulaParseErrorCode.MISSING_OPERAND, lexeme.position)
                }
                while (operators.lastOrNull() !is Lexeme.LeftParenthesis) {
                    val operator = operators.removeAt(operators.lastIndex) as Lexeme.Operator
                    output += Instruction.Operator(operator.symbol, operator.position)
                }
                operators.removeAt(operators.lastIndex)
                openPositions.removeAt(openPositions.lastIndex)
                expectsOperand = false
            }

            is Lexeme.Operator -> {
                if (expectsOperand) return invalid(FormulaParseErrorCode.MISSING_OPERAND, lexeme.position)
                while (operators.lastOrNull() is Lexeme.Operator &&
                    precedence((operators.last() as Lexeme.Operator).symbol) >= precedence(lexeme.symbol)
                ) {
                    val operator = operators.removeAt(operators.lastIndex) as Lexeme.Operator
                    output += Instruction.Operator(operator.symbol, operator.position)
                }
                operators += lexeme
                expectsOperand = true
            }
        }
    }

    if (expectsOperand) {
        return invalid(FormulaParseErrorCode.MISSING_OPERAND, expression.length)
    }
    if (openPositions.isNotEmpty()) {
        return invalid(FormulaParseErrorCode.UNBALANCED_PARENTHESES, openPositions.first())
    }
    while (operators.isNotEmpty()) {
        val operator = operators.removeAt(operators.lastIndex)
        if (operator !is Lexeme.Operator) {
            return invalid(FormulaParseErrorCode.UNBALANCED_PARENTHESES, operator.position)
        }
        output += Instruction.Operator(operator.symbol, operator.position)
    }

    return FormulaParseResult.Parsed(
        ParsedMarketFormula(
            expression = expression,
            operands = operands.toList(),
            instructions = output,
        ),
    )
}

private fun precedence(operator: Char): Int = when (operator) {
    '+', '-' -> 1
    '*', '/' -> 2
    else -> error("Unsupported operator: $operator")
}

private fun invalid(code: FormulaParseErrorCode, position: Int) =
    FormulaParseResult.Invalid(FormulaParseError(code = code, position = position))

/** Evaluates a parsed formula using its selected markets' native quote values. */
fun evaluateMarketFormula(
    formula: ParsedMarketFormula,
    prices: Map<MarketKey, BigDecimal>,
): FormulaEvaluation {
    val missingMarkets = formula.operands.filter { it.key !in prices }
    if (missingMarkets.isNotEmpty()) {
        return FormulaEvaluation.MissingPrices(missingMarkets)
    }

    val values = ArrayDeque<BigDecimal>()
    for (instruction in formula.instructions) {
        when (instruction) {
            is Instruction.Operand -> {
                val market = formula.operands[instruction.slot - 1]
                values.addLast(requireNotNull(prices[market.key]))
            }

            is Instruction.Constant -> values.addLast(instruction.value)

            is Instruction.Operator -> {
                val right = values.removeLast()
                val left = values.removeLast()
                if (instruction.symbol == '/' && right.signum() == 0) {
                    return FormulaEvaluation.DivisionByZero(instruction.position)
                }
                values.addLast(
                    when (instruction.symbol) {
                        '+' -> left.add(right, formulaMathContext)
                        '-' -> left.subtract(right, formulaMathContext)
                        '*' -> left.multiply(right, formulaMathContext)
                        '/' -> left.divide(right, formulaMathContext)
                        else -> error("Unsupported operator: ${instruction.symbol}")
                    },
                )
            }
        }
    }
    return FormulaEvaluation.Value(values.single())
}
