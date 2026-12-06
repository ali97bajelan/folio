package com.example.folio.presentation.alert

import com.example.folio.data.alert.PriceAlertCondition
import com.example.folio.data.alert.PriceAlertTarget
import java.math.BigDecimal
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.util.Locale
import com.example.folio.util.withEnglishDigits

enum class AlertThresholdError {
    REQUIRED,
    INVALID_NUMBER,
    AMBIGUOUS_GROUPING,
    MUST_BE_POSITIVE,
    MUST_EXCEED_CURRENT_PRICE,
    MUST_BE_BELOW_CURRENT_PRICE,
    UNKNOWN_MARKET_CURRENCY,
}

sealed interface AlertThresholdResult {
    data class Valid(val value: BigDecimal) : AlertThresholdResult
    data class Invalid(val error: AlertThresholdError) : AlertThresholdResult
}

/** Parses a plain decimal without accepting locale grouping or exponent notation. */
fun parseAlertThreshold(
    input: String,
    locale: Locale,
    target: PriceAlertTarget,
): AlertThresholdResult {
    if (target is PriceAlertTarget.Market &&
        target.expectedCurrency.uppercase(Locale.ROOT) !in SUPPORTED_MARKET_CURRENCIES
    ) {
        return AlertThresholdResult.Invalid(AlertThresholdError.UNKNOWN_MARKET_CURRENCY)
    }

    val text = input.trim()
    if (text.isEmpty()) return AlertThresholdResult.Invalid(AlertThresholdError.REQUIRED)
    if (text.any { it == 'e' || it == 'E' }) {
        return AlertThresholdResult.Invalid(AlertThresholdError.INVALID_NUMBER)
    }

    val symbols = DecimalFormatSymbols.getInstance(locale)
    val localeDecimal = symbols.decimalSeparator
    val groupingSeparator = symbols.groupingSeparator
    val normalized = StringBuilder(text.length)
    var decimalSeen = false
    var digitsSeen = false

    for ((index, character) in text.withIndex()) {
        val digit = Character.digit(character, 10)
        when {
            digit >= 0 -> {
                normalized.append(('0'.code + digit).toChar())
                digitsSeen = true
            }

            character == '.' && localeDecimal != '.' && character == groupingSeparator ->
                return AlertThresholdResult.Invalid(AlertThresholdError.AMBIGUOUS_GROUPING)

            character == '.' || character == '\u066B' || character == localeDecimal -> {
                if (decimalSeen) {
                    return AlertThresholdResult.Invalid(
                        if (character == ',' || character == '\u066C') {
                            AlertThresholdError.AMBIGUOUS_GROUPING
                        } else {
                            AlertThresholdError.INVALID_NUMBER
                        },
                    )
                }
                decimalSeen = true
                normalized.append('.')
            }

            character == '+' && index == 0 -> normalized.append('+')
            (character == '-' || character == '\u2212') && index == 0 -> normalized.append('-')
            character == ',' || character == '\u066C' ||
                character.isWhitespace() || character == '\u00A0' ||
                character == '\'' || character == '\u2019' -> {
                return AlertThresholdResult.Invalid(AlertThresholdError.AMBIGUOUS_GROUPING)
            }

            else -> return AlertThresholdResult.Invalid(AlertThresholdError.INVALID_NUMBER)
        }
    }

    if (!digitsSeen) return AlertThresholdResult.Invalid(AlertThresholdError.INVALID_NUMBER)

    val value = runCatching { BigDecimal(normalized.toString()) }.getOrNull()
        ?: return AlertThresholdResult.Invalid(AlertThresholdError.INVALID_NUMBER)

    if (target is PriceAlertTarget.Market && value.signum() <= 0) {
        return AlertThresholdResult.Invalid(AlertThresholdError.MUST_BE_POSITIVE)
    }

    return AlertThresholdResult.Valid(value)
}

internal fun alertThresholdDirectionError(
    target: PriceAlertTarget,
    condition: PriceAlertCondition?,
    threshold: BigDecimal,
    currentPrice: BigDecimal?,
): AlertThresholdError? {
    if (target !is PriceAlertTarget.Market || currentPrice == null || currentPrice.signum() <= 0) {
        return null
    }

    return when (condition) {
        PriceAlertCondition.AT_OR_ABOVE ->
            AlertThresholdError.MUST_EXCEED_CURRENT_PRICE.takeIf { threshold < currentPrice }
        PriceAlertCondition.AT_OR_BELOW ->
            AlertThresholdError.MUST_BE_BELOW_CURRENT_PRICE.takeIf { threshold > currentPrice }
        null -> null
    }
}

internal fun formatAlertValue(value: BigDecimal, locale: Locale = Locale.getDefault()): String =
    NumberFormat.getNumberInstance(locale.withEnglishDigits()).apply {
        isGroupingUsed = false
        maximumFractionDigits = value.stripTrailingZeros().scale().coerceAtLeast(0)
    }.format(value)

private val SUPPORTED_MARKET_CURRENCIES = setOf("IRT", "USD", "USDT")
