package com.example.folio.presentation.alert

import com.example.folio.data.alert.AlertObservationResult
import com.example.folio.data.alert.PriceAlert
import com.example.folio.data.alert.PriceAlertCondition
import com.example.folio.data.alert.PriceAlertDeliveryStatus
import com.example.folio.data.alert.PriceAlertDraft
import com.example.folio.data.alert.PriceAlertStatus
import com.example.folio.data.alert.PriceAlertStore
import com.example.folio.data.alert.PriceAlertTarget
import com.example.folio.data.alert.PriceAlertTriggerEvent
import com.example.folio.data.alert.SaveAlertResult
import com.example.folio.data.alert.canonicalTargetIdentity
import com.example.folio.data.widget.MarketKey
import com.example.folio.data.widget.MarketSelection
import com.example.folio.data.widget.WatchItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.util.Locale

class PriceAlertsViewModelTest {
    @Test
    fun editingAndPauseResumeUseCurrentRevision() = runBlocking {
        val alert = alert()
        val store = FakeStore(listOf(alert))
        val viewModel = viewModel(store)

        viewModel.beginEdit(alert.id)

        assertEquals(alert.id, viewModel.state.value.editor?.id)
        assertEquals("12.5", viewModel.state.value.editor?.thresholdText)
        assertEquals(alert.condition, viewModel.state.value.editor?.condition)

        assertTrue(viewModel.pause(alert.id))
        assertEquals(PriceAlertStatus.PAUSED, store.alert(alert.id)?.status)
        assertEquals(PriceAlertStatus.PAUSED, viewModel.state.value.selectedAlert?.status)
        assertTrue(viewModel.resume(alert.id))
        assertEquals(PriceAlertStatus.ENABLED, store.alert(alert.id)?.status)
        assertEquals(PriceAlertStatus.ENABLED, viewModel.state.value.selectedAlert?.status)
    }

    @Test
    fun duplicateSaveSurfacesTheExistingRule() = runBlocking {
        val existing = alert()
        val store = FakeStore(listOf(existing))
        val viewModel = viewModel(store)
        viewModel.beginNew(canonicalTargetIdentity(existing.target))
        viewModel.updateCondition(existing.condition)
        viewModel.updateThreshold("12.50")

        viewModel.save(Locale.US)

        assertEquals(PriceAlertNotice.EXISTING, viewModel.state.value.notice)
        assertEquals(existing.id, viewModel.state.value.selectedAlert?.id)
        assertNull(viewModel.state.value.editor)
        assertEquals(1, store.savedDrafts.size)
    }

    @Test
    fun cancelledRouteInitializationCanRetryAfterActivityRecreation() = runBlocking {
        var suspendNextLoad = false
        val catalog = object : PriceAlertTargetCatalog {
            override suspend fun load(): List<PriceAlertTargetOption> {
                if (suspendNextLoad) {
                    suspendNextLoad = false
                    awaitCancellation()
                }
                return listOf(option(market()))
            }
        }
        val triggered = alert(
            status = PriceAlertStatus.TRIGGERED,
            event = PriceAlertTriggerEvent(
                alertId = 7L,
                originalRevision = 1L,
                observedValue = BigDecimal("14"),
                targetValue = BigDecimal("12.5"),
                unit = "USDT",
                quoteAt = NOW.minusSeconds(30),
                triggeredAt = NOW,
                deliveryStatus = PriceAlertDeliveryStatus.DELIVERED,
            ),
        )
        val viewModel = PriceAlertsViewModel(
            store = FakeStore(listOf(alert(), triggered.copy(id = 8L))),
            targetCatalog = catalog,
            coroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        )

        suspendNextLoad = true
        val newEntry = launch { viewModel.beginNew(routeKey = "new-entry") }
        yield()
        newEntry.cancelAndJoin()
        viewModel.beginNew(routeKey = "new-entry")
        assertNotNull(viewModel.state.value.editor)

        viewModel.cancelEditor()
        suspendNextLoad = true
        val editEntry = launch { viewModel.beginEdit(7L, routeKey = "edit-entry") }
        yield()
        editEntry.cancelAndJoin()
        viewModel.beginEdit(7L, routeKey = "edit-entry")
        assertEquals(7L, viewModel.state.value.editor?.id)

        viewModel.cancelEditor()
        suspendNextLoad = true
        val setAgainEntry = launch { viewModel.setAgain(8L, routeKey = "again-entry") }
        yield()
        setAgainEntry.cancelAndJoin()
        assertTrue(viewModel.setAgain(8L, routeKey = "again-entry"))
        assertEquals(triggered.triggerEvent, viewModel.state.value.editor?.sourceTriggerEvent)
    }

    @Test
    fun repeatedRouteInitializationPreservesNewEditAndSetAgainDrafts() = runBlocking {
        val triggered = alert(
            status = PriceAlertStatus.TRIGGERED,
            event = PriceAlertTriggerEvent(
                alertId = 7L,
                originalRevision = 1L,
                observedValue = BigDecimal("14"),
                targetValue = BigDecimal("12.5"),
                unit = "USDT",
                quoteAt = NOW.minusSeconds(30),
                triggeredAt = NOW,
                deliveryStatus = PriceAlertDeliveryStatus.DELIVERED,
            ),
        )
        val store = FakeStore(listOf(alert(), triggered.copy(id = 8L)))
        val viewModel = viewModel(store)
        val routeIdentity = canonicalTargetIdentity(alert().target)

        viewModel.beginNew(routeIdentity)
        viewModel.updateThreshold("25.75")
        viewModel.beginNew(routeIdentity)
        assertEquals("25.75", viewModel.state.value.editor?.thresholdText)

        viewModel.cancelEditor()
        viewModel.beginEdit(7L)
        viewModel.updateThreshold("30.25")
        viewModel.beginEdit(7L)
        assertEquals("30.25", viewModel.state.value.editor?.thresholdText)

        viewModel.cancelEditor()
        viewModel.setAgain(8L)
        viewModel.updateThreshold("40.5")
        viewModel.setAgain(8L)
        assertEquals("40.5", viewModel.state.value.editor?.thresholdText)
    }

    @Test
    fun assetMarketCandidateSelectsCanonicalTargetWithoutCurrencyInRoute() = runBlocking {
        val store = FakeStore()
        val viewModel = viewModel(store)

        viewModel.beginNew(marketCandidateIdentity(MarketKey("NOBITEX", "BTCUSDT")))

        assertEquals(canonicalTargetIdentity(market()), viewModel.state.value.editor?.targetOption?.identity)
    }

    @Test
    fun knownIranianProvidersResolveToTomanWithoutACachedQuote() {
        assertEquals("IRT", resolveAlertMarketCurrency(MarketKey("TSETMC", "354255"), null))
        assertEquals("IRT", resolveAlertMarketCurrency(MarketKey("RAHAVARD", "48179"), null))
        assertEquals("IRT", resolveAlertMarketCurrency(MarketKey("ABANTETHER", "BTC"), null))
    }

    @Test
    fun malformedSavedFormulaIsSkippedWithoutThrowing() {
        val formula = WatchItem.Formula(
            formulaId = 1L,
            name = "Broken formula",
            expression = "@1",
            operands = listOf(
                MarketSelection(
                    key = MarketKey("UNSUPPORTED_PROVIDER", "BTC"),
                    displayName = "Bitcoin",
                    symbol = "BTC",
                    assetType = "CRYPTO",
                ),
            ),
        )

        assertNull(buildAlertFormulaTarget(formula))
    }

    @Test
    fun savedAliasQuoteIsLookedUpBySavedKeyAndReturnedUnderCanonicalKey() = runBlocking {
        val savedKey = MarketKey("NOBITEX", "BTCUSDT")
        val canonicalKey = MarketKey("NOBITEX", "BTC-USDT")
        val savedQuote = com.example.folio.data.widget.WidgetQuote(
            key = savedKey,
            price = BigDecimal("100"),
            currency = "USDT",
            quoteAt = NOW,
            lastSuccessAt = NOW,
            lastAttemptAt = NOW,
            status = com.example.folio.data.widget.QuoteStatus.AVAILABLE,
        )
        val lookedUp = mutableListOf<MarketKey>()

        val quote = lookupAlertMarketQuote(savedKey, canonicalKey) { key ->
            lookedUp += key
            if (key == savedKey) savedQuote else null
        }

        assertEquals(listOf(savedKey), lookedUp)
        assertEquals(canonicalKey, quote?.key)
    }

    @Test
    fun saveRequiresAnExplicitDirection() = runBlocking {
        val store = FakeStore()
        val viewModel = viewModel(store)
        viewModel.beginNew(canonicalTargetIdentity(market()))
        viewModel.updateThreshold("20")

        viewModel.save(Locale.US)

        assertTrue(viewModel.state.value.editor?.conditionError == true)
        assertTrue(store.savedDrafts.isEmpty())
    }

    @Test
    fun deleteUsesTheRevisionShownWhenConfirmationOpened() = runBlocking {
        val original = alert()
        val store = FakeStore(listOf(original))
        val viewModel = viewModel(store)
        store.alerts.value = listOf(original.copy(
            status = PriceAlertStatus.TRIGGERED,
            revision = original.revision + 1,
            triggerEvent = PriceAlertTriggerEvent(
                alertId = original.id,
                originalRevision = original.revision,
                observedValue = BigDecimal("14"),
                targetValue = original.threshold,
                unit = "USDT",
                quoteAt = NOW.minusSeconds(30),
                triggeredAt = NOW,
                deliveryStatus = PriceAlertDeliveryStatus.BLOCKED,
            ),
        ))

        assertFalse(viewModel.delete(original.id, original.revision))
        assertEquals(PriceAlertStatus.TRIGGERED, store.alert(original.id)?.status)
        assertEquals(PriceAlertNotice.CONFLICT, viewModel.state.value.notice)
    }

    @Test
    fun savePersistsEvenWhenNotificationPermissionWasDenied() = runBlocking {
        val store = FakeStore()
        val viewModel = viewModel(store)
        viewModel.beginNew(canonicalTargetIdentity(market()))
        viewModel.updateCondition(PriceAlertCondition.AT_OR_ABOVE)
        viewModel.updateThreshold("20")
        viewModel.updateNotificationAccess(PriceAlertNotificationAccess.PERMISSION_DENIED)

        viewModel.save(Locale.US)

        assertEquals(1, store.alerts.value.size)
        assertEquals(PriceAlertStatus.ENABLED, store.alerts.value.single().status)
        assertEquals(PriceAlertNotice.SAVED, viewModel.state.value.notice)
    }

    @Test
    fun setAgainKeepsTheOriginalTriggerEventAndCreatesANewDraft() = runBlocking {
        val triggered = alert(
            status = PriceAlertStatus.TRIGGERED,
            event = PriceAlertTriggerEvent(
                alertId = 7L,
                originalRevision = 1L,
                observedValue = BigDecimal("14"),
                targetValue = BigDecimal("12.5"),
                unit = "USDT",
                quoteAt = NOW.minusSeconds(30),
                triggeredAt = NOW,
                deliveryStatus = PriceAlertDeliveryStatus.DELIVERED,
            ),
        )
        val store = FakeStore(listOf(triggered))
        val viewModel = viewModel(store)

        viewModel.setAgain(triggered.id)

        val draft = requireNotNull(viewModel.state.value.editor)
        assertNull(draft.id)
        assertNull(draft.expectedRevision)
        assertEquals(triggered.triggerEvent, draft.sourceTriggerEvent)

        viewModel.updateThreshold("15")
        viewModel.save(Locale.US)

        assertEquals(triggered.triggerEvent, store.alert(triggered.id)?.triggerEvent)
        assertEquals(2, store.alerts.value.size)
    }

    @Test
    fun missingAlertReportsMissingDestination() = runBlocking {
        val viewModel = viewModel(FakeStore())

        viewModel.openAlert(404L)

        assertEquals(PriceAlertNotice.MISSING, viewModel.state.value.notice)
        assertNull(viewModel.state.value.selectedAlert)
    }

    private fun viewModel(store: FakeStore): PriceAlertsViewModel =
        PriceAlertsViewModel(
            store = store,
            targetCatalog = FixedPriceAlertTargetCatalog(listOf(option(market()))),
            clock = { NOW },
            coroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        )

    private fun option(target: PriceAlertTarget) = PriceAlertTargetOption(
        identity = canonicalTargetIdentity(target),
        displayName = target.displayName,
        sourceDescription = "Nobitex · BTC-USDT",
        target = target,
        preview = AlertObservationResult.Ready(
            value = BigDecimal("10"),
            unit = "USDT",
            quoteAt = NOW.minusSeconds(60),
        ),
    )

    private fun market() = PriceAlertTarget.Market(
        key = MarketKey("NOBITEX", "BTC-USDT"),
        expectedCurrency = "USDT",
        displayName = "Bitcoin",
        symbol = "BTC",
        assetType = "CRYPTO",
    )

    private fun alert(
        status: PriceAlertStatus = PriceAlertStatus.ENABLED,
        event: PriceAlertTriggerEvent? = null,
    ) = PriceAlert(
        id = 7L,
        revision = 2L,
        status = status,
        target = market(),
        condition = PriceAlertCondition.AT_OR_ABOVE,
        threshold = BigDecimal("12.5"),
        createdAt = NOW.minusSeconds(600),
        updatedAt = NOW.minusSeconds(120),
        triggerEvent = event,
    )

    private class FakeStore(initial: List<PriceAlert> = emptyList()) : PriceAlertStore {
        val alerts = MutableStateFlow(initial)
        val savedDrafts = mutableListOf<PriceAlertDraft>()

        override fun observeAlerts(): Flow<List<PriceAlert>> = alerts

        override suspend fun alert(alertId: Long): PriceAlert? =
            alerts.value.firstOrNull { it.id == alertId }

        override suspend fun save(draft: PriceAlertDraft): SaveAlertResult {
            savedDrafts += draft
            val existing = alerts.value.firstOrNull {
                it.status != PriceAlertStatus.TRIGGERED &&
                    it.target == draft.target &&
                    it.condition == draft.condition &&
                    it.threshold.compareTo(draft.threshold) == 0 &&
                    it.id != draft.id
            }
            if (existing != null) return SaveAlertResult.Existing(existing)

            val saved = PriceAlert(
                id = draft.id ?: ((alerts.value.maxOfOrNull(PriceAlert::id) ?: 0L) + 1L),
                revision = (draft.expectedRevision ?: 0L) + 1L,
                status = PriceAlertStatus.ENABLED,
                target = draft.target,
                condition = draft.condition,
                threshold = draft.threshold,
                createdAt = NOW,
                updatedAt = NOW,
            )
            alerts.value = alerts.value.filterNot { it.id == saved.id } + saved
            return SaveAlertResult.Saved(saved)
        }

        override suspend fun pause(id: Long, expectedRevision: Long): Boolean =
            changeStatus(id, expectedRevision, PriceAlertStatus.ENABLED, PriceAlertStatus.PAUSED)

        override suspend fun resume(id: Long, expectedRevision: Long): Boolean =
            changeStatus(id, expectedRevision, PriceAlertStatus.PAUSED, PriceAlertStatus.ENABLED)

        override suspend fun delete(id: Long, expectedRevision: Long): Boolean {
            val current = alert(id) ?: return false
            if (current.revision != expectedRevision) return false
            alerts.value = alerts.value.filterNot { it.id == id }
            return true
        }

        private fun changeStatus(
            id: Long,
            expectedRevision: Long,
            from: PriceAlertStatus,
            to: PriceAlertStatus,
        ): Boolean {
            val current = alerts.value.firstOrNull { it.id == id } ?: return false
            if (current.revision != expectedRevision || current.status != from) return false
            alerts.value = alerts.value.map {
                if (it.id == id) it.copy(status = to, revision = it.revision + 1L) else it
            }
            return true
        }
    }

    private companion object {
        val NOW: Instant = Instant.parse("2026-12-04T10:00:00Z")
    }
}
