package com.example.folio.presentation.widget

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import com.example.folio.MainActivity
import com.example.folio.data.alert.PriceAlertTarget
import com.example.folio.data.alert.canonicalTargetIdentity
import com.example.folio.data.widget.WidgetConfiguration
import com.example.folio.data.widget.WidgetKind
import com.example.folio.data.widget.WatchItem
import com.example.folio.presentation.alert.buildAlertFormulaTarget
import com.example.folio.presentation.alert.priceAlertMarketTargetIdentity
import java.util.Locale

internal const val ACTION_OPEN_MARKET_WATCH_ALERT =
    "com.example.folio.action.OPEN_MARKET_WATCH_ALERT"
internal const val EXTRA_MARKET_WATCH_WIDGET_ID =
    "com.example.folio.extra.MARKET_WATCH_WIDGET_ID"
internal const val EXTRA_MARKET_WATCH_CONFIGURATION_REVISION =
    "com.example.folio.extra.MARKET_WATCH_CONFIGURATION_REVISION"
internal const val EXTRA_MARKET_WATCH_ITEM_KIND =
    "com.example.folio.extra.MARKET_WATCH_ITEM_KIND"
internal const val EXTRA_MARKET_WATCH_ITEM_ID =
    "com.example.folio.extra.MARKET_WATCH_ITEM_ID"

enum class MarketWatchAlertItemKind {
    MARKET,
    FORMULA,
    UNKNOWN,
}

data class MarketWatchAlertRequest(
    val appWidgetId: Int,
    val configurationRevision: Long,
    val itemKind: MarketWatchAlertItemKind,
    val itemId: Long,
) {
    fun toIntent(context: Context): Intent = Intent(context, MainActivity::class.java).apply {
        action = ACTION_OPEN_MARKET_WATCH_ALERT
        data = (
            "folio://market-watch-alert/$appWidgetId/$configurationRevision/" +
                "${itemKind.name.lowercase(Locale.ROOT)}/$itemId"
            ).toUri()
        putExtra(EXTRA_MARKET_WATCH_WIDGET_ID, appWidgetId)
        putExtra(EXTRA_MARKET_WATCH_CONFIGURATION_REVISION, configurationRevision)
        putExtra(EXTRA_MARKET_WATCH_ITEM_KIND, itemKind.name)
        putExtra(EXTRA_MARKET_WATCH_ITEM_ID, itemId)
        addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }

    companion object {
        fun fromIntent(intent: Intent?): MarketWatchAlertRequest? {
            if (intent?.action != ACTION_OPEN_MARKET_WATCH_ALERT) return null
            val itemKind = when (intent.getStringExtra(EXTRA_MARKET_WATCH_ITEM_KIND)) {
                MarketWatchAlertItemKind.MARKET.name -> MarketWatchAlertItemKind.MARKET
                MarketWatchAlertItemKind.FORMULA.name -> MarketWatchAlertItemKind.FORMULA
                else -> MarketWatchAlertItemKind.UNKNOWN
            }
            return MarketWatchAlertRequest(
                appWidgetId = intent.getIntExtra(EXTRA_MARKET_WATCH_WIDGET_ID, -1),
                configurationRevision = intent.getLongExtra(EXTRA_MARKET_WATCH_CONFIGURATION_REVISION, -1L),
                itemKind = itemKind,
                itemId = intent.getLongExtra(EXTRA_MARKET_WATCH_ITEM_ID, -1L),
            )
        }
    }
}

internal sealed interface MarketWatchAlertRouteResolution {
    data class OpenEditor(val targetIdentity: String) : MarketWatchAlertRouteResolution
    data object Changed : MarketWatchAlertRouteResolution
}

/** Creates an entry request only for an active row that still matches its saved definition. */
internal fun marketWatchAlertRequestForSavedItem(
    configuration: WidgetConfiguration?,
    item: WatchItem,
): MarketWatchAlertRequest? {
    configuration ?: return null
    if (
        configuration.appWidgetId <= 0 ||
        configuration.kind != WidgetKind.ASSET_PRICE ||
        configuration.retainedAt != null ||
        configuration.revision <= 0 ||
        !isEligibleMarketWatchAlertItem(item)
    ) {
        return null
    }

    val (kind, itemId) = when (item) {
        is WatchItem.Market -> MarketWatchAlertItemKind.MARKET to item.selection.selectionId
        is WatchItem.Formula -> MarketWatchAlertItemKind.FORMULA to item.formulaId
    }
    if (itemId <= 0) return null
    val savedItem = configuration.items.singleOrNull { saved ->
        saved.stableAlertId(kind) == itemId
    } ?: return null
    if (savedItem != item) return null

    return MarketWatchAlertRequest(
        appWidgetId = configuration.appWidgetId,
        configurationRevision = configuration.revision,
        itemKind = kind,
        itemId = itemId,
    )
}

internal fun marketWatchAlertTargetIdentity(target: PriceAlertTarget): String? =
    runCatching {
        when (target) {
            is PriceAlertTarget.Market -> priceAlertMarketTargetIdentity(target.key, null)
            is PriceAlertTarget.Formula -> canonicalTargetIdentity(target)
        }
    }.getOrNull()

internal fun marketWatchAlertTargetIdentity(item: WatchItem): String? =
    when (item) {
        is WatchItem.Market -> runCatching {
            priceAlertMarketTargetIdentity(item.selection.key, null)
        }.getOrNull()
        is WatchItem.Formula -> buildAlertFormulaTarget(item)?.let(::canonicalTargetIdentity)
    }

internal fun isEligibleMarketWatchAlertItem(item: WatchItem): Boolean =
    item.isActive && marketWatchAlertTargetIdentity(item) != null

/** Revalidates a launch against the current persisted widget before resolving its saved target. */
internal fun resolveMarketWatchAlertRoute(
    request: MarketWatchAlertRequest,
    configuration: WidgetConfiguration?,
): MarketWatchAlertRouteResolution {
    configuration ?: return MarketWatchAlertRouteResolution.Changed
    if (
        request.appWidgetId <= 0 ||
        request.configurationRevision <= 0 ||
        request.itemId <= 0 ||
        request.itemKind == MarketWatchAlertItemKind.UNKNOWN ||
        configuration.appWidgetId != request.appWidgetId ||
        configuration.kind != WidgetKind.ASSET_PRICE ||
        configuration.retainedAt != null ||
        configuration.revision != request.configurationRevision
    ) {
        return MarketWatchAlertRouteResolution.Changed
    }

    val item = configuration.items.singleOrNull { saved ->
        saved.stableAlertId(request.itemKind) == request.itemId
    } ?: return MarketWatchAlertRouteResolution.Changed
    if (!isEligibleMarketWatchAlertItem(item)) return MarketWatchAlertRouteResolution.Changed

    val identity = marketWatchAlertTargetIdentity(item)
    return identity?.let(MarketWatchAlertRouteResolution::OpenEditor)
        ?: MarketWatchAlertRouteResolution.Changed
}

private fun WatchItem.stableAlertId(kind: MarketWatchAlertItemKind): Long? = when {
    kind == MarketWatchAlertItemKind.MARKET && this is WatchItem.Market ->
        selection.selectionId.takeIf { it > 0L }
    kind == MarketWatchAlertItemKind.FORMULA && this is WatchItem.Formula ->
        formulaId.takeIf { it > 0L }
    else -> null
}
