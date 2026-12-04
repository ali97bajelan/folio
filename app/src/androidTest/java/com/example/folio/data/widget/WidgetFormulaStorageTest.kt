package com.example.folio.data.widget

import android.database.Cursor
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.folio.PortfolioCodes
import com.example.folio.data.local.MIGRATION_7_8
import com.example.folio.data.local.PortfolioDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class WidgetFormulaStorageTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @get:Rule
    val migrationHelper = MigrationTestHelper(
        instrumentation,
        PortfolioDatabase::class.java,
    )

    private var database: PortfolioDatabase? = null

    @After
    fun closeDatabase() {
        database?.close()
        database = null
    }

    @Test
    fun migration_from_v7_preserves_widget_rows_order_revision_and_cached_price() {
        val oldDatabase = migrationHelper.createDatabase(MIGRATION_DATABASE, 7)
        oldDatabase.execSQL(
            """INSERT INTO widget_configuration
                (app_widget_id, kind, currency, hide_total, revision)
                VALUES (11, 'ASSET_PRICE', 'USD', 0, 8)""",
        )
        oldDatabase.execSQL(
            """INSERT INTO widget_market_selection
                (selection_id, app_widget_id, position, provider, provider_symbol, display_name, symbol, asset_type)
                VALUES (101, 11, 0, 'nobitex', 'BTCUSDT', 'Bitcoin', 'BTC', 'CRYPTO')""",
        )
        oldDatabase.execSQL(
            """INSERT INTO widget_market_selection
                (selection_id, app_widget_id, position, provider, provider_symbol, display_name, symbol, asset_type)
                VALUES (102, 11, 1, 'nobitex', 'ETHUSDT', 'Ethereum', 'ETH', 'CRYPTO')""",
        )
        oldDatabase.execSQL(
            """INSERT INTO widget_configuration
                (app_widget_id, kind, currency, hide_total, revision)
                VALUES (12, 'PORTFOLIO', 'IRT', 1, 5)""",
        )
        oldDatabase.execSQL(
            """INSERT INTO widget_quote
                (provider, provider_symbol, price, currency, quote_at, last_success_at, last_attempt_at,
                 status, last_error, previous_price, change_percent)
                VALUES ('nobitex', 'BTCUSDT', '65000.25', 'USDT', 1731328800000, 1731328860000,
                        1731328860000, 'AVAILABLE', NULL, '64000', '1.5625')""",
        )
        oldDatabase.close()

        val migrated = migrationHelper.runMigrationsAndValidate(
            MIGRATION_DATABASE,
            8,
            true,
            MIGRATION_7_8,
        )

        migrated.query(
            "SELECT selection_id, position, provider_symbol FROM widget_market_selection WHERE app_widget_id = 11 ORDER BY position",
        ).use { cursor ->
            assertEquals(listOf(101L, 102L), cursor.longColumn(0))
            cursor.moveToPosition(-1)
            assertEquals(listOf(0, 1), cursor.intColumn(1))
            cursor.moveToPosition(-1)
            assertEquals(listOf("BTCUSDT", "ETHUSDT"), cursor.stringColumn(2))
        }
        migrated.query(
            "SELECT kind, currency, hide_total, revision FROM widget_configuration WHERE app_widget_id = 12",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("PORTFOLIO", cursor.getString(0))
            assertEquals("IRT", cursor.getString(1))
            assertEquals(1, cursor.getInt(2))
            assertEquals(5L, cursor.getLong(3))
        }
        migrated.query(
            "SELECT price, currency FROM widget_quote WHERE provider = 'nobitex' AND provider_symbol = 'BTCUSDT'",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("65000.25", cursor.getString(0))
            assertEquals("USDT", cursor.getString(1))
        }
        migrated.close()
    }

    @Test
    fun formula_only_widget_round_trips_with_distinct_quote_keys() = runBlocking {
        val btc = market("BTC-IRT")
        val usdt = market("BTC-USDT")
        val saved = repository().save(
            configuration(
                id = 20,
                items = listOf(formula("Implied rate", "@1 / @2", listOf(btc, usdt))),
            ),
        )

        val savedFormula = saved.items.single() as WatchItem.Formula
        assertTrue(savedFormula.formulaId > 0L)
        assertEquals("Implied rate", savedFormula.name)
        assertEquals(setOf(btc.key, usdt.key), saved.quoteKeys)
        assertEquals(emptyList<MarketSelection>(), saved.markets)
    }

    @Test
    fun mixed_items_reorder_with_one_global_position_order() = runBlocking {
        val btc = market("BTC-IRT")
        val usdt = market("BTC-USDT")
        val eth = market("ETH-IRT")
        val repo = repository()
        val saved = repo.save(
            configuration(
                id = 21,
                items = listOf(WatchItem.Market(btc), formula("Rate", "@1 / @2", listOf(btc, usdt)), WatchItem.Market(eth)),
            ),
        )
        val reordered = saved.copy(items = listOf(saved.items[2], saved.items[0], saved.items[1]))

        val result = repo.save(reordered)

        assertEquals(
            listOf("ETH-IRT", "BTC-IRT", "Rate"),
            result.items.map { item ->
                when (item) {
                    is WatchItem.Market -> item.selection.key.providerSymbol
                    is WatchItem.Formula -> item.name
                }
            },
        )
    }

    @Test
    fun editing_formula_keeps_its_id_and_position_and_replaces_operands() = runBlocking {
        val btc = market("BTC-IRT")
        val usdt = market("BTC-USDT")
        val eth = market("ETH-IRT")
        val repo = repository()
        val saved = repo.save(
            configuration(
                id = 22,
                items = listOf(WatchItem.Market(btc), formula("Rate", "@1 / @2", listOf(btc, usdt)), WatchItem.Market(eth)),
            ),
        )
        val original = saved.items[1] as WatchItem.Formula
        val edited = saved.copy(
            items = listOf(
                saved.items[0],
                original.copy(name = "Updated rate", expression = "@1 / @2", operands = listOf(btc, eth)),
                saved.items[2],
            ),
        )

        val result = repo.save(edited)
        val updated = result.items[1] as WatchItem.Formula

        assertEquals(original.formulaId, updated.formulaId)
        assertEquals("Updated rate", updated.name)
        assertEquals(listOf(btc.key, eth.key), updated.operands.map { it.key })
    }

    @Test
    fun widget_id_remap_preserves_formula_identity_and_operands() = runBlocking {
        val btc = market("BTC-IRT")
        val usdt = market("BTC-USDT")
        val repo = repository()
        val saved = repo.save(
            configuration(
                id = 23,
                items = listOf(formula("Rate", "@1 / @2", listOf(btc, usdt))),
            ),
        )
        val formulaId = (saved.items.single() as WatchItem.Formula).formulaId

        repo.remapIds(mapOf(23 to 230))

        assertNull(repo.configuration(23))
        val remapped = requireNotNull(repo.configuration(230))
        assertEquals(formulaId, (remapped.items.single() as WatchItem.Formula).formulaId)
        assertEquals(setOf(btc.key, usdt.key), remapped.quoteKeys)
    }

    @Test
    fun quote_cache_is_retained_when_market_is_referenced_only_by_formula() = runBlocking {
        val btc = market("BTC-IRT")
        val usdt = market("BTC-USDT")
        val repo = repository()
        repo.storeQuote(quote(btc.key, "10500000000"))
        val saved = repo.save(
            configuration(
                id = 24,
                items = listOf(WatchItem.Market(btc), formula("Rate", "@1 / @2", listOf(btc, usdt))),
            ),
        )

        repo.save(saved.copy(items = listOf(saved.items.last())))

        assertNotNull(repo.quote(btc.key))
    }

    private fun repository(): WidgetRepository {
        val database = Room.inMemoryDatabaseBuilder(context, PortfolioDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        this.database = database
        return WidgetRepository(database.widgetDao())
    }

    private fun configuration(id: Int, items: List<WatchItem>) = WidgetConfiguration(
        appWidgetId = id,
        kind = WidgetKind.ASSET_PRICE,
        currency = PortfolioCodes.IRT,
        hideTotal = false,
        items = items,
        revision = 0,
    )

    private fun formula(name: String, expression: String, operands: List<MarketSelection>) =
        WatchItem.Formula(
            formulaId = 0L,
            name = name,
            expression = expression,
            operands = operands,
        )

    private fun market(symbol: String) = MarketSelection(
        key = MarketKey(PortfolioCodes.NOBITEX, symbol),
        displayName = symbol,
        symbol = symbol.substringBefore('-'),
        assetType = PortfolioCodes.CRYPTO,
    )

    private fun quote(key: MarketKey, price: String) = WidgetQuote(
        key = key,
        price = BigDecimal(price),
        currency = PortfolioCodes.IRT,
        quoteAt = now.minusSeconds(60),
        lastSuccessAt = now,
        lastAttemptAt = now,
        status = QuoteStatus.AVAILABLE,
    )

    private fun Cursor.longColumn(index: Int): List<Long> = buildList {
        while (moveToNext()) add(getLong(index))
    }

    private fun Cursor.intColumn(index: Int): List<Int> = buildList {
        while (moveToNext()) add(getInt(index))
    }

    private fun Cursor.stringColumn(index: Int): List<String> = buildList {
        while (moveToNext()) add(getString(index))
    }

    private companion object {
        const val MIGRATION_DATABASE = "widget-formula-migration"
        val now: Instant = Instant.parse("2026-11-29T00:00:00Z")
    }
}
