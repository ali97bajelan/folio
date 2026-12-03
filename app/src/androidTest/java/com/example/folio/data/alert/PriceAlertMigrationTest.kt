package com.example.folio.data.alert

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.folio.data.local.MIGRATION_11_12
import com.example.folio.data.local.MIGRATION_12_13
import com.example.folio.data.local.PortfolioDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PriceAlertMigrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val databaseName = "price-alert-v11-${UUID.randomUUID()}.db"

    @get:Rule
    val migrationHelper = MigrationTestHelper(
        instrumentation,
        PortfolioDatabase::class.java,
    )

    private var migratedDatabase: SupportSQLiteDatabase? = null

    @After
    fun tearDown() {
        migratedDatabase?.close()
        context.deleteDatabase(databaseName)
    }

    @Test
    fun migration_from_v11_to_v13_keeps_portfolio_and_widget_rows_and_adds_alert_state() {
        val legacy = migrationHelper.createDatabase(databaseName, 11)
        try {
            legacy.execSQL(
                """INSERT INTO portfolio_asset
                    (id, name, symbol, asset_type, unit, pricing_mode, price_provider, provider_symbol,
                     manual_price_currency, is_active, created_at, updated_at)
                    VALUES (7, 'Bitcoin', 'BTC', 'CRYPTO', 'unit', 'MARKET', 'NOBITEX', 'BTCUSDT',
                            'IRT', 1, 1700000000000, 1700000000000)""",
            )
            legacy.execSQL(
                """INSERT INTO widget_configuration
                    (app_widget_id, kind, currency, hide_total, revision, retained_at, refresh_interval_minutes)
                    VALUES (31, 'ASSET_PRICE', 'IRT', 0, 8, NULL, 60)""",
            )
            legacy.execSQL(
                """INSERT INTO widget_market_selection
                    (selection_id, app_widget_id, position, provider, provider_symbol, display_name,
                     symbol, asset_type, is_active)
                    VALUES (101, 31, 0, 'NOBITEX', 'BTCUSDT', 'Bitcoin', 'BTC', 'CRYPTO', 1)""",
            )
        } finally {
            legacy.close()
        }

        val migrated = migrationHelper.runMigrationsAndValidate(
            databaseName,
            13,
            true,
            MIGRATION_11_12,
            MIGRATION_12_13,
        )
        migratedDatabase = migrated

        migrated.query("SELECT name, symbol, pricing_mode, provider_symbol FROM portfolio_asset WHERE id = 7").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Bitcoin", cursor.getString(0))
            assertEquals("BTC", cursor.getString(1))
            assertEquals("MARKET", cursor.getString(2))
            assertEquals("BTCUSDT", cursor.getString(3))
        }
        migrated.query(
            "SELECT kind, currency, revision FROM widget_configuration WHERE app_widget_id = 31",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("ASSET_PRICE", cursor.getString(0))
            assertEquals("IRT", cursor.getString(1))
            assertEquals(8L, cursor.getLong(2))
        }
        migrated.query(
            "SELECT selection_id, provider_symbol FROM widget_market_selection WHERE app_widget_id = 31",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(101L, cursor.getLong(0))
            assertEquals("BTCUSDT", cursor.getString(1))
            assertFalse(cursor.moveToNext())
        }

        val alertColumns = migrated.query("PRAGMA table_info('price_alert')").use { cursor ->
            buildSet {
                while (cursor.moveToNext()) add(cursor.getString(1))
            }
        }
        assertTrue(alertColumns.containsAll(setOf("open_key", "last_checked_revision", "last_wait_reason", "last_quote_at")))
        migrated.query("PRAGMA foreign_key_check").use { cursor -> assertFalse(cursor.moveToFirst()) }
        migrated.query("PRAGMA user_version").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(13, cursor.getInt(0))
        }
    }
}
