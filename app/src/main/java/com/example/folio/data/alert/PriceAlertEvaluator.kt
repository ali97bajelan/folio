package com.example.folio.data.alert

import com.example.folio.data.network.MarketQuoteClient
import com.example.folio.data.widget.FormulaEvaluation
import com.example.folio.data.widget.FormulaParseResult
import com.example.folio.data.widget.MarketKey
import com.example.folio.data.widget.QuoteStatus
import com.example.folio.data.widget.WidgetQuote
import com.example.folio.data.widget.evaluateMarketFormula
import com.example.folio.data.widget.parseMarketFormula
import com.example.folio.data.widget.validate
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import java.util.Locale

enum class AlertObservationWaitReason {
    MISSING_SAMPLE,
    QUOTE_FAILED,
    QUOTE_UNSUPPORTED,
    QUOTE_STALE,
    QUOTE_FUTURE,
    UNIT_MISMATCH,
    INVALID_SAMPLE,
    INVALID_TARGET,
    INVALID_FORMULA,
    DIVISION_BY_ZERO,
    OUT_OF_ORDER_SAMPLE,
}

sealed interface AlertObservationResult {
    data class Ready(
        val value: BigDecimal,
        val unit: String,
        val quoteAt: Instant,
    ) : AlertObservationResult

    data class Waiting(
        val reason: AlertObservationWaitReason,
        val markets: List<MarketKey> = emptyList(),
    ) : AlertObservationResult
}

internal fun rejectOutOfOrderAlertObservation(
    result: AlertObservationResult,
    previousCheck: PriceAlertCheck?,
): AlertObservationResult {
    val incoming = result as? AlertObservationResult.Ready ?: return result
    val previousQuoteAt = previousCheck?.observation?.quoteAt ?: return result
    return if (incoming.quoteAt.isBefore(previousQuoteAt)) {
        AlertObservationResult.Waiting(AlertObservationWaitReason.OUT_OF_ORDER_SAMPLE)
    } else {
        result
    }
}

/** Evaluates only successful, fresh samples from the caller's current refresh. */
object PriceAlertEvaluator {
    private val quoteClient by lazy { MarketQuoteClient() }

    fun observe(
        target: PriceAlertTarget,
        samples: Map<MarketKey, WidgetQuote>,
        now: Instant,
    ): AlertObservationResult {
        val canonicalTarget = try {
            target.canonicalized()
        } catch (_: Exception) {
            return AlertObservationResult.Waiting(AlertObservationWaitReason.INVALID_TARGET)
        }

        return when (canonicalTarget) {
            is PriceAlertTarget.Market -> observeMarket(canonicalTarget, samples, now)
            is PriceAlertTarget.Formula -> observeFormula(canonicalTarget, samples, now)
        }
    }

    fun matches(
        direction: PriceAlertCondition,
        observed: BigDecimal,
        target: BigDecimal,
    ): Boolean =
        when (direction) {
            PriceAlertCondition.AT_OR_ABOVE -> observed.compareTo(target) >= 0
            PriceAlertCondition.AT_OR_BELOW -> observed.compareTo(target) <= 0
        }

    private fun observeMarket(
        target: PriceAlertTarget.Market,
        samples: Map<MarketKey, WidgetQuote>,
        now: Instant,
    ): AlertObservationResult {
        val sample = when (val result = currentSample(target.key, samples, now)) {
            is SampleResult.Waiting -> return result.result
            is SampleResult.Success -> result.sample
        }
        if (sample.unit != target.expectedCurrency.uppercase(Locale.ROOT)) {
            return waiting(AlertObservationWaitReason.UNIT_MISMATCH, target.key)
        }
        return AlertObservationResult.Ready(
            value = sample.quote.price ?: return waiting(AlertObservationWaitReason.INVALID_SAMPLE, target.key),
            unit = sample.unit,
            quoteAt = sample.quoteAt,
        )
    }

    private fun observeFormula(
        target: PriceAlertTarget.Formula,
        samples: Map<MarketKey, WidgetQuote>,
        now: Instant,
    ): AlertObservationResult {
        val inputSamples = mutableListOf<SuccessfulSample>()
        for (operand in target.operands) {
            when (val result = currentSample(operand.key, samples, now)) {
                is SampleResult.Waiting -> return result.result
                is SampleResult.Success -> inputSamples += result.sample
            }
        }

        val units = inputSamples.map(SuccessfulSample::unit).distinct()
        if (units.size != 1) {
            return AlertObservationResult.Waiting(
                reason = AlertObservationWaitReason.UNIT_MISMATCH,
                markets = target.operands.map(PriceAlertOperand::key),
            )
        }

        val prices = inputSamples.associate { sample ->
            sample.key to requireNotNull(sample.quote.price)
        }
        val parsed = parseMarketFormula(
            expression = target.expression,
            operands = target.operands.map(PriceAlertOperand::asSelection),
        )
        if (parsed !is FormulaParseResult.Parsed) {
            return AlertObservationResult.Waiting(
                reason = AlertObservationWaitReason.INVALID_FORMULA,
                markets = target.operands.map(PriceAlertOperand::key),
            )
        }

        val value = when (val evaluation = evaluateMarketFormula(parsed.formula, prices)) {
            is FormulaEvaluation.Value -> evaluation.value
            is FormulaEvaluation.MissingPrices ->
                return AlertObservationResult.Waiting(
                    reason = AlertObservationWaitReason.MISSING_SAMPLE,
                    markets = evaluation.markets.map { it.key },
                )

            is FormulaEvaluation.DivisionByZero ->
                return AlertObservationResult.Waiting(
                    reason = AlertObservationWaitReason.DIVISION_BY_ZERO,
                    markets = target.operands.map(PriceAlertOperand::key),
                )
        }
        return AlertObservationResult.Ready(
            value = value,
            unit = units.single(),
            quoteAt = inputSamples.minOf(SuccessfulSample::quoteAt),
        )
    }

    private fun currentSample(
        key: MarketKey,
        samples: Map<MarketKey, WidgetQuote>,
        now: Instant,
    ): SampleResult {
        val canonicalTargetKey = canonicalKeyOrNull(key)
            ?: return SampleResult.Waiting(waiting(AlertObservationWaitReason.INVALID_TARGET, key))
        var matchingQuote: WidgetQuote? = null
        for ((sampleKey, quote) in samples) {
            if (canonicalKeyOrNull(sampleKey) != canonicalTargetKey) continue
            if (canonicalKeyOrNull(quote.key) != canonicalTargetKey || matchingQuote != null) {
                return SampleResult.Waiting(waiting(AlertObservationWaitReason.INVALID_SAMPLE, key))
            }
            matchingQuote = quote
        }
        val quote = matchingQuote
            ?: return SampleResult.Waiting(waiting(AlertObservationWaitReason.MISSING_SAMPLE, key))

        when (quote.status) {
            QuoteStatus.NEVER_LOADED ->
                return SampleResult.Waiting(waiting(AlertObservationWaitReason.MISSING_SAMPLE, key))

            QuoteStatus.FAILED ->
                return SampleResult.Waiting(waiting(AlertObservationWaitReason.QUOTE_FAILED, key))

            QuoteStatus.UNSUPPORTED ->
                return SampleResult.Waiting(waiting(AlertObservationWaitReason.QUOTE_UNSUPPORTED, key))

            QuoteStatus.AVAILABLE -> Unit
        }
        if (runCatching { quote.validate() }.isFailure) {
            return SampleResult.Waiting(waiting(AlertObservationWaitReason.INVALID_SAMPLE, key))
        }

        val lastSuccessAt = quote.lastSuccessAt
            ?: return SampleResult.Waiting(waiting(AlertObservationWaitReason.INVALID_SAMPLE, key))
        val effectiveTime = quote.quoteAt ?: lastSuccessAt
        if (effectiveTime.isAfter(now) || lastSuccessAt.isAfter(now)) {
            return SampleResult.Waiting(waiting(AlertObservationWaitReason.QUOTE_FUTURE, key))
        }
        if (effectiveTime.isBefore(now.minus(MAX_QUOTE_AGE))) {
            return SampleResult.Waiting(waiting(AlertObservationWaitReason.QUOTE_STALE, key))
        }
        val currency = quote.currency
            ?.takeIf(String::isNotBlank)
            ?.uppercase(Locale.ROOT)
            ?: return SampleResult.Waiting(waiting(AlertObservationWaitReason.INVALID_SAMPLE, key))
        return SampleResult.Success(
            SuccessfulSample(
                key = canonicalTargetKey,
                quote = quote,
                unit = currency,
                quoteAt = effectiveTime,
            ),
        )
    }

    private fun canonicalKeyOrNull(key: MarketKey): MarketKey? =
        runCatching { quoteClient.canonicalKey(key.provider, key.providerSymbol) }.getOrNull()

    private fun waiting(
        reason: AlertObservationWaitReason,
        key: MarketKey,
    ) = AlertObservationResult.Waiting(reason = reason, markets = listOf(key))

    private data class SuccessfulSample(
        val key: MarketKey,
        val quote: WidgetQuote,
        val unit: String,
        val quoteAt: Instant,
    )

    private sealed interface SampleResult {
        data class Success(val sample: SuccessfulSample) : SampleResult

        data class Waiting(val result: AlertObservationResult.Waiting) : SampleResult
    }

    private const val MAX_QUOTE_AGE_HOURS = 6L
    private val MAX_QUOTE_AGE: Duration = Duration.ofHours(MAX_QUOTE_AGE_HOURS)
}
