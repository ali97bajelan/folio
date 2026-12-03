package com.example.folio.data.alert

import com.example.folio.data.widget.FormulaParseResult
import com.example.folio.data.widget.Instruction
import com.example.folio.data.widget.MarketKey
import com.example.folio.data.widget.MarketSelection
import com.example.folio.data.network.MarketQuoteClient
import com.example.folio.data.widget.ParsedMarketFormula
import com.example.folio.data.widget.parseMarketFormula
import com.example.folio.data.widget.validate
import java.math.BigDecimal
import java.time.Instant
import java.util.Locale

enum class PriceAlertStatus {
    ENABLED,
    PAUSED,
    TRIGGERED,
}

enum class PriceAlertCondition {
    AT_OR_ABOVE,
    AT_OR_BELOW,
}

enum class PriceAlertDeliveryStatus {
    PENDING,
    DELIVERED,
    BLOCKED,
}

data class PriceAlertOperand(
    val key: MarketKey,
    val displayName: String,
    val symbol: String,
    val assetType: String,
) {
    init {
        key.validate()
        require(displayName.isNotBlank()) { "Market display name cannot be blank." }
        require(symbol.isNotBlank()) { "Market symbol cannot be blank." }
        require(assetType.isNotBlank()) { "Market asset type cannot be blank." }
    }

    internal fun asSelection() = MarketSelection(
        key = key,
        displayName = displayName,
        symbol = symbol,
        assetType = assetType,
    )
}

sealed interface PriceAlertTarget {
    val displayName: String

    data class Market(
        val key: MarketKey,
        val expectedCurrency: String,
        override val displayName: String,
        val symbol: String,
        val assetType: String,
    ) : PriceAlertTarget {
        init {
            key.validate()
            require(expectedCurrency.isNotBlank() && expectedCurrency == expectedCurrency.trim()) {
                "Expected currency must be nonblank and trimmed."
            }
            require(displayName.isNotBlank()) { "Market display name cannot be blank." }
            require(symbol.isNotBlank()) { "Market symbol cannot be blank." }
            require(assetType.isNotBlank()) { "Market asset type cannot be blank." }
        }
    }

    data class Formula(
        override val displayName: String,
        val expression: String,
        val operands: List<PriceAlertOperand>,
    ) : PriceAlertTarget {
        init {
            require(displayName.isNotBlank()) { "Formula display name cannot be blank." }
            require(operands.isNotEmpty()) { "Formula alerts require at least one market input." }
            require(parsedFormula(expression, canonicalizedOperands()) != null) {
                "Formula expression is invalid or contains duplicate canonical markets."
            }
        }

        /** Identity of the parsed instructions, independent of whitespace and numeric formatting. */
        val expressionIdentity: String
            get() = requireNotNull(parsedFormula(expression, canonicalizedOperands())).canonicalIdentity()

        private fun canonicalizedOperands() =
            operands.map { it.copy(key = canonicalAlertMarketKey(it.key)) }
    }
}

data class PriceAlertDraft(
    val target: PriceAlertTarget,
    val condition: PriceAlertCondition,
    val threshold: BigDecimal,
    val id: Long? = null,
    val expectedRevision: Long? = null,
) {
    init {
        require(id == null || id > 0) { "Alert id must be positive." }
        require(expectedRevision == null || expectedRevision > 0) { "Expected revision must be positive." }
        require(id != null || expectedRevision == null) { "A revision requires an alert id." }
        if (target is PriceAlertTarget.Market) {
            require(threshold.signum() > 0) { "Market alert thresholds must be positive." }
        }
    }
}

data class PriceAlertCheck(
    val revision: Long,
    val checkedAt: Instant,
    val succeeded: Boolean,
    /** Most recent accepted observation, retained when a later refresh is waiting. */
    val observation: AlertObservationResult.Ready? = null,
    val waitReason: AlertObservationWaitReason? = null,
)

data class PriceAlert(
    val id: Long,
    val revision: Long,
    val status: PriceAlertStatus,
    val target: PriceAlertTarget,
    val condition: PriceAlertCondition,
    val threshold: BigDecimal,
    val createdAt: Instant,
    val updatedAt: Instant,
    val triggerEvent: PriceAlertTriggerEvent? = null,
    val lastCheck: PriceAlertCheck? = null,
)

data class AlertObservation(
    val observedValue: BigDecimal,
    val unit: String,
    val quoteAt: Instant,
    val triggeredAt: Instant,
) {
    init {
        require(unit.isNotBlank()) { "Observation unit cannot be blank." }
        require(!quoteAt.isAfter(triggeredAt)) { "Quote time cannot be after trigger time." }
    }
}

data class PriceAlertTriggerEvent(
    val alertId: Long,
    val originalRevision: Long,
    val observedValue: BigDecimal,
    val targetValue: BigDecimal,
    val unit: String,
    val quoteAt: Instant,
    val triggeredAt: Instant,
    val deliveryStatus: PriceAlertDeliveryStatus,
)

sealed interface SaveAlertResult {
    data class Saved(val alert: PriceAlert) : SaveAlertResult
    data class Existing(val alert: PriceAlert) : SaveAlertResult
    data class Conflict(val current: PriceAlert?) : SaveAlertResult
}

/** Rule operations exposed to the alert management view model. */
interface PriceAlertStore {
    fun observeAlerts(): kotlinx.coroutines.flow.Flow<List<PriceAlert>>
    suspend fun alert(alertId: Long): PriceAlert?
    suspend fun save(draft: PriceAlertDraft): SaveAlertResult
    suspend fun pause(id: Long, expectedRevision: Long): Boolean
    suspend fun resume(id: Long, expectedRevision: Long): Boolean
    suspend fun delete(id: Long, expectedRevision: Long): Boolean
}

internal fun canonicalDecimal(value: BigDecimal): String =
    if (value.signum() == 0) "0" else value.stripTrailingZeros().toPlainString()

internal fun canonicalTargetIdentity(target: PriceAlertTarget): String =
    when (target) {
        is PriceAlertTarget.Market -> {
            val key = canonicalAlertMarketKey(target.key)
            identity(
                "market-v1",
                key.provider,
                key.providerSymbol,
                target.expectedCurrency.uppercase(Locale.ROOT),
            )
        }

        is PriceAlertTarget.Formula -> {
            val keys = target.operands.map { canonicalAlertMarketKey(it.key) }
            identity(
                "formula-v1",
                target.expressionIdentity,
                keys.size.toString(),
                *keys.flatMap { key -> listOf(key.provider, key.providerSymbol) }.toTypedArray(),
            )
        }
    }

internal fun PriceAlertTarget.canonicalized(): PriceAlertTarget =
    when (this) {
        is PriceAlertTarget.Market -> copy(
            key = canonicalAlertMarketKey(key),
            expectedCurrency = expectedCurrency.uppercase(Locale.ROOT),
        )

        is PriceAlertTarget.Formula -> copy(
            operands = operands.map { it.copy(key = canonicalAlertMarketKey(it.key)) },
        )
    }

internal fun isTerminalDeliveryStatus(status: PriceAlertDeliveryStatus): Boolean =
    status == PriceAlertDeliveryStatus.DELIVERED || status == PriceAlertDeliveryStatus.BLOCKED

internal fun canonicalAlertMarketKey(key: MarketKey): MarketKey =
    alertMarketQuoteClient.canonicalKey(key.provider, key.providerSymbol)

private val alertMarketQuoteClient by lazy { MarketQuoteClient() }

internal fun canonicalOpenKey(
    targetIdentity: String,
    condition: PriceAlertCondition,
    threshold: BigDecimal,
): String = identity(targetIdentity, condition.name, canonicalDecimal(threshold))

private fun identity(vararg parts: String): String = buildString {
    parts.forEach { part ->
        append(part.length).append(':').append(part)
    }
}

private fun parsedFormula(
    expression: String,
    operands: List<PriceAlertOperand>,
): ParsedMarketFormula? =
    (parseMarketFormula(expression, operands.map(PriceAlertOperand::asSelection)) as? FormulaParseResult.Parsed)
        ?.formula

private fun ParsedMarketFormula.canonicalIdentity(): String =
    identity(
        "parsed-formula-v1",
        *instructions.map { instruction ->
            when (instruction) {
                is Instruction.Operand -> identity("operand", instruction.slot.toString())
                is Instruction.Constant -> identity("constant", canonicalDecimal(instruction.value))
                is Instruction.Operator -> identity("operator", instruction.symbol.toString())
            }
        }.toTypedArray(),
    )
