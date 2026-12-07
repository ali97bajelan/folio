package com.example.folio.util

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

/**
 * Creates a number formatter for financial display using the app language's separators
 * and Latin digits. Callers choose precision and grouping for the value's meaning.
 */
fun financialNumberFormat(
    locale: Locale,
    minimumFractionDigits: Int = 0,
    maximumFractionDigits: Int = 2,
    groupingUsed: Boolean = true,
    roundingMode: RoundingMode = RoundingMode.HALF_UP,
): NumberFormat = NumberFormat.getNumberInstance(locale.withEnglishDigits()).apply {
    require(minimumFractionDigits >= 0)
    require(maximumFractionDigits >= minimumFractionDigits)
    this.minimumFractionDigits = minimumFractionDigits
    this.maximumFractionDigits = maximumFractionDigits
    isGroupingUsed = groupingUsed
    this.roundingMode = roundingMode
}

/**
 * Creates a percent formatter for ratio values (for example, 0.125 displays as 12.5%).
 * Values already expressed in percent points should use [financialNumberFormat] and add "%".
 */
fun financialPercentFormat(
    locale: Locale,
    minimumFractionDigits: Int = 0,
    maximumFractionDigits: Int = 2,
    groupingUsed: Boolean = false,
    roundingMode: RoundingMode = RoundingMode.HALF_UP,
): NumberFormat = NumberFormat.getPercentInstance(locale.withEnglishDigits()).apply {
    require(minimumFractionDigits >= 0)
    require(maximumFractionDigits >= minimumFractionDigits)
    this.minimumFractionDigits = minimumFractionDigits
    this.maximumFractionDigits = maximumFractionDigits
    isGroupingUsed = groupingUsed
    this.roundingMode = roundingMode
}

/** Formats a decimal amount or percent-point value with the shared financial number rules. */
fun formatFinancialNumber(
    value: BigDecimal,
    locale: Locale,
    minimumFractionDigits: Int = 0,
    maximumFractionDigits: Int = 2,
    groupingUsed: Boolean = true,
    roundingMode: RoundingMode = RoundingMode.HALF_UP,
): String = financialNumberFormat(
    locale = locale,
    minimumFractionDigits = minimumFractionDigits,
    maximumFractionDigits = maximumFractionDigits,
    groupingUsed = groupingUsed,
    roundingMode = roundingMode,
).format(value)
