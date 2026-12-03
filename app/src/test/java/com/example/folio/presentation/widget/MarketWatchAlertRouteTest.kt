package com.example.folio.presentation.widget

import com.example.folio.PortfolioCodes
import com.example.folio.data.alert.PriceAlertOperand
import com.example.folio.data.alert.PriceAlertTarget
import com.example.folio.data.alert.canonicalTargetIdentity
import com.example.folio.data.widget.MarketKey
import com.example.folio.data.widget.MarketSelection
import com.example.folio.data.widget.WidgetConfiguration
import com.example.folio.data.widget.WidgetKind
import com.example.folio.data.widget.WatchItem
import com.example.folio.presentation.alert.priceAlertMarketTargetIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MarketWatchAlertRouteTest {
    @Test
    fun each_widget_resolves_its_own_saved_formula_definition() {
        val firstFormula = formula(
            id = 301,
            name = "Bitcoin doubled",
            expression = "@1 * 2",
        )
        val secondFormula = formula(
            id = 302,
            name = "Bitcoin plus one",
            expression = "@1 + 1",
        )
        val firstConfiguration = configuration(
            widgetId = 21,
            revision = 4,
            items = listOf(firstFormula),
        )
        val secondConfiguration = configuration(
            widgetId = 22,
            revision = 7,
            items = listOf(secondFormula),
        )

        val firstRoute = resolveMarketWatchAlertRoute(
            request = request(firstConfiguration, MarketWatchAlertItemKind.FORMULA, firstFormula.formulaId),
            configuration = firstConfiguration,
        ) as MarketWatchAlertRouteResolution.OpenEditor
        val secondRoute = resolveMarketWatchAlertRoute(
            request = request(secondConfiguration, MarketWatchAlertItemKind.FORMULA, secondFormula.formulaId),
            configuration = secondConfiguration,
        ) as MarketWatchAlertRouteResolution.OpenEditor

        assertEquals(formulaIdentity(firstFormula), firstRoute.targetIdentity)
        assertEquals(formulaIdentity(secondFormula), secondRoute.targetIdentity)
        assertNotEquals(firstRoute.targetIdentity, secondRoute.targetIdentity)
        assertEquals(
            MarketWatchAlertRouteResolution.Changed,
            resolveMarketWatchAlertRoute(
                request(firstConfiguration, MarketWatchAlertItemKind.FORMULA, firstFormula.formulaId),
                secondConfiguration,
            ),
        )
    }

    @Test
    fun item_kind_disambiguates_market_and_formula_rows_with_the_same_numeric_id() {
        val selection = market(selectionId = 41)
        val formula = formula(id = 41, name = "Bitcoin doubled", expression = "@1 * 2")
        val saved = configuration(
            widgetId = 23,
            revision = 5,
            items = listOf(WatchItem.Market(selection), formula),
        )

        val marketRoute = resolveMarketWatchAlertRoute(
            request(saved, MarketWatchAlertItemKind.MARKET, selection.selectionId),
            saved,
        ) as MarketWatchAlertRouteResolution.OpenEditor
        val formulaRoute = resolveMarketWatchAlertRoute(
            request(saved, MarketWatchAlertItemKind.FORMULA, formula.formulaId),
            saved,
        ) as MarketWatchAlertRouteResolution.OpenEditor

        assertEquals(priceAlertMarketTargetIdentity(selection.key, null), marketRoute.targetIdentity)
        assertEquals(formulaIdentity(formula), formulaRoute.targetIdentity)
        assertNotEquals(marketRoute.targetIdentity, formulaRoute.targetIdentity)
    }

    @Test
    fun stale_revision_routes_to_changed_item_state() {
        val saved = configuration(
            widgetId = 24,
            revision = 6,
            items = listOf(formula(id = 42, name = "Bitcoin doubled", expression = "@1 * 2")),
        )
        val staleRequest = request(saved, MarketWatchAlertItemKind.FORMULA, 42)
            .copy(configurationRevision = 5)

        assertEquals(
            MarketWatchAlertRouteResolution.Changed,
            resolveMarketWatchAlertRoute(staleRequest, saved),
        )
    }

    @Test
    fun removed_or_reused_widget_configuration_cannot_open_an_old_row() {
        val saved = configuration(
            widgetId = 25,
            revision = 3,
            items = listOf(formula(id = 43, name = "Bitcoin doubled", expression = "@1 * 2")),
        )
        val oldRequest = request(saved, MarketWatchAlertItemKind.FORMULA, 43)
        val reused = saved.copy(
            items = listOf(WatchItem.Market(market(selectionId = 44))),
        )

        assertEquals(MarketWatchAlertRouteResolution.Changed, resolveMarketWatchAlertRoute(oldRequest, null))
        assertEquals(MarketWatchAlertRouteResolution.Changed, resolveMarketWatchAlertRoute(oldRequest, reused))
        assertEquals(
            MarketWatchAlertRouteResolution.Changed,
            resolveMarketWatchAlertRoute(oldRequest, saved.copy(retainedAt = 1L)),
        )
    }

    @Test
    fun unsaved_or_changed_formula_drafts_cannot_create_a_market_watch_alert_route() {
        val savedFormula = formula(id = 45, name = "Bitcoin doubled", expression = "@1 * 2")
        val saved = configuration(widgetId = 26, revision = 8, items = listOf(savedFormula))
        val changedFormula = savedFormula.copy(expression = "@1 * 3")
        val newFormula = formula(id = 0, name = "New formula", expression = "@1 + 1")

        assertNull(marketWatchAlertRequestForSavedItem(saved, changedFormula))
        assertNull(marketWatchAlertRequestForSavedItem(saved, newFormula))
        assertEquals(
            MarketWatchAlertRouteResolution.Changed,
            resolveMarketWatchAlertRoute(
                request(saved, MarketWatchAlertItemKind.FORMULA, 0),
                saved,
            ),
        )
    }

    @Test
    fun inactive_rows_and_non_market_watch_configurations_are_ineligible() {
        val inactiveFormula = formula(
            id = 46,
            name = "Bitcoin doubled",
            expression = "@1 * 2",
            active = false,
        )
        val saved = configuration(widgetId = 27, revision = 9, items = listOf(inactiveFormula))
        val request = request(saved, MarketWatchAlertItemKind.FORMULA, inactiveFormula.formulaId)

        assertEquals(MarketWatchAlertRouteResolution.Changed, resolveMarketWatchAlertRoute(request, saved))
        assertEquals(
            MarketWatchAlertRouteResolution.Changed,
            resolveMarketWatchAlertRoute(
                request,
                saved.copy(kind = WidgetKind.PORTFOLIO, items = listOf(inactiveFormula.copy(isActive = true))),
            ),
        )
    }

    private fun configuration(
        widgetId: Int,
        revision: Long,
        items: List<WatchItem>,
    ) = WidgetConfiguration(
        appWidgetId = widgetId,
        kind = WidgetKind.ASSET_PRICE,
        currency = PortfolioCodes.IRT,
        hideTotal = false,
        items = items,
        revision = revision,
    )

    private fun request(
        configuration: WidgetConfiguration,
        itemKind: MarketWatchAlertItemKind,
        itemId: Long,
    ) = MarketWatchAlertRequest(
        appWidgetId = configuration.appWidgetId,
        configurationRevision = configuration.revision,
        itemKind = itemKind,
        itemId = itemId,
    )

    private fun market(selectionId: Long = 1L) = MarketSelection(
        key = MarketKey(PortfolioCodes.NOBITEX, "BTC-USDT"),
        displayName = "Bitcoin",
        symbol = "BTC",
        assetType = PortfolioCodes.CRYPTO,
        selectionId = selectionId,
    )

    private fun formula(
        id: Long,
        name: String,
        expression: String,
        active: Boolean = true,
    ) = WatchItem.Formula(
        formulaId = id,
        name = name,
        expression = expression,
        operands = listOf(market().copy(selectionId = 0L)),
        isActive = active,
    )

    private fun formulaIdentity(formula: WatchItem.Formula): String {
        val target = PriceAlertTarget.Formula(
            displayName = formula.name,
            expression = formula.expression,
            operands = formula.operands.map { operand ->
                PriceAlertOperand(
                    key = operand.key,
                    displayName = operand.displayName,
                    symbol = operand.symbol,
                    assetType = operand.assetType,
                )
            },
        )
        return canonicalTargetIdentity(target)
    }
}
