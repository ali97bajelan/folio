package com.example.folio.presentation

import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.expm1
import kotlin.math.ln1p
import kotlin.math.nextUp
import kotlin.math.pow

internal data class LoanCalculatorInput(
    val loanAmount: Double,
    val upfrontPayment: Double,
    val installmentAmount: Double,
    val termMonths: Int,
    val purchaseFeePercent: Double,
)

internal data class LoanCalculatorMetrics(
    val netAmount: Double,
    val feeAmount: Double,
    val monthlyRate: Double,
    val annualRate: Double,
    val totalPeriodRate: Double,
    val termMonths: Int,
    val totalPayments: Double,
    val totalOutflow: Double,
    val financingCost: Double,
)

internal sealed interface LoanCalculatorOutcome {
    data class Success(val metrics: LoanCalculatorMetrics) : LoanCalculatorOutcome
    data class Invalid(val reason: LoanCalculatorError) : LoanCalculatorOutcome
}

internal enum class LoanCalculatorError {
    InvalidNumbers,
    UpfrontPayment,
    NetProceeds,
    RateUnavailable,
}

/** Parses a well-formed number typed with Latin, Persian, or Arabic-Indic digits. */
internal fun parseLoanCalculatorNumber(
    text: String,
    locale: Locale = Locale.getDefault(),
): Double? {
    if (text.isBlank()) return null

    val symbols = DecimalFormatSymbols.getInstance(locale)
    val decimalSeparators = setOf('.', '\u066B', symbols.decimalSeparator) - symbols.groupingSeparator
    val groupingSeparators = setOf(',', '\u066C', symbols.groupingSeparator) - decimalSeparators
    val normalized = StringBuilder()
    for (character in text.trim()) {
        val normalizedCharacter = when (character) {
            in '0'..'9' -> character
            in '\u06F0'..'\u06F9' -> ('0'.code + (character.code - '\u06F0'.code)).toChar()
            in '\u0660'..'\u0669' -> ('0'.code + (character.code - '\u0660'.code)).toChar()
            '\u2212' -> '-'
            in decimalSeparators -> '.'
            in groupingSeparators, '+', '-' -> character
            else -> return null
        }
        normalized.append(normalizedCharacter)
    }

    val normalizedText = normalized.toString()
    val signOffset = if (normalizedText.startsWith('+') || normalizedText.startsWith('-')) 1 else 0
    val unsigned = normalizedText.substring(signOffset)
    if (unsigned.isEmpty()) return null

    val decimalIndex = unsigned.indexOf('.')
    if (decimalIndex != unsigned.lastIndexOf('.')) return null
    val integerPart = if (decimalIndex >= 0) unsigned.substring(0, decimalIndex) else unsigned
    val fractionalPart = if (decimalIndex >= 0) unsigned.substring(decimalIndex + 1) else ""
    if (fractionalPart.any { !it.isAsciiDigit() }) return null
    if (integerPart.isEmpty() && fractionalPart.isEmpty()) return null

    val usedGroupingSeparators = groupingSeparators.filter { it in integerPart }
    if (usedGroupingSeparators.size > 1) return null
    val groupingSeparator = usedGroupingSeparators.firstOrNull()
    val integerDigits = if (groupingSeparator == null) {
        if (integerPart.any { !it.isAsciiDigit() }) return null
        integerPart
    } else {
        if (integerPart.startsWith(groupingSeparator) || integerPart.endsWith(groupingSeparator)) return null
        val groups = integerPart.split(groupingSeparator)
        if (groups.first().length !in (1..3)) return null
        if (groups.first().any { !it.isAsciiDigit() }) return null
        for (index in 1 until groups.size) {
            val group = groups[index]
            if ((group.length != 3) || group.any { !it.isAsciiDigit() }) return null
        }
        groups.joinToString("")
    }

    val numberText = buildString {
        if (signOffset == 1) append(normalizedText.first())
        append(integerDigits)
        if (decimalIndex >= 0) {
            append('.')
            append(fractionalPart)
        }
    }
    return numberText.toDoubleOrNull()?.takeIf(Double::isFinite)
}

private fun Char.isAsciiDigit(): Boolean = this in ('0'..'9')

/** Calculates the loan's effective rates from its initial proceeds and monthly installments. */
internal fun calculateLoanMetrics(input: LoanCalculatorInput): LoanCalculatorOutcome {
    if (
        (!input.loanAmount.isFinite()) ||
        (!input.upfrontPayment.isFinite()) ||
        (!input.installmentAmount.isFinite()) ||
        (!input.purchaseFeePercent.isFinite()) ||
        (input.loanAmount <= 0.0) ||
        (input.upfrontPayment < 0.0) ||
        (input.installmentAmount <= 0.0) ||
        (input.termMonths <= 0) ||
        (input.purchaseFeePercent < 0.0)
    ) {
        return LoanCalculatorOutcome.Invalid(LoanCalculatorError.InvalidNumbers)
    }

    if (input.upfrontPayment >= input.loanAmount) {
        return LoanCalculatorOutcome.Invalid(LoanCalculatorError.UpfrontPayment)
    }

    val feeAmount = input.loanAmount * (input.purchaseFeePercent / 100.0)
    if (!feeAmount.isFinite()) {
        return LoanCalculatorOutcome.Invalid(LoanCalculatorError.InvalidNumbers)
    }

    val netAmount = (input.loanAmount - input.upfrontPayment) - feeAmount
    if ((!netAmount.isFinite()) || (netAmount <= 0.0)) {
        return LoanCalculatorOutcome.Invalid(LoanCalculatorError.NetProceeds)
    }

    val monthlyRate = solveMonthlyRate(
        netAmount = netAmount,
        installmentAmount = input.installmentAmount,
        termMonths = input.termMonths,
    ) ?: return LoanCalculatorOutcome.Invalid(LoanCalculatorError.RateUnavailable)

    val annualRate = ((1.0 + monthlyRate).pow(12)) - 1.0
    val totalPeriodRate = ((1.0 + monthlyRate).pow(input.termMonths.toDouble())) - 1.0
    val totalPayments = input.installmentAmount * input.termMonths
    val totalOutflow = (input.upfrontPayment + feeAmount) + totalPayments
    val financingCost = (totalPayments + feeAmount) - input.loanAmount

    if (
        (!annualRate.isFinite()) ||
        (!totalPeriodRate.isFinite()) ||
        (!totalPayments.isFinite()) ||
        (!totalOutflow.isFinite()) ||
        (!financingCost.isFinite())
    ) {
        return LoanCalculatorOutcome.Invalid(LoanCalculatorError.InvalidNumbers)
    }

    return LoanCalculatorOutcome.Success(
        LoanCalculatorMetrics(
            netAmount = netAmount,
            feeAmount = feeAmount,
            monthlyRate = monthlyRate,
            annualRate = annualRate,
            totalPeriodRate = totalPeriodRate,
            termMonths = input.termMonths,
            totalPayments = totalPayments,
            totalOutflow = totalOutflow,
            financingCost = financingCost,
        ),
    )
}

private fun solveMonthlyRate(
    netAmount: Double,
    installmentAmount: Double,
    termMonths: Int,
): Double? {
    fun netPresentValue(rate: Double): Double {
        val paymentFactor = if (rate == 0.0) {
            termMonths.toDouble()
        } else {
            -expm1(-termMonths.toDouble() * ln1p(rate)) / rate
        }
        return netAmount - (installmentAmount * paymentFactor)
    }

    var low = (-1.0).nextUp()
    if ((netPresentValue(low).isNaN()) || (netPresentValue(low) > 0.0)) return null

    var high = 1.0
    var highNpv = netPresentValue(high)
    while ((highNpv < 0.0) && (high < MAX_MONTHLY_RATE)) {
        high = minOf(high * 2.0, MAX_MONTHLY_RATE)
        highNpv = netPresentValue(high)
    }
    if ((highNpv.isNaN()) || (highNpv < 0.0)) return null

    var iteration = 0
    while (iteration < IRR_ITERATIONS) {
        val middle = low + ((high - low) / 2.0)
        if ((middle == low) || (middle == high)) break
        if (netPresentValue(middle) > 0.0) {
            high = middle
        } else {
            low = middle
        }
        iteration++
    }

    return (low + ((high - low) / 2.0)).takeIf(Double::isFinite)
}

private const val MAX_MONTHLY_RATE = 1_000_000.0
private const val IRR_ITERATIONS = 200
