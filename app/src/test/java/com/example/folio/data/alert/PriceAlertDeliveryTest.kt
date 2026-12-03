package com.example.folio.data.alert

import com.example.folio.PortfolioCodes
import com.example.folio.data.widget.MarketKey
import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PriceAlertDeliveryTest {
    private val now = Instant.parse("2026-12-04T10:00:00Z")
    private val event = PriceAlertTriggerEvent(
        alertId = 41,
        originalRevision = 3,
        observedValue = BigDecimal("101.25"),
        targetValue = BigDecimal("100"),
        unit = PortfolioCodes.USDT,
        quoteAt = now.minusSeconds(4),
        triggeredAt = now,
        deliveryStatus = PriceAlertDeliveryStatus.PENDING,
    )

    @Test
    fun pending_event_is_replayed_after_a_failed_post_and_dispatcher_recreation() = runBlocking {
        val store = MemoryDeliveryStore(event, triggeredAlert(event))
        val failingGateway = FakeGateway(failure = IllegalStateException("temporary post failure"))

        val failed = runCatching { PriceAlertNotifications(store, failingGateway).dispatchPending() }

        assertTrue(failed.isFailure)
        assertEquals(PriceAlertDeliveryStatus.PENDING, store.currentEvent?.deliveryStatus)

        val recoveryGateway = FakeGateway()
        PriceAlertNotifications(store, recoveryGateway).dispatchPending()

        assertEquals(1, recoveryGateway.posted.size)
        assertEquals(PriceAlertDeliveryStatus.DELIVERED, store.currentEvent?.deliveryStatus)
    }

    @Test
    fun disabled_channel_makes_the_event_terminal_without_posting() = runBlocking {
        val store = MemoryDeliveryStore(event, triggeredAlert(event))
        val gateway = FakeGateway(blocked = PriceAlertNotificationBlock.CHANNEL_DISABLED)

        PriceAlertNotifications(store, gateway).dispatchPending()

        assertTrue(gateway.posted.isEmpty())
        assertEquals(PriceAlertDeliveryStatus.BLOCKED, store.currentEvent?.deliveryStatus)
    }

    @Test
    fun denied_runtime_permission_makes_the_event_terminal_without_posting() = runBlocking {
        val store = MemoryDeliveryStore(event, triggeredAlert(event))
        val gateway = FakeGateway(blocked = PriceAlertNotificationBlock.POST_NOTIFICATIONS_PERMISSION)

        PriceAlertNotifications(store, gateway).dispatchPending()

        assertTrue(gateway.posted.isEmpty())
        assertEquals(PriceAlertDeliveryStatus.BLOCKED, store.currentEvent?.deliveryStatus)
    }

    @Test
    fun disabled_app_notifications_make_the_event_terminal_without_posting() = runBlocking {
        val store = MemoryDeliveryStore(event, triggeredAlert(event))
        val gateway = FakeGateway(blocked = PriceAlertNotificationBlock.APP_NOTIFICATIONS_DISABLED)

        PriceAlertNotifications(store, gateway).dispatchPending()

        assertTrue(gateway.posted.isEmpty())
        assertEquals(PriceAlertDeliveryStatus.BLOCKED, store.currentEvent?.deliveryStatus)
    }

    @Test
    fun permission_change_during_post_marks_the_event_blocked() = runBlocking {
        val store = MemoryDeliveryStore(event, triggeredAlert(event))
        val gateway = FakeGateway(blockAfterPost = PriceAlertNotificationBlock.POST_NOTIFICATIONS_PERMISSION)

        PriceAlertNotifications(store, gateway).dispatchPending()

        assertEquals(1, gateway.posted.size)
        assertEquals(PriceAlertDeliveryStatus.BLOCKED, store.currentEvent?.deliveryStatus)
    }

    @Test
    fun missing_or_superseded_trigger_event_is_not_posted() = runBlocking {
        val mismatched = event.copy(observedValue = BigDecimal("102"))
        val store = MemoryDeliveryStore(event, triggeredAlert(mismatched))
        val gateway = FakeGateway()

        PriceAlertNotifications(store, gateway).dispatchPending()

        assertTrue(gateway.posted.isEmpty())
        assertEquals(PriceAlertDeliveryStatus.PENDING, store.currentEvent?.deliveryStatus)

        val missingStore = MemoryDeliveryStore(event, null)
        PriceAlertNotifications(missingStore, gateway).dispatchPending()
        assertTrue(gateway.posted.isEmpty())
    }

    @Test
    fun notification_tag_is_stable_and_unique_per_alert() {
        assertEquals(
            PriceAlertNotifications.notificationTag(41),
            PriceAlertNotifications.notificationTag(41),
        )
        assertNotEquals(
            PriceAlertNotifications.notificationTag(41),
            PriceAlertNotifications.notificationTag(42),
        )
    }

    @Test
    fun alert_periodic_work_is_enabled_only_for_enabled_rules() {
        assertTrue(shouldSchedulePriceAlertRefresh(listOf(triggeredAlert(event).copy(status = PriceAlertStatus.ENABLED))))
        assertFalse(shouldSchedulePriceAlertRefresh(listOf(triggeredAlert(event), triggeredAlert(event).copy(status = PriceAlertStatus.PAUSED))))
        assertFalse(shouldSchedulePriceAlertRefresh(emptyList()))
    }

    @Test
    fun periodic_refresh_is_skipped_only_after_every_enabled_revision_succeeded_recently() {
        val alert = marketAlert().copy(
            lastCheck = PriceAlertCheck(
                revision = 5,
                checkedAt = now.minusSeconds(60),
                succeeded = true,
                observation = AlertObservationResult.Ready(
                    value = BigDecimal("101"),
                    unit = PortfolioCodes.USDT,
                    quoteAt = now.minusSeconds(65),
                ),
            ),
        )

        assertTrue(shouldSkipAlertPeriodicRefresh(listOf(alert), now))
        assertFalse(shouldSkipAlertPeriodicRefresh(emptyList(), now))
        assertFalse(
            shouldSkipAlertPeriodicRefresh(
                listOf(alert.copy(lastCheck = alert.lastCheck?.copy(revision = 4))),
                now,
            ),
        )
        assertFalse(
            shouldSkipAlertPeriodicRefresh(
                listOf(alert.copy(lastCheck = alert.lastCheck?.copy(succeeded = false))),
                now,
            ),
        )
        assertFalse(
            shouldSkipAlertPeriodicRefresh(
                listOf(alert.copy(lastCheck = alert.lastCheck?.copy(checkedAt = now.minusSeconds(901)))),
                now,
            ),
        )
        assertFalse(
            shouldSkipAlertPeriodicRefresh(
                listOf(alert, alert.copy(id = 42, lastCheck = null)),
                now,
            ),
        )
    }

    private fun marketAlert() = PriceAlert(
        id = 41,
        revision = 5,
        status = PriceAlertStatus.ENABLED,
        target = PriceAlertTarget.Market(
            key = MarketKey(PortfolioCodes.NOBITEX, "BTC-USDT"),
            expectedCurrency = PortfolioCodes.USDT,
            displayName = "Bitcoin",
            symbol = "BTC",
            assetType = PortfolioCodes.CRYPTO,
        ),
        condition = PriceAlertCondition.AT_OR_ABOVE,
        threshold = BigDecimal("100"),
        createdAt = now.minusSeconds(600),
        updatedAt = now.minusSeconds(600),
    )

    private fun triggeredAlert(triggerEvent: PriceAlertTriggerEvent) = marketAlert().copy(
        revision = triggerEvent.originalRevision + 1,
        status = PriceAlertStatus.TRIGGERED,
        triggerEvent = triggerEvent,
    )

    private class MemoryDeliveryStore(
        initialEvent: PriceAlertTriggerEvent,
        initialAlert: PriceAlert?,
    ) : PriceAlertDeliveryStore {
        var currentEvent: PriceAlertTriggerEvent? = initialEvent
        private val alert = initialAlert

        override suspend fun pendingTriggerEvents(): List<PriceAlertTriggerEvent> =
            listOfNotNull(currentEvent?.takeIf { it.deliveryStatus == PriceAlertDeliveryStatus.PENDING })

        override suspend fun alert(alertId: Long): PriceAlert? =
            alert?.takeIf { it.id == alertId }

        override suspend fun updateDeliveryStatus(
            alertId: Long,
            deliveryStatus: PriceAlertDeliveryStatus,
        ): Boolean {
            if (currentEvent?.alertId != alertId || currentEvent?.deliveryStatus != PriceAlertDeliveryStatus.PENDING) {
                return false
            }
            currentEvent = currentEvent?.copy(deliveryStatus = deliveryStatus)
            return true
        }
    }

    private class FakeGateway(
        private var blocked: PriceAlertNotificationBlock? = null,
        private var blockAfterPost: PriceAlertNotificationBlock? = null,
        private val failure: Exception? = null,
    ) : PriceAlertNotificationGateway {
        val posted = mutableListOf<Pair<PriceAlert, PriceAlertTriggerEvent>>()

        override fun ensureChannel() = Unit

        override fun blockedReason(): PriceAlertNotificationBlock? = blocked

        override fun post(alert: PriceAlert, event: PriceAlertTriggerEvent) {
            posted += alert to event
            blocked = blockAfterPost
            failure?.let { throw it }
        }
    }
}
