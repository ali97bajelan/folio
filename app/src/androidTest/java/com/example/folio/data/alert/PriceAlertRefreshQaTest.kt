package com.example.folio.data.alert

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.folio.PortfolioCodes
import com.example.folio.data.local.PortfolioDatabase
import com.example.folio.data.network.DeterministicNobitexQuoteFixture
import com.example.folio.data.network.MarketRefreshOperation
import com.example.folio.data.widget.MarketKey
import com.example.folio.data.widget.WidgetRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PriceAlertRefreshQaTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val databaseName = "price-alert-qa-${UUID.randomUUID()}.db"
    private val createdAt = Instant.now()
    private lateinit var database: PortfolioDatabase
    private lateinit var repository: PriceAlertRepository

    @Before
    fun setUp() {
        database = openDatabase()
        repository = PriceAlertRepository(database.alertDao()) { createdAt }
    }

    @After
    fun tearDown() {
        if (::database.isInitialized) database.close()
        context.deleteDatabase(databaseName)
    }

    @Test
    fun deterministic_market_and_formula_sequences_trigger_and_survive_database_reopen() = runBlocking {
        val bitcoin = MarketKey(PortfolioCodes.NOBITEX, "BTC-USDT")
        val ethereum = MarketKey(PortfolioCodes.NOBITEX, "ETH-USDT")
        val marketAlert = assertSaved(
            repository.save(
                PriceAlertDraft(
                    target = marketTarget(bitcoin),
                    condition = PriceAlertCondition.AT_OR_ABOVE,
                    threshold = BigDecimal("100"),
                ),
            ),
        )
        val formulaAlert = assertSaved(
            repository.save(
                PriceAlertDraft(
                    target = formulaTarget(bitcoin, ethereum),
                    condition = PriceAlertCondition.AT_OR_ABOVE,
                    threshold = BigDecimal("150"),
                ),
            ),
        )
        val operation = operation(
            DeterministicNobitexQuoteFixture(
                mapOf(
                    bitcoin to listOf(
                        DeterministicNobitexQuoteFixture.QuoteStep.Price("99"),
                        DeterministicNobitexQuoteFixture.QuoteStep.Price("100"),
                    ),
                    ethereum to listOf(
                        DeterministicNobitexQuoteFixture.QuoteStep.Price("49"),
                        DeterministicNobitexQuoteFixture.QuoteStep.Price("50"),
                    ),
                ),
            ),
        )

        withContext(Dispatchers.IO) { operation.refresh() }
        assertEquals(PriceAlertStatus.ENABLED, repository.alert(marketAlert.id)?.status)
        assertEquals(PriceAlertStatus.ENABLED, repository.alert(formulaAlert.id)?.status)

        withContext(Dispatchers.IO) { operation.refresh() }
        val triggered = repository.observeAlerts().first().associateBy(PriceAlert::id)
        assertEquals(PriceAlertStatus.TRIGGERED, triggered.getValue(marketAlert.id).status)
        assertEquals(PriceAlertStatus.TRIGGERED, triggered.getValue(formulaAlert.id).status)
        assertEquals(BigDecimal("100"), triggered.getValue(marketAlert.id).triggerEvent?.observedValue)
        assertEquals(BigDecimal("150"), triggered.getValue(formulaAlert.id).triggerEvent?.observedValue)

        database.close()
        database = openDatabase()
        repository = PriceAlertRepository(database.alertDao()) { createdAt }
        val reopened = repository.observeAlerts().first().associateBy(PriceAlert::id)

        assertEquals(2, repository.pendingTriggerEvents().size)
        assertEquals(BigDecimal("100"), reopened.getValue(marketAlert.id).triggerEvent?.observedValue)
        assertEquals(BigDecimal("150"), reopened.getValue(formulaAlert.id).triggerEvent?.observedValue)
    }

    @Test
    fun unavailable_formula_operand_is_recorded_without_triggering() = runBlocking {
        val bitcoin = MarketKey(PortfolioCodes.NOBITEX, "BTC-USDT")
        val ethereum = MarketKey(PortfolioCodes.NOBITEX, "ETH-USDT")
        val saved = assertSaved(
            repository.save(
                PriceAlertDraft(
                    target = formulaTarget(bitcoin, ethereum),
                    condition = PriceAlertCondition.AT_OR_ABOVE,
                    threshold = BigDecimal("150"),
                ),
            ),
        )
        val operation = operation(
            DeterministicNobitexQuoteFixture(
                mapOf(
                    bitcoin to listOf(DeterministicNobitexQuoteFixture.QuoteStep.Price("100")),
                    ethereum to listOf(DeterministicNobitexQuoteFixture.QuoteStep.Unavailable),
                ),
            ),
        )

        withContext(Dispatchers.IO) { operation.refresh() }

        val checked = requireNotNull(repository.alert(saved.id))
        assertEquals(PriceAlertStatus.ENABLED, checked.status)
        assertNull(checked.triggerEvent)
        val lastCheck = requireNotNull(checked.lastCheck)
        assertFalse(lastCheck.succeeded)
        assertEquals(AlertObservationWaitReason.QUOTE_FAILED, lastCheck.waitReason)
    }

    private fun operation(fixture: DeterministicNobitexQuoteFixture) = MarketRefreshOperation(
        database = database,
        widgetRepository = WidgetRepository(database.widgetDao()),
        quoteClient = fixture.marketQuoteClient(),
        priceAlertRepository = repository,
    )

    private fun openDatabase(): PortfolioDatabase =
        Room.databaseBuilder(context, PortfolioDatabase::class.java, databaseName).build()

    private fun marketTarget(key: MarketKey) = PriceAlertTarget.Market(
        key = key,
        expectedCurrency = PortfolioCodes.USDT,
        displayName = key.providerSymbol.substringBefore('-'),
        symbol = key.providerSymbol.substringBefore('-'),
        assetType = PortfolioCodes.CRYPTO,
    )

    private fun formulaTarget(first: MarketKey, second: MarketKey) = PriceAlertTarget.Formula(
        displayName = "BTC plus ETH",
        expression = "@1 + @2",
        operands = listOf(first, second).map { key ->
            PriceAlertOperand(
                key = key,
                displayName = key.providerSymbol.substringBefore('-'),
                symbol = key.providerSymbol.substringBefore('-'),
                assetType = PortfolioCodes.CRYPTO,
            )
        },
    )

    private fun assertSaved(result: SaveAlertResult): PriceAlert =
        (result as SaveAlertResult.Saved).alert
}
