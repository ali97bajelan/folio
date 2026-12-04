package com.example.folio.data.alert

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.folio.PortfolioCodes
import com.example.folio.data.local.PortfolioDatabase
import com.example.folio.data.widget.MarketKey
import com.example.folio.data.widget.MarketSelection
import com.example.folio.data.widget.WatchItem
import com.example.folio.data.widget.WidgetConfiguration
import com.example.folio.data.widget.WidgetKind
import com.example.folio.data.widget.WidgetRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class PriceAlertRepositoryTest {
    private val now = Instant.parse("2026-12-03T10:00:00Z")
    private lateinit var database: PortfolioDatabase
    private lateinit var repository: PriceAlertRepository

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            PortfolioDatabase::class.java,
        ).allowMainThreadQueries().build()
        repository = PriceAlertRepository(database.alertDao()) { now }
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun decimal_equivalent_open_rules_return_the_existing_alert() = runBlocking {
        val first = repository.save(draft(threshold = "100.0"))
        val firstAlert = assertSaved(first)

        val second = repository.save(draft(threshold = "100.00"))

        assertTrue(second is SaveAlertResult.Existing)
        assertEquals(firstAlert.id, (second as SaveAlertResult.Existing).alert.id)
        assertEquals(1, repository.enabledAlerts().size)
    }

    @Test
    fun opposite_directions_are_distinct_open_rules() = runBlocking {
        val above = repository.save(draft(condition = PriceAlertCondition.AT_OR_ABOVE))
        val below = repository.save(draft(condition = PriceAlertCondition.AT_OR_BELOW))

        assertTrue(above is SaveAlertResult.Saved)
        assertTrue(below is SaveAlertResult.Saved)
        assertNotEquals(
            (above as SaveAlertResult.Saved).alert.id,
            (below as SaveAlertResult.Saved).alert.id,
        )
        assertEquals(2, repository.enabledAlerts().size)
    }

    @Test
    fun market_and_formula_aliases_resolve_to_one_saved_target() = runBlocking {
        val firstMarket = assertSaved(repository.save(draft(target = marketTarget("BTCUSDT"))))
        val marketAlias = repository.save(draft(target = marketTarget("BTC-USDT")))

        assertTrue(marketAlias is SaveAlertResult.Existing)
        assertEquals(firstMarket.id, (marketAlias as SaveAlertResult.Existing).alert.id)
        assertEquals("BTC-USDT", (firstMarket.target as PriceAlertTarget.Market).key.providerSymbol)

        val compact = MarketSelection(
            key = MarketKey(PortfolioCodes.NOBITEX, "BTCUSDT"),
            displayName = "Bitcoin",
            symbol = "BTC",
            assetType = PortfolioCodes.CRYPTO,
        )
        val dashed = compact.copy(key = MarketKey(PortfolioCodes.NOBITEX, "BTC-USDT"))
        val firstFormula = assertSaved(
            repository.save(draft(target = formulaTarget("@1 * 2", "BTC doubled", compact))),
        )
        val formulaAlias = repository.save(
            draft(target = formulaTarget("@1*2", "Renamed formula", dashed)),
        )

        assertTrue(formulaAlias is SaveAlertResult.Existing)
        assertEquals(firstFormula.id, (formulaAlias as SaveAlertResult.Existing).alert.id)
        assertEquals(
            "BTC-USDT",
            ((firstFormula.target as PriceAlertTarget.Formula).operands.single()).key.providerSymbol,
        )
    }

    @Test
    fun formula_snapshot_survives_widget_edits_and_removal() = runBlocking {
        val market = MarketSelection(
            key = MarketKey(PortfolioCodes.NOBITEX, "BTCUSDT"),
            displayName = "Bitcoin",
            symbol = "BTC",
            assetType = PortfolioCodes.CRYPTO,
        )
        val originalFormula = WatchItem.Formula(
            formulaId = 0,
            name = "BTC value",
            expression = "@1 * 2",
            operands = listOf(market),
        )
        val widgets = WidgetRepository(database.widgetDao())
        widgets.save(
            WidgetConfiguration(
                appWidgetId = 42,
                kind = WidgetKind.ASSET_PRICE,
                currency = PortfolioCodes.IRT,
                hideTotal = false,
                items = listOf(originalFormula),
                revision = 0,
            ),
        )

        val target = formulaTarget("@1 * 2", "BTC value", market)
        val saved = assertSaved(repository.save(draft(target = target)))
        val persistedTarget = target.canonicalized()

        widgets.save(
            WidgetConfiguration(
                appWidgetId = 42,
                kind = WidgetKind.ASSET_PRICE,
                currency = PortfolioCodes.IRT,
                hideTotal = false,
                items = listOf(originalFormula.copy(expression = "@1 * 3")),
                revision = 1,
            ),
        )
        assertEquals(persistedTarget, repository.enabledAlerts().single { it.id == saved.id }.target)

        widgets.remove(setOf(42))
        assertEquals(persistedTarget, repository.enabledAlerts().single { it.id == saved.id }.target)
    }

    @Test
    fun delivery_status_is_terminal_after_the_first_result() = runBlocking {
        val saved = assertSaved(repository.save(draft()))
        val observation = AlertObservation(
            observedValue = BigDecimal("101"),
            unit = "USDT",
            quoteAt = now.minusSeconds(30),
            triggeredAt = now,
        )
        assertTrue(repository.claimTrigger(saved.id, saved.revision, observation))

        assertTrue(repository.updateDeliveryStatus(saved.id, PriceAlertDeliveryStatus.DELIVERED))
        assertFalse(repository.updateDeliveryStatus(saved.id, PriceAlertDeliveryStatus.BLOCKED))

        val pendingDestinationRejected = try {
            repository.updateDeliveryStatus(saved.id, PriceAlertDeliveryStatus.PENDING)
            false
        } catch (_: IllegalArgumentException) {
            true
        }
        assertTrue(pendingDestinationRejected)

        val event = requireNotNull(
            repository.observeAlerts().first().single { it.id == saved.id }.triggerEvent,
        )
        assertEquals(PriceAlertDeliveryStatus.DELIVERED, event.deliveryStatus)
        assertTrue(repository.pendingTriggerEvents().isEmpty())
    }

    @Test
    fun duplicate_trigger_claims_create_one_immutable_event() = runBlocking {
        val saved = assertSaved(repository.save(draft()))
        val observation = AlertObservation(
            observedValue = BigDecimal("101.25"),
            unit = "USDT",
            quoteAt = now.minusSeconds(30),
            triggeredAt = now,
        )

        assertTrue(repository.claimTrigger(saved.id, saved.revision, observation))
        assertFalse(repository.claimTrigger(saved.id, saved.revision, observation))

        val triggered = repository.observeAlerts().first().single { it.id == saved.id }
        assertEquals(PriceAlertStatus.TRIGGERED, triggered.status)
        assertEquals(2, triggered.revision)
        val event = requireNotNull(triggered.triggerEvent)
        assertEquals(saved.revision, event.originalRevision)
        assertEquals(BigDecimal("101.25"), event.observedValue)
        assertEquals(BigDecimal("100"), event.targetValue)
        assertEquals("USDT", event.unit)
        assertEquals(now.minusSeconds(30), event.quoteAt)
        assertEquals(now, event.triggeredAt)
        assertEquals(PriceAlertDeliveryStatus.PENDING, event.deliveryStatus)

        val editResult = repository.save(
            PriceAlertDraft(
                target = saved.target,
                condition = saved.condition,
                threshold = BigDecimal("99"),
                id = saved.id,
                expectedRevision = triggered.revision,
            ),
        )
        assertTrue(editResult is SaveAlertResult.Conflict)
        assertFalse(repository.resume(saved.id, triggered.revision))
        assertEquals(event, repository.observeAlerts().first().single { it.id == saved.id }.triggerEvent)

        val setAgain = assertSaved(repository.save(draft(target = saved.target)))
        assertNotEquals(saved.id, setAgain.id)
        assertEquals(event, repository.observeAlerts().first().single { it.id == saved.id }.triggerEvent)
    }

    private fun draft(
        threshold: String = "100",
        condition: PriceAlertCondition = PriceAlertCondition.AT_OR_ABOVE,
        target: PriceAlertTarget = marketTarget(),
    ) = PriceAlertDraft(
        target = target,
        condition = condition,
        threshold = BigDecimal(threshold),
    )

    private fun marketTarget(providerSymbol: String = "BTCUSDT") = PriceAlertTarget.Market(
        key = MarketKey(PortfolioCodes.NOBITEX, providerSymbol),
        expectedCurrency = PortfolioCodes.USDT,
        displayName = "Bitcoin",
        symbol = "BTC",
        assetType = PortfolioCodes.CRYPTO,
    )

    private fun formulaTarget(
        expression: String,
        name: String,
        market: MarketSelection,
    ) = PriceAlertTarget.Formula(
        displayName = name,
        expression = expression,
        operands = listOf(
            PriceAlertOperand(
                key = market.key,
                displayName = market.displayName,
                symbol = market.symbol,
                assetType = market.assetType,
            ),
        ),
    )

    private fun assertSaved(result: SaveAlertResult): PriceAlert =
        (result as SaveAlertResult.Saved).alert
}
