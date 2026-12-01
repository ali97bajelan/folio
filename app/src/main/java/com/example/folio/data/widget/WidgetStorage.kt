package com.example.folio.data.widget

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import java.math.BigDecimal
import java.time.Instant

@Entity(tableName = "widget_configuration")
data class WidgetConfigurationEntity(
    @PrimaryKey @ColumnInfo(name = "app_widget_id") val appWidgetId: Int,
    val kind: String,
    val currency: String,
    @ColumnInfo(name = "hide_total") val hideTotal: Boolean,
    val revision: Long,
    @ColumnInfo(name = "retained_at") val retainedAt: Long? = null,
    @ColumnInfo(name = "refresh_interval_minutes", defaultValue = "60")
    val refreshIntervalMinutes: Int = 60,
)

@Entity(
    tableName = "widget_market_selection",
    foreignKeys = [
        ForeignKey(
            entity = WidgetConfigurationEntity::class,
            parentColumns = ["app_widget_id"],
            childColumns = ["app_widget_id"],
            onDelete = ForeignKey.CASCADE,
            onUpdate = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["app_widget_id"]),
        Index(value = ["provider", "provider_symbol"]),
        Index(value = ["app_widget_id", "provider", "provider_symbol"], unique = true),
    ],
)
data class WidgetMarketSelectionEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "selection_id") val selectionId: Long = 0,
    @ColumnInfo(name = "app_widget_id") val appWidgetId: Int,
    val position: Int,
    val provider: String,
    @ColumnInfo(name = "provider_symbol") val providerSymbol: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    val symbol: String,
    @ColumnInfo(name = "asset_type") val assetType: String,
    @ColumnInfo(name = "is_active", defaultValue = "1") val isActive: Boolean = true,
)

@Entity(
    tableName = "widget_formula_item",
    foreignKeys = [
        ForeignKey(
            entity = WidgetConfigurationEntity::class,
            parentColumns = ["app_widget_id"],
            childColumns = ["app_widget_id"],
            onDelete = ForeignKey.CASCADE,
            onUpdate = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["app_widget_id", "position"])],
)
data class WidgetFormulaItemEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "formula_id") val formulaId: Long = 0,
    @ColumnInfo(name = "app_widget_id") val appWidgetId: Int,
    val position: Int,
    val name: String,
    val expression: String,
    @ColumnInfo(name = "is_active", defaultValue = "1") val isActive: Boolean = true,
)

@Entity(
    tableName = "widget_formula_operand",
    primaryKeys = ["formula_id", "slot"],
    foreignKeys = [
        ForeignKey(
            entity = WidgetFormulaItemEntity::class,
            parentColumns = ["formula_id"],
            childColumns = ["formula_id"],
            onDelete = ForeignKey.CASCADE,
            onUpdate = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["provider", "provider_symbol"])],
)
data class WidgetFormulaOperandEntity(
    @ColumnInfo(name = "formula_id") val formulaId: Long,
    val slot: Int,
    val provider: String,
    @ColumnInfo(name = "provider_symbol") val providerSymbol: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    val symbol: String,
    @ColumnInfo(name = "asset_type") val assetType: String,
)

data class WidgetFormulaWithOperands(
    @Embedded val formula: WidgetFormulaItemEntity,
    @Relation(
        parentColumn = "formula_id",
        entityColumn = "formula_id",
    )
    val operands: List<WidgetFormulaOperandEntity>,
)

data class WidgetConfigurationWithItems(
    val configuration: WidgetConfigurationEntity,
    val selections: List<WidgetMarketSelectionEntity>,
    val formulas: List<WidgetFormulaWithOperands>,
)

@Entity(
    tableName = "widget_quote",
    primaryKeys = ["provider", "provider_symbol"],
)
data class WidgetQuoteEntity(
    val provider: String,
    @ColumnInfo(name = "provider_symbol") val providerSymbol: String,
    val price: BigDecimal?,
    val currency: String?,
    @ColumnInfo(name = "quote_at") val quoteAt: Instant?,
    @ColumnInfo(name = "last_success_at") val lastSuccessAt: Instant?,
    @ColumnInfo(name = "last_attempt_at") val lastAttemptAt: Instant?,
    val status: String,
    @ColumnInfo(name = "last_error") val lastError: String?,
    @ColumnInfo(name = "previous_price") val previousPrice: BigDecimal? = null,
    @ColumnInfo(name = "change_percent") val changePercent: BigDecimal? = null,
)

@Dao
interface WidgetDao {
    @Query("SELECT * FROM widget_configuration WHERE app_widget_id = :appWidgetId")
    suspend fun configurationEntity(appWidgetId: Int): WidgetConfigurationEntity?

    @Query("SELECT * FROM widget_configuration ORDER BY app_widget_id")
    suspend fun configurationEntities(): List<WidgetConfigurationEntity>

    @Query("SELECT * FROM widget_market_selection WHERE app_widget_id = :appWidgetId ORDER BY position")
    suspend fun selections(appWidgetId: Int): List<WidgetMarketSelectionEntity>

    @Transaction
    @Query("SELECT * FROM widget_formula_item WHERE app_widget_id = :appWidgetId ORDER BY position")
    suspend fun formulaItems(appWidgetId: Int): List<WidgetFormulaWithOperands>

    @Transaction
    suspend fun configuration(appWidgetId: Int): WidgetConfigurationWithItems? {
        val entity = configurationEntity(appWidgetId) ?: return null
        return WidgetConfigurationWithItems(
            configuration = entity,
            selections = selections(appWidgetId),
            formulas = formulaItems(appWidgetId),
        )
    }

    @Transaction
    suspend fun configurations(): List<WidgetConfigurationWithItems> =
        configurationEntities().map { entity ->
            WidgetConfigurationWithItems(
                configuration = entity,
                selections = selections(entity.appWidgetId),
                formulas = formulaItems(entity.appWidgetId),
            )
        }

    @Transaction
    suspend fun installedConfigurations(): List<WidgetConfigurationWithItems> =
        configurations().filter { it.configuration.retainedAt == null }

    @Transaction
    suspend fun retainedConfigurations(): List<WidgetConfigurationWithItems> =
        configurations().filter { it.configuration.retainedAt != null }

    @Transaction
    suspend fun latestRetainedAssetPriceConfiguration(): WidgetConfigurationWithItems? =
        retainedConfigurations()
            .filter { it.configuration.kind == WidgetKind.ASSET_PRICE.name }
            .maxWithOrNull(
                compareBy<WidgetConfigurationWithItems> {
                    it.configuration.retainedAt ?: Long.MIN_VALUE
                }.thenBy { it.configuration.appWidgetId },
            )

    @Query("SELECT app_widget_id FROM widget_formula_item WHERE formula_id = :formulaId")
    suspend fun formulaOwner(formulaId: Long): Int?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertConfiguration(configuration: WidgetConfigurationEntity)

    @Update
    suspend fun updateConfiguration(configuration: WidgetConfigurationEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSelections(selections: List<WidgetMarketSelectionEntity>)

    @Query("DELETE FROM widget_market_selection WHERE app_widget_id = :appWidgetId")
    suspend fun deleteSelections(appWidgetId: Int)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertFormulaItem(formula: WidgetFormulaItemEntity): Long

    @Update
    suspend fun updateFormulaItem(formula: WidgetFormulaItemEntity)

    @Query("DELETE FROM widget_formula_item WHERE formula_id = :formulaId")
    suspend fun deleteFormulaItem(formulaId: Long)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertFormulaOperands(operands: List<WidgetFormulaOperandEntity>)

    @Query("DELETE FROM widget_formula_operand WHERE formula_id = :formulaId")
    suspend fun deleteFormulaOperands(formulaId: Long)

    @Query("DELETE FROM widget_configuration WHERE app_widget_id IN (:appWidgetIds)")
    suspend fun deleteConfigurations(appWidgetIds: Set<Int>)

    @Query("UPDATE widget_configuration SET app_widget_id = :newId WHERE app_widget_id = :oldId")
    suspend fun updateConfigurationId(oldId: Int, newId: Int): Int

    @Query(
        """
        SELECT * FROM widget_quote
        WHERE provider = :provider AND provider_symbol = :providerSymbol
        """,
    )
    suspend fun quote(provider: String, providerSymbol: String): WidgetQuoteEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putQuote(quote: WidgetQuoteEntity)

    @Query(
        """
        DELETE FROM widget_quote
        WHERE NOT EXISTS (
            SELECT 1 FROM widget_market_selection
            WHERE widget_market_selection.provider = widget_quote.provider
              AND widget_market_selection.provider_symbol = widget_quote.provider_symbol
        )
        AND NOT EXISTS (
            SELECT 1 FROM widget_formula_operand
            WHERE widget_formula_operand.provider = widget_quote.provider
              AND widget_formula_operand.provider_symbol = widget_quote.provider_symbol
        )
        """,
    )
    suspend fun deleteUnreferencedQuotes()

    @Transaction
    suspend fun saveConfiguration(candidate: WidgetConfiguration): WidgetConfigurationWithItems {
        candidate.validate()
        val current = configuration(candidate.appWidgetId)
        val currentConfiguration = current?.configuration
        val existingFormulaRows = current?.formulas.orEmpty().associateBy { it.formula.formulaId }
        val candidateFormulas = candidate.items.filterIsInstance<WatchItem.Formula>()
        val requestedFormulaIds = candidateFormulas.mapNotNull { it.formulaId.takeIf { id -> id > 0L } }
        require(requestedFormulaIds.size == requestedFormulaIds.toSet().size) {
            "A formula id can only appear once in the item list."
        }
        for (formulaId in requestedFormulaIds) {
            require(formulaId in existingFormulaRows) {
                val ownerId = formulaOwner(formulaId)
                if (ownerId == null) {
                    "Formula id $formulaId does not belong to this widget."
                } else {
                    "Formula id $formulaId belongs to widget $ownerId."
                }
            }
        }

        val savedConfiguration = WidgetConfigurationEntity(
            appWidgetId = candidate.appWidgetId,
            kind = candidate.kind.name,
            currency = candidate.currency,
            hideTotal = candidate.hideTotal,
            revision = Math.addExact(currentConfiguration?.revision ?: 0L, 1L),
            retainedAt = candidate.retainedAt,
            refreshIntervalMinutes = candidate.refreshIntervalMinutes,
        )
        if (currentConfiguration == null) {
            insertConfiguration(savedConfiguration)
        } else {
            updateConfiguration(savedConfiguration)
        }

        val oldSelections = current?.selections.orEmpty().associateBy {
            MarketKey(it.provider, it.providerSymbol)
        }
        val newSelections = candidate.items.mapIndexedNotNull { position, item ->
            val marketItem = item as? WatchItem.Market ?: return@mapIndexedNotNull null
            val market = marketItem.selection
            WidgetMarketSelectionEntity(
                selectionId = oldSelections[market.key]?.selectionId ?: 0L,
                appWidgetId = candidate.appWidgetId,
                position = position,
                provider = market.key.provider,
                providerSymbol = market.key.providerSymbol,
                displayName = market.displayName,
                symbol = market.symbol,
                assetType = market.assetType,
                isActive = marketItem.isActive,
            )
        }
        deleteSelections(candidate.appWidgetId)
        if (newSelections.isNotEmpty()) insertSelections(newSelections)

        val desiredFormulaIds = requestedFormulaIds.toSet()
        for (formulaId in existingFormulaRows.keys.filterNot { it in desiredFormulaIds }) {
            deleteFormulaItem(formulaId)
        }
        candidate.items.forEachIndexed { position, item ->
            if (item !is WatchItem.Formula) return@forEachIndexed
            val formulaEntity = WidgetFormulaItemEntity(
                formulaId = item.formulaId,
                appWidgetId = candidate.appWidgetId,
                position = position,
                name = item.name,
                expression = item.expression,
                isActive = item.isActive,
            )
            val formulaId = if (item.formulaId == 0L) {
                insertFormulaItem(formulaEntity)
            } else {
                updateFormulaItem(formulaEntity)
                item.formulaId
            }
            deleteFormulaOperands(formulaId)
            insertFormulaOperands(
                item.operands.mapIndexed { index, selection ->
                    WidgetFormulaOperandEntity(
                        formulaId = formulaId,
                        slot = index + 1,
                        provider = selection.key.provider,
                        providerSymbol = selection.key.providerSymbol,
                        displayName = selection.displayName,
                        symbol = selection.symbol,
                        assetType = selection.assetType,
                    )
                },
            )
        }

        deleteUnreferencedQuotes()
        return requireNotNull(configuration(candidate.appWidgetId))
    }

    @Transaction
    suspend fun marketWatchSnapshot(appWidgetId: Int): MarketWatchSnapshot? {
        val savedConfiguration = configuration(appWidgetId)?.toModel() ?: return null
        val cachedQuotes = savedConfiguration.quoteKeys.mapNotNull { key ->
            quote(key.provider, key.providerSymbol)?.toModel()?.let { key to it }
        }.toMap()
        return MarketWatchSnapshot(savedConfiguration, cachedQuotes)
    }

    @Transaction
    suspend fun setTotalHidden(appWidgetId: Int, hidden: Boolean): WidgetConfigurationWithItems {
        val current = configuration(appWidgetId)
            ?: throw IllegalStateException("No widget configuration exists for id $appWidgetId.")
        check(current.configuration.kind == WidgetKind.PORTFOLIO.name) {
            "Only portfolio widgets have a hide-total setting."
        }
        if (current.configuration.hideTotal == hidden) return current

        updateConfiguration(
            current.configuration.copy(
                hideTotal = hidden,
                revision = Math.addExact(current.configuration.revision, 1L),
            ),
        )
        return requireNotNull(configuration(appWidgetId))
    }

    @Transaction
    suspend fun removeConfigurationsAndPrune(appWidgetIds: Set<Int>) {
        if (appWidgetIds.isEmpty()) return
        deleteConfigurations(appWidgetIds)
        deleteUnreferencedQuotes()
    }

    @Transaction
    suspend fun retainDeletedWidgets(appWidgetIds: Set<Int>, retainedAt: Long) {
        if (appWidgetIds.isEmpty()) return
        for (appWidgetId in appWidgetIds) {
            val current = configuration(appWidgetId)?.toModel() ?: continue
            if (current.kind == WidgetKind.ASSET_PRICE) {
                val inactiveItems = current.items.map { item ->
                    when (item) {
                        is WatchItem.Market -> item.copy(isActive = false)
                        is WatchItem.Formula -> item.copy(isActive = false)
                    }
                }
                if (current.retainedAt == null || current.items.any(WatchItem::isActive)) {
                    saveConfiguration(
                        current.copy(
                            items = inactiveItems,
                            retainedAt = current.retainedAt ?: retainedAt,
                        ),
                    )
                }
            } else {
                deleteConfigurations(setOf(appWidgetId))
            }
        }
        deleteUnreferencedQuotes()
    }

    @Transaction
    suspend fun restoreRetainedWidgets(appWidgetIds: Set<Int>) {
        if (appWidgetIds.isEmpty()) return
        for (appWidgetId in appWidgetIds) {
            val current = configuration(appWidgetId)?.toModel() ?: continue
            if (current.kind == WidgetKind.ASSET_PRICE && current.retainedAt != null) {
                saveConfiguration(current.copy(retainedAt = null))
            }
        }
    }

    @Transaction
    suspend fun storeQuote(incoming: WidgetQuoteEntity) {
        val previous = quote(incoming.provider, incoming.providerSymbol)?.toModel()
        val updated = mergeWidgetQuote(previous, incoming.toModel()) ?: return
        putQuote(updated.toEntity())
    }

    @Transaction
    suspend fun storeQuoteIfConfigurationCurrent(
        appWidgetId: Int,
        expectedRevision: Long,
        savedKey: MarketKey,
        incoming: WidgetQuoteEntity,
    ): Boolean {
        val current = configuration(appWidgetId) ?: return false
        val stillReferenced = current.selections.any {
            it.provider == savedKey.provider && it.providerSymbol == savedKey.providerSymbol
        } || current.formulas.any { formula ->
            formula.operands.any {
                it.provider == savedKey.provider && it.providerSymbol == savedKey.providerSymbol
            }
        }
        if (
            current.configuration.kind != WidgetKind.ASSET_PRICE.name ||
            current.configuration.revision != expectedRevision ||
            !stillReferenced
        ) {
            return false
        }
        storeQuote(incoming)
        return true
    }

    @Transaction
    suspend fun remapConfigurationIds(oldToNew: Map<Int, Int>) {
        if (oldToNew.isEmpty()) return
        require(oldToNew.keys.all { it > 0 } && oldToNew.values.all { it > 0 }) {
            "Widget ids must be positive."
        }

        val existingConfigurations = configurationEntities().associateBy(WidgetConfigurationEntity::appWidgetId)
        val existingIds = existingConfigurations.keys
        val mappings = oldToNew.filter { (oldId, newId) ->
            oldId in existingIds && oldId != newId
        }
        if (mappings.isEmpty()) return

        require(mappings.values.size == mappings.values.toSet().size) {
            "Restored widget ids must be unique."
        }
        val destinationsOccupiedByUnmappedRows = mappings.values.toSet() intersect (existingIds - mappings.keys)
        val retainedDestinations = destinationsOccupiedByUnmappedRows
            .filterTo(mutableSetOf()) { existingConfigurations[it]?.retainedAt != null }
        val occupiedByInstalledConfigurations = destinationsOccupiedByUnmappedRows - retainedDestinations
        require(occupiedByInstalledConfigurations.isEmpty()) {
            "A restored widget id is already assigned to an unrelated configuration."
        }

        val idsToMoveAside = mappings.keys + retainedDestinations
        val reservedIds = existingIds + mappings.values
        var nextTemporaryId = -1
        val temporaryIds = idsToMoveAside.associateWith {
            while (nextTemporaryId in reservedIds) nextTemporaryId--
            check(nextTemporaryId < 0) { "Unable to allocate a temporary widget id." }
            nextTemporaryId--
        }

        for ((oldId, temporaryId) in temporaryIds) {
            check(updateConfigurationId(oldId, temporaryId) == 1) {
                "Widget configuration disappeared during ID remapping."
            }
        }
        for ((oldId, newId) in mappings) {
            val temporaryId = requireNotNull(temporaryIds[oldId])
            check(updateConfigurationId(temporaryId, newId) == 1) {
                "Widget configuration disappeared during ID remapping."
            }
        }
        // Retained presets that occupied restored IDs remain stored under their unused negative IDs.
    }
}

internal fun WidgetConfigurationWithItems.toModel(): WidgetConfiguration {
    val orderedItems = buildList<Pair<Int, WatchItem>> {
        selections.forEach { selection ->
            add(selection.position to WatchItem.Market(selection.toModel(), selection.isActive))
        }
        formulas.forEach { formula ->
            add(
                formula.formula.position to WatchItem.Formula(
                    formulaId = formula.formula.formulaId,
                    name = formula.formula.name,
                    expression = formula.formula.expression,
                    operands = formula.operands.sortedBy(WidgetFormulaOperandEntity::slot)
                        .map(WidgetFormulaOperandEntity::toModel),
                    isActive = formula.formula.isActive,
                ),
            )
        }
    }.sortedBy { it.first }.map { it.second }

    return WidgetConfiguration(
        appWidgetId = configuration.appWidgetId,
        kind = WidgetKind.valueOf(configuration.kind),
        currency = configuration.currency,
        hideTotal = configuration.hideTotal,
        items = orderedItems,
        revision = configuration.revision,
        retainedAt = configuration.retainedAt,
        refreshIntervalMinutes = configuration.refreshIntervalMinutes,
    )
}

internal fun WidgetMarketSelectionEntity.toModel(): MarketSelection =
    MarketSelection(
        key = MarketKey(provider, providerSymbol),
        displayName = displayName,
        symbol = symbol,
        assetType = assetType,
        selectionId = selectionId,
    )

internal fun WidgetFormulaOperandEntity.toModel(): MarketSelection =
    MarketSelection(
        key = MarketKey(provider, providerSymbol),
        displayName = displayName,
        symbol = symbol,
        assetType = assetType,
    )

internal fun WidgetQuoteEntity.toModel(): WidgetQuote =
    WidgetQuote(
        key = MarketKey(provider, providerSymbol),
        price = price,
        currency = currency,
        quoteAt = quoteAt,
        lastSuccessAt = lastSuccessAt,
        lastAttemptAt = lastAttemptAt,
        status = QuoteStatus.valueOf(status),
        lastError = lastError,
        previousPrice = previousPrice,
        changePercent = changePercent,
    )

internal fun WidgetQuote.toEntity(): WidgetQuoteEntity =
    WidgetQuoteEntity(
        provider = key.provider,
        providerSymbol = key.providerSymbol,
        price = price,
        currency = currency,
        quoteAt = quoteAt,
        lastSuccessAt = lastSuccessAt,
        lastAttemptAt = lastAttemptAt,
        status = status.name,
        lastError = lastError,
        previousPrice = previousPrice,
        changePercent = changePercent,
    )
