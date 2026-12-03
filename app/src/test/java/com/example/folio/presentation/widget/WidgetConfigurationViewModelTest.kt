package com.example.folio.presentation.widget

import androidx.lifecycle.SavedStateHandle
import com.example.folio.PortfolioCodes
import com.example.folio.data.widget.MarketKey
import com.example.folio.data.widget.MarketSelection
import com.example.folio.data.network.PriceResult
import com.example.folio.data.widget.WidgetConfiguration
import com.example.folio.data.widget.WidgetDao
import com.example.folio.data.widget.WidgetKind
import com.example.folio.data.widget.WatchItem
import com.example.folio.data.widget.WidgetQuoteEntity
import com.example.folio.data.widget.WidgetRepository
import com.example.folio.data.widget.WidgetConfigurationEntity
import com.example.folio.data.widget.WidgetConfigurationWithItems
import com.example.folio.data.widget.WidgetFormulaItemEntity
import com.example.folio.data.widget.WidgetFormulaOperandEntity
import com.example.folio.data.widget.WidgetFormulaWithOperands
import com.example.folio.data.widget.WidgetMarketSelectionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

class WidgetConfigurationViewModelTest {
    @Test
    fun portfolio_draft_restores_currency_and_visibility() {
        val savedState = SavedStateHandle()
        val viewModel = WidgetConfigurationViewModel(WidgetRepository(EmptyWidgetDao), savedState)

        viewModel.initialize(appWidgetId = 12, kind = WidgetKind.PORTFOLIO, existing = null)
        viewModel.updateCurrency(PortfolioCodes.USD)
        viewModel.updateHideTotal(true)

        val restored = WidgetConfigurationViewModel(WidgetRepository(EmptyWidgetDao), savedState)
        restored.initialize(appWidgetId = 12, kind = WidgetKind.PORTFOLIO, existing = null)

        assertEquals(PortfolioCodes.USD, restored.state.value.currency)
        assertTrue(restored.state.value.hideTotal)
        assertTrue(restored.state.value.canSave)
    }

    @Test
    fun price_draft_restores_provider_query_and_identifier_until_selection_is_validated() {
        val savedState = SavedStateHandle()
        val viewModel = WidgetConfigurationViewModel(WidgetRepository(EmptyWidgetDao), savedState)

        viewModel.initialize(appWidgetId = 19, kind = WidgetKind.ASSET_PRICE, existing = null)
        viewModel.updateAssetType(PortfolioCodes.GOLD)
        viewModel.updateProvider(PortfolioCodes.RAHAVARD)
        viewModel.updateQuery("gold")
        viewModel.updateProviderSymbol("123456")
        assertFalse(viewModel.state.value.canSave)

        val restored = WidgetConfigurationViewModel(WidgetRepository(EmptyWidgetDao), savedState)
        restored.initialize(appWidgetId = 19, kind = WidgetKind.ASSET_PRICE, existing = null)

        assertEquals(PortfolioCodes.RAHAVARD, restored.state.value.provider)
        assertEquals("gold", restored.state.value.query)
        assertEquals("123456", restored.state.value.providerSymbol)
        assertNull(restored.state.value.market)
        assertFalse(restored.state.value.canSave)

        restored.updateMarketSelection(
            MarketSelection(
                key = MarketKey(PortfolioCodes.RAHAVARD, "123456"),
                displayName = "Gold",
                symbol = "XAU",
                assetType = PortfolioCodes.GOLD,
            ),
        )
        assertFalse(restored.state.value.canSave)
        restored.addPendingMarket()
        assertTrue(restored.state.value.canSave)
        assertEquals(1, restored.state.value.markets.size)
    }

    @Test
    fun selected_markets_restore_in_order_and_canonical_duplicates_are_ignored() {
        val savedState = SavedStateHandle()
        val viewModel = WidgetConfigurationViewModel(WidgetRepository(EmptyWidgetDao), savedState)
        viewModel.initialize(appWidgetId = 22, kind = WidgetKind.ASSET_PRICE, existing = null)

        val bitcoin = MarketSelection(
            key = MarketKey(PortfolioCodes.NOBITEX, "BTCUSDT"),
            displayName = "Bitcoin",
            symbol = "BTC",
            assetType = PortfolioCodes.CRYPTO,
        )
        val ethereum = MarketSelection(
            key = MarketKey(PortfolioCodes.NOBITEX, "ETHUSDT"),
            displayName = "Ethereum",
            symbol = "ETH",
            assetType = PortfolioCodes.CRYPTO,
        )
        viewModel.updateMarketSelection(bitcoin)
        viewModel.addPendingMarket()
        viewModel.updateMarketSelection(bitcoin.copy(key = MarketKey(PortfolioCodes.NOBITEX, "BTC-USDT")))
        viewModel.addPendingMarket()
        viewModel.updateMarketSelection(ethereum)
        viewModel.addPendingMarket()

        val restored = WidgetConfigurationViewModel(WidgetRepository(EmptyWidgetDao), savedState)
        restored.initialize(appWidgetId = 22, kind = WidgetKind.ASSET_PRICE, existing = null)

        assertEquals(listOf("BTC-USDT", "ETH-USDT"), restored.state.value.markets.map { it.key.providerSymbol })
        assertTrue(restored.state.value.canSave)
    }

    @Test
    fun widget_kind_requires_a_known_receiver_owned_by_this_app() {
        assertEquals(
            WidgetKind.PORTFOLIO,
            resolveWidgetKind(
                appPackage = "com.example.folio",
                providerPackage = "com.example.folio",
                providerClass = "com.example.folio.presentation.widget.PortfolioWidgetReceiver",
            ),
        )
        assertEquals(
            WidgetKind.ASSET_PRICE,
            resolveWidgetKind(
                appPackage = "com.example.folio",
                providerPackage = "com.example.folio",
                providerClass = "com.example.folio.presentation.widget.AssetPriceWidgetReceiver",
            ),
        )
        assertNull(
            resolveWidgetKind(
                appPackage = "com.example.folio",
                providerPackage = "com.other.app",
                providerClass = "com.example.folio.presentation.widget.PortfolioWidgetReceiver",
            ),
        )
        assertNull(
            resolveWidgetKind(
                appPackage = "com.example.folio",
                providerPackage = "com.example.folio",
                providerClass = "com.example.folio.OtherReceiver",
            ),
        )
    }

    @Test
    fun formula_only_draft_can_be_saved_with_missing_prices_and_provider_qualified_slots() = runBlocking {
        val savedState = SavedStateHandle()
        val viewModel = WidgetConfigurationViewModel(WidgetRepository(EmptyWidgetDao), savedState)
        val bitcoin = selection(PortfolioCodes.NOBITEX, "BTC-USDT", "Bitcoin", "BTC")
        val rahavardBitcoin = selection(PortfolioCodes.RAHAVARD, "12345", "Bitcoin quote", "BTC")
        viewModel.initialize(appWidgetId = 30, kind = WidgetKind.ASSET_PRICE, existing = null)
        viewModel.openFormulaEditor(itemIndex = null)
        viewModel.updateFormulaName("Provider spread")
        viewModel.insertFormulaMarket(bitcoin)
        viewModel.insertFormulaText("/")
        viewModel.insertFormulaMarket(rahavardBitcoin)

        assertTrue(viewModel.state.value.canApplyFormula)
        assertEquals(MarketFormulaStatus.WAITING_FOR_PRICES, viewModel.state.value.formulaDraft?.preview?.status)
        viewModel.applyFormulaDraft()
        assertTrue(viewModel.state.value.canSave)
        assertEquals(1, viewModel.state.value.items.size)

        EmptyWidgetDao.savedConfigurationDraft = null
        assertNull(viewModel.save())
        val saved = requireNotNull(EmptyWidgetDao.savedConfigurationDraft)
        val formula = saved.items.single() as WatchItem.Formula
        assertTrue(formula.expression.contains("@1"))
        assertTrue(formula.expression.contains("@2"))
        assertEquals(listOf(bitcoin.key, rahavardBitcoin.key), formula.operands.map { it.key })
    }

    @Test
    fun structurally_valid_zero_divisor_formula_can_be_added() {
        val viewModel = WidgetConfigurationViewModel(WidgetRepository(EmptyWidgetDao), SavedStateHandle())
        val bitcoin = selection(PortfolioCodes.NOBITEX, "BTC-USDT", "Bitcoin", "BTC")
        val ethereum = selection(PortfolioCodes.NOBITEX, "ETH-USDT", "Ethereum", "ETH")
        viewModel.initialize(36, WidgetKind.ASSET_PRICE, null)
        viewModel.openFormulaEditor(null)
        viewModel.updateFormulaName("Zero divisor")
        viewModel.insertFormulaMarket(bitcoin)
        viewModel.insertFormulaMarket(ethereum)
        viewModel.updateFormulaExpression("@1 / (@2 - @2)")

        assertTrue(viewModel.state.value.canApplyFormula)
        viewModel.applyFormulaDraft()
        assertEquals("Zero divisor", (viewModel.state.value.items.single().item as WatchItem.Formula).name)
    }

    @Test
    fun mixed_items_reorder_as_one_list() {
        val viewModel = WidgetConfigurationViewModel(WidgetRepository(EmptyWidgetDao), SavedStateHandle())
        val bitcoin = selection(PortfolioCodes.NOBITEX, "BTC-USDT", "Bitcoin", "BTC")
        val ethereum = selection(PortfolioCodes.NOBITEX, "ETH-USDT", "Ethereum", "ETH")
        viewModel.initialize(appWidgetId = 31, kind = WidgetKind.ASSET_PRICE, existing = null)
        viewModel.updateMarketSelection(bitcoin)
        viewModel.addPendingMarket()
        viewModel.openFormulaEditor(null)
        viewModel.updateFormulaName("Bitcoin index")
        viewModel.insertFormulaMarket(bitcoin)
        viewModel.applyFormulaDraft()
        viewModel.updateMarketSelection(ethereum)
        viewModel.addPendingMarket()

        viewModel.moveItem(fromIndex = 0, toIndex = 2)

        assertEquals(
            listOf("Bitcoin index", "ETH", "BTC"),
            viewModel.state.value.items.map { row ->
                when (val item = row.item) {
                    is WatchItem.Formula -> item.name
                    is WatchItem.Market -> item.selection.symbol
                }
            },
        )
    }

    @Test
    fun editing_formula_keeps_its_id_and_position() {
        val bitcoin = selection(PortfolioCodes.NOBITEX, "BTC-USDT", "Bitcoin", "BTC")
        val ethereum = selection(PortfolioCodes.NOBITEX, "ETH-USDT", "Ethereum", "ETH")
        val original = WatchItem.Formula(44L, "Spread", "@1 - @2", listOf(bitcoin, ethereum))
        val configuration = WidgetConfiguration(
            appWidgetId = 32,
            kind = WidgetKind.ASSET_PRICE,
            currency = PortfolioCodes.IRT,
            hideTotal = false,
            items = listOf(WatchItem.Market(bitcoin), original, WatchItem.Market(ethereum)),
            revision = 3L,
        )
        val viewModel = WidgetConfigurationViewModel(WidgetRepository(EmptyWidgetDao), SavedStateHandle())
        viewModel.initialize(32, WidgetKind.ASSET_PRICE, configuration)
        val stableDraftId = viewModel.state.value.items[1].draftId

        viewModel.openFormulaEditor(itemIndex = 1)
        viewModel.updateFormulaName("Updated spread")
        viewModel.applyFormulaDraft()

        assertEquals(stableDraftId, viewModel.state.value.items[1].draftId)
        assertEquals(original.formulaId, (viewModel.state.value.items[1].item as WatchItem.Formula).formulaId)
        assertEquals("Updated spread", (viewModel.state.value.items[1].item as WatchItem.Formula).name)
        assertTrue(viewModel.state.value.items[0].item is WatchItem.Market)
        assertTrue(viewModel.state.value.items[2].item is WatchItem.Market)
    }

    @Test
    fun canceling_formula_edit_discards_only_the_editor_draft() {
        val bitcoin = selection(PortfolioCodes.NOBITEX, "BTC-USDT", "Bitcoin", "BTC")
        val original = WatchItem.Formula(45L, "Bitcoin price", "@1", listOf(bitcoin))
        val configuration = WidgetConfiguration(
            appWidgetId = 33,
            kind = WidgetKind.ASSET_PRICE,
            currency = PortfolioCodes.IRT,
            hideTotal = false,
            items = listOf(original),
            revision = 1L,
        )
        val viewModel = WidgetConfigurationViewModel(WidgetRepository(EmptyWidgetDao), SavedStateHandle())
        viewModel.initialize(33, WidgetKind.ASSET_PRICE, configuration)
        viewModel.openFormulaEditor(0)
        viewModel.updateFormulaName("Discard this")
        viewModel.cancelFormulaEdit()

        assertNull(viewModel.state.value.formulaDraft)
        assertEquals(original, viewModel.state.value.items.single().item)
    }

    @Test
    fun item_and_editor_cursor_restore_after_viewmodel_recreation() {
        val bitcoin = selection(PortfolioCodes.NOBITEX, "BTC-USDT", "Bitcoin", "BTC")
        val original = WatchItem.Formula(46L, "Rate", "@1", listOf(bitcoin))
        val savedState = SavedStateHandle()
        val viewModel = WidgetConfigurationViewModel(WidgetRepository(EmptyWidgetDao), savedState)
        viewModel.initialize(
            34,
            WidgetKind.ASSET_PRICE,
            WidgetConfiguration(
                appWidgetId = 34,
                kind = WidgetKind.ASSET_PRICE,
                currency = PortfolioCodes.IRT,
                hideTotal = false,
                items = listOf(original),
                revision = 2L,
            ),
        )
        viewModel.openFormulaEditor(0)
        viewModel.updateFormulaExpression("@1 + @1", cursor = 6)

        val restored = WidgetConfigurationViewModel(WidgetRepository(EmptyWidgetDao), savedState)
        restored.initialize(34, WidgetKind.ASSET_PRICE, null)

        assertEquals(viewModel.state.value.items, restored.state.value.items)
        assertEquals("@1 + @1", restored.state.value.formulaDraft?.expression)
        assertEquals(6, restored.state.value.formulaDraft?.cursor)
        assertEquals("Rate", restored.state.value.formulaDraft?.name)
    }

    @Test
    fun late_preview_for_superseded_expression_cannot_replace_current_preview() = runBlocking {
        val bitcoin = selection(PortfolioCodes.NOBITEX, "BTC-USDT", "Bitcoin", "BTC")
        val started = CompletableDeferred<Unit>()
        val result = CompletableDeferred<Map<MarketKey, Result<PriceResult>>>()
        val viewModel = WidgetConfigurationViewModel(
            repository = WidgetRepository(EmptyWidgetDao),
            savedStateHandle = SavedStateHandle(),
            fetchPreviewQuotes = {
                started.complete(Unit)
                withContext(NonCancellable) { result.await() }
            },
        )
        viewModel.initialize(35, WidgetKind.ASSET_PRICE, null)
        viewModel.openFormulaEditor(null)
        viewModel.updateFormulaName("Bitcoin")
        viewModel.insertFormulaMarket(bitcoin)
        viewModel.updateFormulaExpression("@1", cursor = 3)

        val pending = launch { viewModel.refreshFormulaPreview() }
        started.await()
        viewModel.updateFormulaExpression("@1 +", cursor = 5)
        result.complete(
            mapOf(
                bitcoin.key to Result.success(
                    PriceResult(
                        price = BigDecimal("100"),
                        currency = PortfolioCodes.USDT,
                        provider = PortfolioCodes.NOBITEX,
                        providerSymbol = "BTC-USDT",
                        fetchedAt = Instant.parse("2026-11-29T12:00:00Z"),
                    ),
                ),
            ),
        )
        pending.join()

        assertEquals("@1 +", viewModel.state.value.formulaDraft?.expression)
        assertNull(viewModel.state.value.formulaDraft?.preview?.value)
    }

    @Test
    fun only_the_persisted_configuration_for_this_widget_is_exposed_as_the_alert_baseline() {
        val saved = WidgetConfiguration(
            appWidgetId = 36,
            kind = WidgetKind.ASSET_PRICE,
            currency = PortfolioCodes.IRT,
            hideTotal = false,
            items = listOf(
                WatchItem.Formula(
                    formulaId = 71L,
                    name = "Bitcoin doubled",
                    expression = "@1 * 2",
                    operands = listOf(selection(PortfolioCodes.NOBITEX, "BTC-USDT", "Bitcoin", "BTC")),
                ),
            ),
            revision = 5L,
        )
        val existingWidget = WidgetConfigurationViewModel(
            WidgetRepository(EmptyWidgetDao),
            SavedStateHandle(),
        )
        existingWidget.initialize(36, WidgetKind.ASSET_PRICE, saved)

        val clonedWidget = WidgetConfigurationViewModel(
            WidgetRepository(EmptyWidgetDao),
            SavedStateHandle(),
        )
        clonedWidget.initialize(37, WidgetKind.ASSET_PRICE, saved)

        assertEquals(saved, existingWidget.state.value.savedConfiguration)
        assertNull(clonedWidget.state.value.savedConfiguration)
        assertEquals(0L, (clonedWidget.state.value.items.single().item as WatchItem.Formula).formulaId)
    }

    private fun selection(provider: String, providerSymbol: String, name: String, symbol: String) =
        MarketSelection(
            key = MarketKey(provider, providerSymbol),
            displayName = name,
            symbol = symbol,
            assetType = PortfolioCodes.CRYPTO,
        )

    private object EmptyWidgetDao : WidgetDao {
        var savedConfigurationDraft: WidgetConfiguration? = null
        override suspend fun saveConfiguration(candidate: WidgetConfiguration): WidgetConfigurationWithItems {
            savedConfigurationDraft = candidate
            throw IllegalStateException("Captured draft for test.")
        }
        override suspend fun configurationEntity(appWidgetId: Int): WidgetConfigurationEntity? = null
        override suspend fun configurationEntities(): List<WidgetConfigurationEntity> = emptyList()
        override suspend fun configuration(appWidgetId: Int): WidgetConfigurationWithItems? = null
        override suspend fun configurations(): List<WidgetConfigurationWithItems> = emptyList()
        override suspend fun selections(appWidgetId: Int): List<WidgetMarketSelectionEntity> = emptyList()
        override suspend fun formulaItems(appWidgetId: Int): List<WidgetFormulaWithOperands> = emptyList()
        override suspend fun formulaOwner(formulaId: Long): Int? = null
        override suspend fun insertConfiguration(configuration: WidgetConfigurationEntity) = Unit
        override suspend fun updateConfiguration(configuration: WidgetConfigurationEntity) = Unit
        override suspend fun insertSelections(selections: List<WidgetMarketSelectionEntity>) = Unit
        override suspend fun deleteSelections(appWidgetId: Int) = Unit
        override suspend fun insertFormulaItem(formula: WidgetFormulaItemEntity): Long = 1L
        override suspend fun updateFormulaItem(formula: WidgetFormulaItemEntity) = Unit
        override suspend fun deleteFormulaItem(formulaId: Long) = Unit
        override suspend fun insertFormulaOperands(operands: List<WidgetFormulaOperandEntity>) = Unit
        override suspend fun deleteFormulaOperands(formulaId: Long) = Unit
        override suspend fun deleteConfigurations(appWidgetIds: Set<Int>) = Unit
        override suspend fun updateConfigurationId(oldId: Int, newId: Int): Int = 0
        override suspend fun quote(provider: String, providerSymbol: String): WidgetQuoteEntity? = null
        override suspend fun putQuote(quote: WidgetQuoteEntity) = Unit
        override suspend fun deleteUnreferencedQuotes() = Unit
    }
}
