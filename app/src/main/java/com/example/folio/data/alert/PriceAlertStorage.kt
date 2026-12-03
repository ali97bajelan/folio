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
)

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
            SET status = 'TRIGGERED', revision = revision + 1, open_key = NULL, updated_at = :updatedAt
            WHERE id = :id AND revision = :expectedRevision AND status = 'ENABLED'""",
    )
    suspend fun markTriggered(id: Long, expectedRevision: Long, updatedAt: Instant): Int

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

        val updatedRows = markTriggered(id, expectedRevision, observation.triggeredAt)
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
