package com.example.folio.data.alert

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.math.BigDecimal
import java.time.Instant

@Entity(
    tableName = "price_alert",
    indices = [
        Index(value = ["open_key"], unique = true),
        Index(value = ["status", "updated_at"]),
        Index(value = ["target_identity"]),
    ],
)
data class PriceAlertEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val revision: Long,
    val status: String,
    val condition: String,
    val threshold: BigDecimal,
    @ColumnInfo(name = "target_kind") val targetKind: String,
    @ColumnInfo(name = "target_identity") val targetIdentity: String,
    @ColumnInfo(name = "open_key") val openKey: String?,
    val provider: String?,
    @ColumnInfo(name = "provider_symbol") val providerSymbol: String?,
    @ColumnInfo(name = "expected_currency") val expectedCurrency: String?,
    @ColumnInfo(name = "display_name") val displayName: String,
    val symbol: String?,
    @ColumnInfo(name = "asset_type") val assetType: String?,
    @ColumnInfo(name = "expression_identity") val expressionIdentity: String?,
    val expression: String?,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
    @ColumnInfo(name = "last_checked_revision") val lastCheckedRevision: Long? = null,
    @ColumnInfo(name = "last_checked_at") val lastCheckedAt: Instant? = null,
    @ColumnInfo(name = "last_check_succeeded", defaultValue = "0") val lastCheckSucceeded: Boolean = false,
    @ColumnInfo(name = "last_wait_reason") val lastWaitReason: String? = null,
    @ColumnInfo(name = "last_observed_value") val lastObservedValue: BigDecimal? = null,
    @ColumnInfo(name = "last_observed_unit") val lastObservedUnit: String? = null,
    @ColumnInfo(name = "last_quote_at") val lastQuoteAt: Instant? = null,
)

internal fun PriceAlertEntity.toCheck(): PriceAlertCheck? {
    val revision = lastCheckedRevision ?: return null
    val checkedAt = lastCheckedAt ?: return null
    val observation = if (
        lastObservedValue != null &&
        lastObservedUnit != null &&
        lastQuoteAt != null
    ) {
        AlertObservationResult.Ready(
            value = lastObservedValue,
            unit = lastObservedUnit,
            quoteAt = lastQuoteAt,
        )
    } else {
        null
    }
    return PriceAlertCheck(
        revision = revision,
        checkedAt = checkedAt,
        succeeded = lastCheckSucceeded,
        observation = observation,
        waitReason = lastWaitReason?.let(AlertObservationWaitReason::valueOf),
    )
}

@Entity(
    tableName = "price_alert_formula_operand",
    primaryKeys = ["alert_id", "slot"],
    foreignKeys = [
        ForeignKey(
            entity = PriceAlertEntity::class,
            parentColumns = ["id"],
            childColumns = ["alert_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["provider", "provider_symbol"])],
)
data class PriceAlertFormulaOperandEntity(
    @ColumnInfo(name = "alert_id") val alertId: Long,
    val slot: Int,
    val provider: String,
    @ColumnInfo(name = "provider_symbol") val providerSymbol: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    val symbol: String,
    @ColumnInfo(name = "asset_type") val assetType: String,
)

@Entity(
    tableName = "price_alert_trigger_event",
    foreignKeys = [
        ForeignKey(
            entity = PriceAlertEntity::class,
            parentColumns = ["id"],
            childColumns = ["alert_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["delivery_status", "triggered_at"])],
)
data class PriceAlertTriggerEventEntity(
    @PrimaryKey @ColumnInfo(name = "alert_id") val alertId: Long,
    @ColumnInfo(name = "original_revision") val originalRevision: Long,
    @ColumnInfo(name = "observed_value") val observedValue: BigDecimal,
    @ColumnInfo(name = "target_value") val targetValue: BigDecimal,
    val unit: String,
    @ColumnInfo(name = "quote_at") val quoteAt: Instant,
    @ColumnInfo(name = "triggered_at") val triggeredAt: Instant,
    @ColumnInfo(name = "delivery_status") val deliveryStatus: String,
)

data class PriceAlertWithRelations(
    @Embedded val alert: PriceAlertEntity,
    @Relation(parentColumn = "id", entityColumn = "alert_id")
    val formulaOperands: List<PriceAlertFormulaOperandEntity>,
    @Relation(
        parentColumn = "id",
        entityColumn = "alert_id",
        entity = PriceAlertTriggerEventEntity::class,
    )
    val triggerEvent: PriceAlertTriggerEventEntity?,
)

sealed interface PriceAlertSaveStorageResult {
    data class Saved(val alert: PriceAlertWithRelations) : PriceAlertSaveStorageResult
    data class Existing(val alert: PriceAlertWithRelations) : PriceAlertSaveStorageResult
    data class Conflict(val current: PriceAlertWithRelations?) : PriceAlertSaveStorageResult
}

@Dao
interface PriceAlertDao {
    @Transaction
    @Query("SELECT * FROM price_alert ORDER BY created_at DESC, id DESC")
    fun observeAlerts(): Flow<List<PriceAlertWithRelations>>

    @Transaction
    @Query("SELECT * FROM price_alert WHERE status = 'ENABLED' ORDER BY created_at ASC, id ASC")
    suspend fun enabledAlerts(): List<PriceAlertWithRelations>

    @Transaction
    @Query("SELECT * FROM price_alert WHERE id = :id")
    suspend fun alertWithRelations(id: Long): PriceAlertWithRelations?

    @Query("SELECT * FROM price_alert WHERE id = :id")
    suspend fun alertEntity(id: Long): PriceAlertEntity?

    @Query("SELECT * FROM price_alert WHERE open_key = :openKey")
    suspend fun alertEntityByOpenKey(openKey: String): PriceAlertEntity?

    @Query(
        """UPDATE price_alert
            SET last_checked_revision = :revision, last_checked_at = :checkedAt,
                last_check_succeeded = :succeeded, last_wait_reason = :waitReason,
                last_observed_value = :observedValue, last_observed_unit = :observedUnit,
                last_quote_at = :quoteAt
            WHERE id = :id AND revision = :expectedRevision AND status = 'ENABLED'""",
    )
    suspend fun updateCheckIfCurrent(
        id: Long,
        expectedRevision: Long,
        revision: Long,
        checkedAt: Instant,
        succeeded: Boolean,
        waitReason: String?,
        observedValue: BigDecimal?,
        observedUnit: String?,
        quoteAt: Instant?,
    ): Int

    @Insert
    suspend fun insertAlert(alert: PriceAlertEntity): Long

    @Update
    suspend fun updateAlert(alert: PriceAlertEntity)

    @Insert
    suspend fun insertFormulaOperands(operands: List<PriceAlertFormulaOperandEntity>)

    @Query("DELETE FROM price_alert_formula_operand WHERE alert_id = :alertId")
    suspend fun clearFormulaOperands(alertId: Long)

    @Query(
        """UPDATE price_alert
            SET status = :toStatus, revision = revision + 1, updated_at = :updatedAt
            WHERE id = :id AND revision = :expectedRevision AND status = :fromStatus""",
    )
    suspend fun transitionStatus(
        id: Long,
        expectedRevision: Long,
        fromStatus: String,
        toStatus: String,
        updatedAt: Instant,
    ): Int

    @Query("DELETE FROM price_alert WHERE id = :id AND revision = :expectedRevision")
    suspend fun deleteIfRevisionMatches(id: Long, expectedRevision: Long): Int

    @Query(
        """UPDATE price_alert
            SET status = 'TRIGGERED', revision = revision + 1, open_key = NULL, updated_at = :updatedAt,
                last_checked_revision = :expectedRevision, last_checked_at = :updatedAt,
                last_check_succeeded = 1, last_wait_reason = NULL,
                last_observed_value = :observedValue, last_observed_unit = :unit, last_quote_at = :quoteAt
            WHERE id = :id AND revision = :expectedRevision AND status = 'ENABLED'""",
    )
    suspend fun markTriggered(
        id: Long,
        expectedRevision: Long,
        updatedAt: Instant,
        observedValue: BigDecimal,
        unit: String,
        quoteAt: Instant,
    ): Int

    @Insert
    suspend fun insertTriggerEvent(event: PriceAlertTriggerEventEntity)

    @Query("SELECT * FROM price_alert_trigger_event WHERE alert_id = :alertId")
    suspend fun triggerEvent(alertId: Long): PriceAlertTriggerEventEntity?

    @Query(
        """SELECT * FROM price_alert_trigger_event
            WHERE delivery_status = 'PENDING'
            ORDER BY triggered_at ASC, alert_id ASC""",
    )
    suspend fun pendingTriggerEvents(): List<PriceAlertTriggerEventEntity>

    @Query(
        """UPDATE price_alert_trigger_event
            SET delivery_status = :deliveryStatus
            WHERE alert_id = :alertId AND delivery_status = 'PENDING'""",
    )
    suspend fun updateTriggerDeliveryStatus(alertId: Long, deliveryStatus: String): Int

    @Transaction
    suspend fun saveAlert(
        candidate: PriceAlertEntity,
        formulaOperands: List<PriceAlertFormulaOperandEntity>,
        expectedRevision: Long?,
    ): PriceAlertSaveStorageResult {
        val current = if (candidate.id == 0L) null else alertEntity(candidate.id)
        if (candidate.id != 0L && current == null) {
            return PriceAlertSaveStorageResult.Conflict(current = null)
        }
        if (current != null &&
            (expectedRevision != current.revision || current.status == PriceAlertStatus.TRIGGERED.name)
        ) {
            return PriceAlertSaveStorageResult.Conflict(alertWithRelations(current.id))
        }

        val duplicate = candidate.openKey?.let { alertEntityByOpenKey(it) }
        if (duplicate != null && duplicate.id != candidate.id) {
            return PriceAlertSaveStorageResult.Existing(
                requireNotNull(alertWithRelations(duplicate.id)),
            )
        }

        val alertId = if (current == null) {
            val insertedId = insertAlert(
                candidate.copy(
                    id = 0,
                    revision = 1,
                    status = PriceAlertStatus.ENABLED.name,
                ),
            )
            if (formulaOperands.isNotEmpty()) {
                insertFormulaOperands(formulaOperands.map { it.copy(alertId = insertedId) })
            }
            insertedId
        } else {
            val updated = candidate.copy(
                id = current.id,
                revision = current.revision + 1,
                status = current.status,
                createdAt = current.createdAt,
                lastCheckedRevision = current.lastCheckedRevision.takeIf {
                    current.targetIdentity == candidate.targetIdentity
                },
                lastCheckedAt = current.lastCheckedAt.takeIf {
                    current.targetIdentity == candidate.targetIdentity
                },
                lastCheckSucceeded = current.lastCheckSucceeded &&
                    current.targetIdentity == candidate.targetIdentity,
                lastWaitReason = current.lastWaitReason.takeIf {
                    current.targetIdentity == candidate.targetIdentity
                },
                lastObservedValue = current.lastObservedValue.takeIf {
                    current.targetIdentity == candidate.targetIdentity
                },
                lastObservedUnit = current.lastObservedUnit.takeIf {
                    current.targetIdentity == candidate.targetIdentity
                },
                lastQuoteAt = current.lastQuoteAt.takeIf {
                    current.targetIdentity == candidate.targetIdentity
                },
            )
            updateAlert(updated)
            clearFormulaOperands(current.id)
            if (formulaOperands.isNotEmpty()) {
                insertFormulaOperands(formulaOperands.map { it.copy(alertId = current.id) })
            }
            current.id
        }
        return PriceAlertSaveStorageResult.Saved(requireNotNull(alertWithRelations(alertId)))
    }

    @Transaction
    suspend fun recordCheck(
        id: Long,
        expectedRevision: Long,
        result: AlertObservationResult,
        checkedAt: Instant,
    ): Boolean {
        val current = alertEntity(id) ?: return false
        if (current.status != PriceAlertStatus.ENABLED.name || current.revision != expectedRevision) {
            return false
        }

        val orderedResult = rejectOutOfOrderAlertObservation(result, current.toCheck())
        val ready = orderedResult as? AlertObservationResult.Ready
        val waiting = orderedResult as? AlertObservationResult.Waiting
        return updateCheckIfCurrent(
            id = id,
            expectedRevision = expectedRevision,
            revision = expectedRevision,
            checkedAt = checkedAt,
            succeeded = ready != null,
            waitReason = waiting?.reason?.name,
            observedValue = ready?.value ?: current.lastObservedValue,
            observedUnit = ready?.unit ?: current.lastObservedUnit,
            quoteAt = ready?.quoteAt ?: current.lastQuoteAt,
        ) == 1
    }

    @Transaction
    suspend fun claimTrigger(
        id: Long,
        expectedRevision: Long,
        observation: AlertObservation,
    ): Boolean {
        val current = alertEntity(id) ?: return false
        if (current.status != PriceAlertStatus.ENABLED.name || current.revision != expectedRevision) {
            return false
        }
        if (triggerEvent(id) != null) return false
        if (current.lastQuoteAt?.isAfter(observation.quoteAt) == true) return false

        val updatedRows = markTriggered(
            id = id,
            expectedRevision = expectedRevision,
            updatedAt = observation.triggeredAt,
            observedValue = observation.observedValue,
            unit = observation.unit,
            quoteAt = observation.quoteAt,
        )
        if (updatedRows != 1) return false

        insertTriggerEvent(
            PriceAlertTriggerEventEntity(
                alertId = id,
                originalRevision = expectedRevision,
                observedValue = observation.observedValue,
                targetValue = current.threshold,
                unit = observation.unit,
                quoteAt = observation.quoteAt,
                triggeredAt = observation.triggeredAt,
                deliveryStatus = PriceAlertDeliveryStatus.PENDING.name,
            ),
        )
        return true
    }
}
