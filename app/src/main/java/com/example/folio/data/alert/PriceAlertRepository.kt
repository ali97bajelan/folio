package com.example.folio.data.alert

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.math.BigDecimal
import java.time.Instant

class PriceAlertRepository(
    private val dao: PriceAlertDao,
    private val clock: () -> Instant = { Instant.now() },
    private val onRulesChanged: () -> Unit = {},
) : PriceAlertDeliveryStore, PriceAlertStore {
    override fun observeAlerts(): Flow<List<PriceAlert>> =
        dao.observeAlerts().map { alerts -> alerts.map(PriceAlertWithRelations::toModel) }

    suspend fun enabledAlerts(): List<PriceAlert> =
        dao.enabledAlerts().map(PriceAlertWithRelations::toModel)

    override suspend fun alert(alertId: Long): PriceAlert? =
        dao.alertWithRelations(alertId)?.toModel()

    override suspend fun save(draft: PriceAlertDraft): SaveAlertResult {
        val timestamp = clock()
        val target = draft.target.canonicalized()
        val targetFields = target.toStorageFields()
        val candidate = PriceAlertEntity(
            id = draft.id ?: 0L,
            revision = 1L,
            status = PriceAlertStatus.ENABLED.name,
            condition = draft.condition.name,
            threshold = BigDecimal(canonicalDecimal(draft.threshold)),
            targetKind = targetFields.targetKind,
            targetIdentity = targetFields.targetIdentity,
            openKey = canonicalOpenKey(
                targetIdentity = targetFields.targetIdentity,
                condition = draft.condition,
                threshold = draft.threshold,
            ),
            provider = targetFields.provider,
            providerSymbol = targetFields.providerSymbol,
            expectedCurrency = targetFields.expectedCurrency,
            displayName = target.displayName,
            symbol = targetFields.symbol,
            assetType = targetFields.assetType,
            expressionIdentity = targetFields.expressionIdentity,
            expression = targetFields.expression,
            createdAt = timestamp,
            updatedAt = timestamp,
        )
        val saved = when (
            val result = dao.saveAlert(
                candidate = candidate,
                formulaOperands = targetFields.formulaOperands,
                expectedRevision = draft.expectedRevision,
            )
        ) {
            is PriceAlertSaveStorageResult.Saved -> SaveAlertResult.Saved(result.alert.toModel())
            is PriceAlertSaveStorageResult.Existing -> SaveAlertResult.Existing(result.alert.toModel())
            is PriceAlertSaveStorageResult.Conflict ->
                SaveAlertResult.Conflict(result.current?.toModel())
        }
        if (saved is SaveAlertResult.Saved) notifyRulesChanged()
        return saved
    }

    override suspend fun pause(id: Long, expectedRevision: Long): Boolean =
        transition(id, expectedRevision, PriceAlertStatus.ENABLED, PriceAlertStatus.PAUSED)

    override suspend fun resume(id: Long, expectedRevision: Long): Boolean =
        transition(id, expectedRevision, PriceAlertStatus.PAUSED, PriceAlertStatus.ENABLED)

    override suspend fun delete(id: Long, expectedRevision: Long): Boolean {
        require(id > 0) { "Alert id must be positive." }
        require(expectedRevision > 0) { "Expected revision must be positive." }
        val deleted = dao.deleteIfRevisionMatches(id, expectedRevision) == 1
        if (deleted) notifyRulesChanged()
        return deleted
    }

    suspend fun claimTrigger(
        id: Long,
        revision: Long,
        observation: AlertObservation,
    ): Boolean {
        require(id > 0) { "Alert id must be positive." }
        require(revision > 0) { "Alert revision must be positive." }
        return dao.claimTrigger(id, revision, observation)
    }

    override suspend fun pendingTriggerEvents(): List<PriceAlertTriggerEvent> =
        dao.pendingTriggerEvents().map(PriceAlertTriggerEventEntity::toModel)

    override suspend fun updateDeliveryStatus(
        alertId: Long,
        deliveryStatus: PriceAlertDeliveryStatus,
    ): Boolean {
        require(alertId > 0) { "Alert id must be positive." }
        require(isTerminalDeliveryStatus(deliveryStatus)) {
            "Delivery status can only transition to DELIVERED or BLOCKED."
        }
        return dao.updateTriggerDeliveryStatus(alertId, deliveryStatus.name) == 1
    }

    suspend fun recordCheck(
        id: Long,
        revision: Long,
        result: AlertObservationResult,
        checkedAt: Instant,
    ): Boolean {
        require(id > 0) { "Alert id must be positive." }
        require(revision > 0) { "Alert revision must be positive." }
        return dao.recordCheck(id, revision, result, checkedAt)
    }

    private suspend fun transition(
        id: Long,
        expectedRevision: Long,
        from: PriceAlertStatus,
        to: PriceAlertStatus,
    ): Boolean {
        require(id > 0) { "Alert id must be positive." }
        require(expectedRevision > 0) { "Expected revision must be positive." }
        val changed = dao.transitionStatus(
            id = id,
            expectedRevision = expectedRevision,
            fromStatus = from.name,
            toStatus = to.name,
            updatedAt = clock(),
        ) == 1
        if (changed) notifyRulesChanged()
        return changed
    }

    private fun notifyRulesChanged() {
        runCatching(onRulesChanged)
    }
}

private data class TargetStorageFields(
    val targetKind: String,
    val targetIdentity: String,
    val provider: String?,
    val providerSymbol: String?,
    val expectedCurrency: String?,
    val symbol: String?,
    val assetType: String?,
    val expressionIdentity: String?,
    val expression: String?,
    val formulaOperands: List<PriceAlertFormulaOperandEntity>,
)

private fun PriceAlertTarget.toStorageFields(): TargetStorageFields =
    when (this) {
        is PriceAlertTarget.Market -> TargetStorageFields(
            targetKind = TARGET_KIND_MARKET,
            targetIdentity = canonicalTargetIdentity(this),
            provider = key.provider,
            providerSymbol = key.providerSymbol,
            expectedCurrency = expectedCurrency,
            symbol = symbol,
            assetType = assetType,
            expressionIdentity = null,
            expression = null,
            formulaOperands = emptyList(),
        )

        is PriceAlertTarget.Formula -> TargetStorageFields(
            targetKind = TARGET_KIND_FORMULA,
            targetIdentity = canonicalTargetIdentity(this),
            provider = null,
            providerSymbol = null,
            expectedCurrency = null,
            symbol = null,
            assetType = null,
            expressionIdentity = expressionIdentity,
            expression = expression,
            formulaOperands = operands.mapIndexed { index, operand ->
                PriceAlertFormulaOperandEntity(
                    alertId = 0L,
                    slot = index,
                    provider = operand.key.provider,
                    providerSymbol = operand.key.providerSymbol,
                    displayName = operand.displayName,
                    symbol = operand.symbol,
                    assetType = operand.assetType,
                )
            },
        )
    }

private fun PriceAlertWithRelations.toModel(): PriceAlert {
    val target = when (alert.targetKind) {
        TARGET_KIND_MARKET -> PriceAlertTarget.Market(
            key = com.example.folio.data.widget.MarketKey(
                provider = requireNotNull(alert.provider),
                providerSymbol = requireNotNull(alert.providerSymbol),
            ),
            expectedCurrency = requireNotNull(alert.expectedCurrency),
            displayName = alert.displayName,
            symbol = requireNotNull(alert.symbol),
            assetType = requireNotNull(alert.assetType),
        )

        TARGET_KIND_FORMULA -> PriceAlertTarget.Formula(
            displayName = alert.displayName,
            expression = requireNotNull(alert.expression),
            operands = formulaOperands.sortedBy(PriceAlertFormulaOperandEntity::slot).map { operand ->
                PriceAlertOperand(
                    key = com.example.folio.data.widget.MarketKey(
                        provider = operand.provider,
                        providerSymbol = operand.providerSymbol,
                    ),
                    displayName = operand.displayName,
                    symbol = operand.symbol,
                    assetType = operand.assetType,
                )
            },
        )

        else -> error("Unknown price alert target kind: ${alert.targetKind}")
    }
    return PriceAlert(
        id = alert.id,
        revision = alert.revision,
        status = PriceAlertStatus.valueOf(alert.status),
        target = target,
        condition = PriceAlertCondition.valueOf(alert.condition),
        threshold = alert.threshold,
        createdAt = alert.createdAt,
        updatedAt = alert.updatedAt,
        triggerEvent = triggerEvent?.toModel(),
        lastCheck = alert.toCheck(),
    )
}

private fun PriceAlertTriggerEventEntity.toModel() = PriceAlertTriggerEvent(
    alertId = alertId,
    originalRevision = originalRevision,
    observedValue = observedValue,
    targetValue = targetValue,
    unit = unit,
    quoteAt = quoteAt,
    triggeredAt = triggeredAt,
    deliveryStatus = PriceAlertDeliveryStatus.valueOf(deliveryStatus),
)

private const val TARGET_KIND_MARKET = "MARKET"
private const val TARGET_KIND_FORMULA = "FORMULA"
