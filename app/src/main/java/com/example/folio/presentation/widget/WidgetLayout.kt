package com.example.folio.presentation.widget

import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.folio.presentation.design.FolioSpacing
import com.example.folio.presentation.design.FolioWidgetTokens
import com.example.folio.presentation.design.isolateFinancialText
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.components.Scaffold
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.example.folio.MainActivity
import com.example.folio.PortfolioCodes
import com.example.folio.R
import com.example.folio.data.widget.WidgetConfiguration
import com.example.folio.data.widget.WidgetPortfolioSnapshot
import com.example.folio.data.widget.compactWidgetTypeValues
import com.example.folio.data.widget.widgetAllocationPercentages
import com.example.folio.presentation.AppLanguage
import com.example.folio.presentation.LanguagePreferences
import com.example.folio.presentation.ThemePreferences
import java.math.BigDecimal
import java.math.RoundingMode
import com.example.folio.util.financialNumberFormat
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max

internal data class PortfolioWidgetAllocationRow(
    val assetType: String,
    val percentage: BigDecimal,
)

internal data class PortfolioWidgetTotalPresentation(
    val text: String,
    val contentDescription: String,
)

internal fun portfolioWidgetTotalPresentation(
    value: BigDecimal?,
    currency: String,
    hidden: Boolean,
    unavailableLabel: String,
    locale: Locale,
): PortfolioWidgetTotalPresentation {
    val text = formatPortfolioWidgetTotal(value, currency, hidden, unavailableLabel, locale)
    return PortfolioWidgetTotalPresentation(text = text, contentDescription = text)
}

internal fun formatPortfolioWidgetTotal(
    value: BigDecimal?,
    currency: String,
    hidden: Boolean,
    unavailableLabel: String,
    locale: Locale,
): String {
    if (hidden) return MASKED_PORTFOLIO_TOTAL
    if (value == null) return unavailableLabel
    require(currency == PortfolioCodes.IRT || currency == PortfolioCodes.USD)

    val (displayValue, suffix, fractionDigits) = when {
        currency == PortfolioCodes.IRT && value.abs() >= BigDecimal("1000000000") ->
            Triple(
                value.divide(BigDecimal("1000000000"), 2, RoundingMode.DOWN),
                "B IRT",
                2,
            )
        currency == PortfolioCodes.IRT && value.abs() >= BigDecimal("1000000") ->
            Triple(
                value.divide(BigDecimal("1000000"), 1, RoundingMode.DOWN),
                "M IRT",
                1,
            )
        currency == PortfolioCodes.IRT -> Triple(value, PortfolioCodes.IRT, 0)
        else -> Triple(value, PortfolioCodes.USD, 2)
    }
    val number = financialNumberFormat(
        locale = locale,
        maximumFractionDigits = fractionDigits,
    ).format(displayValue)
    return isolateFinancialText("$number $suffix")
}

internal fun compactPortfolioWidgetAllocations(
    typeValues: Map<String, BigDecimal>,
    otherLabel: String,
): List<PortfolioWidgetAllocationRow> {
    val compactValues = compactWidgetTypeValues(typeValues, otherLabel)
    val percentages = widgetAllocationPercentages(compactValues)
    return compactValues.keys.mapNotNull { type ->
        percentages[type]?.let { PortfolioWidgetAllocationRow(type, it) }
    }
}

private fun portfolioWidgetAllocations(
    typeValues: Map<String, BigDecimal>,
    compact: Boolean,
    otherLabel: String,
): List<PortfolioWidgetAllocationRow> {
    if (compact) return compactPortfolioWidgetAllocations(typeValues, otherLabel)
    val percentages = widgetAllocationPercentages(typeValues)
    return percentages.map { (type, percentage) ->
        PortfolioWidgetAllocationRow(type, percentage)
    }
}

/** Builds a resource context from Folio's saved language choice for launcher-side rendering. */
internal fun widgetLocalizedContext(context: Context): Context {
    val language = LanguagePreferences(context).current()
    val locale = Locale.forLanguageTag(language.tag)
    val configuration = Configuration(context.resources.configuration).apply {
        setLocale(locale)
        setLayoutDirection(locale)
    }
    return context.createConfigurationContext(configuration)
}

@Composable
internal fun PortfolioWidgetLayout(
    context: Context,
    appWidgetId: Int,
    configuration: WidgetConfiguration?,
    snapshot: WidgetPortfolioSnapshot?,
    isUpdating: Boolean,
    loadFailed: Boolean,
) {
    val size = LocalSize.current
    val expanded = size.width >= 280.dp && size.height >= 244.dp
    val language = LanguagePreferences(context).current()
    val direction = if (language == AppLanguage.PERSIAN) {
        LayoutDirection.Rtl
    } else {
        LayoutDirection.Ltr
    }
    val title = context.getString(R.string.widget_portfolio_name)
    val openDashboard = actionStartActivity<MainActivity>()

    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        FolioWidgetTheme(theme = ThemePreferences(context).current()) {
            Scaffold(
                modifier = GlanceModifier.fillMaxSize().cornerRadius(FolioWidgetTokens.Shape.widgetCard),
                backgroundColor = GlanceTheme.colors.surface,
                horizontalPadding = FolioWidgetTokens.Spacing.contentHorizontal,
                titleBar = {
                    WidgetHeader(title = title.takeIf { size.width >= 224.dp || configuration == null }) {
                        PortfolioWidgetActionButtons(context, appWidgetId, configuration)
                    }
                },
            ) {
                PortfolioWidgetBody(
                    context = context,
                    configuration = configuration,
                    snapshot = snapshot,
                    isUpdating = isUpdating,
                    loadFailed = loadFailed,
                    compact = !expanded,
                    openDashboard = openDashboard,
                    configureAction = configureWidgetAction(appWidgetId),
                    modifier = GlanceModifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun PortfolioWidgetActionButtons(
    context: Context,
    appWidgetId: Int,
    configuration: WidgetConfiguration?,
) {
    if (configuration == null) {
        WidgetActionButton(
            icon = R.drawable.widget_configure,
            description = context.getString(R.string.widget_portfolio_configure),
            action = configureWidgetAction(appWidgetId),
        )
        return
    }

    WidgetActionButton(
        icon = if (configuration.hideTotal) {
            R.drawable.widget_visibility
        } else {
            R.drawable.widget_visibility_off
        },
        description = context.getString(
            if (configuration.hideTotal) {
                R.string.widget_portfolio_show_total
            } else {
                R.string.widget_portfolio_hide_total
            },
        ),
        action = togglePortfolioTotalAction(appWidgetId),
    )
    WidgetActionButton(
        icon = R.drawable.widget_refresh,
        description = context.getString(R.string.widget_portfolio_refresh),
        action = refreshWidgetAction(appWidgetId),
        highlighted = true,
    )
    WidgetActionButton(
        icon = R.drawable.widget_configure,
        description = context.getString(R.string.widget_portfolio_configure),
        action = configureWidgetAction(appWidgetId),
    )
}

@Composable
internal fun WidgetHeader(
    title: String?,
    subtitle: String? = null,
    actions: @Composable () -> Unit,
) {
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .height(FolioWidgetTokens.Size.actionTarget)
            .padding(horizontal = FolioSpacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (title == null && subtitle == null) {
            Spacer(GlanceModifier.defaultWeight())
        } else {
            Column(modifier = GlanceModifier.defaultWeight()) {
                title?.let {
                    Text(
                        text = it,
                        maxLines = 1,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = FolioWidgetTokens.Type.title,
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                }
                subtitle?.let {
                    Text(
                        text = it,
                        maxLines = 1,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = FolioWidgetTokens.Type.caption,
                        ),
                    )
                }
            }
        }
        actions()
    }
}

@Composable
internal fun WidgetActionButton(
    icon: Int,
    description: String,
    action: Action,
    highlighted: Boolean = false,
) {
    val (gain, _, _, gainContainer) = LocalFolioWidgetSemanticColors.current
    val backgroundColor = if (highlighted) gainContainer else GlanceTheme.colors.surfaceVariant
    val iconColor = if (highlighted) gain else GlanceTheme.colors.onSurfaceVariant
    Box(
        contentAlignment = Alignment.Center,
        modifier = GlanceModifier
            .size(FolioWidgetTokens.Size.actionTarget)
            .semantics { contentDescription = description }
            .clickable(action),
    ) {
        Box(
            modifier = GlanceModifier
                .size(FolioWidgetTokens.Size.actionButton)
                .background(backgroundColor)
                .cornerRadius(FolioWidgetTokens.Shape.actionButton),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(icon),
                contentDescription = null,
                colorFilter = ColorFilter.tint(iconColor),
                modifier = GlanceModifier.size(FolioWidgetTokens.Size.actionIcon),
            )
        }
    }
}

@Composable
private fun PortfolioWidgetBody(
    context: Context,
    configuration: WidgetConfiguration?,
    snapshot: WidgetPortfolioSnapshot?,
    isUpdating: Boolean,
    loadFailed: Boolean,
    compact: Boolean,
    openDashboard: Action,
    configureAction: Action,
    modifier: GlanceModifier,
) {
    when {
        configuration == null && !loadFailed -> {
            Column(
                modifier = modifier
                    .clickable(configureAction)
                    .padding(vertical = FolioSpacing.extraSmall),
            ) {
                Text(
                    text = context.getString(R.string.widget_portfolio_setup),
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = FolioWidgetTokens.Type.heading,
                        fontWeight = FontWeight.Bold,
                    ),
                )
                Spacer(GlanceModifier.height(FolioSpacing.extraSmall))
                Text(
                    text = context.getString(R.string.widget_portfolio_setup_hint),
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = FolioWidgetTokens.Type.bodyLarge),
                )
            }
        }

        loadFailed || snapshot == null -> {
            Column(
                modifier = modifier
                    .clickable(openDashboard)
                    .padding(vertical = FolioSpacing.extraSmall),
            ) {
                Text(
                    text = context.getString(R.string.widget_portfolio_load_error),
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = FolioWidgetTokens.Type.bodyLarge),
                )
            }
        }

        else -> {
            val activeConfiguration = requireNotNull(configuration)
            val hidden = activeConfiguration.hideTotal
            val unavailable = context.getString(R.string.widget_portfolio_value_unavailable)
            val total = portfolioWidgetTotalPresentation(
                value = snapshot.total,
                currency = activeConfiguration.currency,
                hidden = hidden,
                unavailableLabel = unavailable,
                locale = context.resources.configuration.locales[0] ?: Locale.getDefault(),
            )
            val rows = portfolioWidgetAllocations(
                typeValues = snapshot.typeValues,
                compact = compact,
                otherLabel = context.getString(R.string.widget_portfolio_other),
            )
            val status = portfolioWidgetStatus(context, snapshot, isUpdating)
            val age = portfolioWidgetAge(context, snapshot.valuedAt, snapshot.generatedAt)
            val totalLabel = context.getString(R.string.widget_portfolio_total)
            val size = LocalSize.current
            val showTotalLabel = size.width >= 224.dp && size.height >= 186.dp

            Column(
                modifier = modifier.clickable(openDashboard),
                verticalAlignment = if (showTotalLabel) Alignment.CenterVertically else Alignment.Top,
            ) {
                if (showTotalLabel) {
                    Text(
                        text = totalLabel,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = FolioWidgetTokens.Type.bodyLarge,
                        ),
                    )
                }
                Text(
                    text = total.text,
                    modifier = GlanceModifier.fillMaxWidth().semantics {
                        contentDescription = "$totalLabel, ${total.contentDescription}"
                    },
                    maxLines = 1,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = when {
                            !compact -> FolioWidgetTokens.Type.totalLarge
                            showTotalLabel -> FolioWidgetTokens.Type.totalMedium
                            total.text.length >= 17 -> FolioWidgetTokens.Type.compactTotalLong
                            else -> FolioWidgetTokens.Type.totalCompact
                        },
                        fontWeight = FontWeight.Bold,
                    ),
                )

                if (status != null || age.isNotBlank()) {
                    Text(
                        text = if (compact) status ?: age
                        else listOfNotNull(status, age.takeIf(String::isNotBlank)).joinToString(" · "),
                        modifier = GlanceModifier.fillMaxWidth(),
                        maxLines = 1,
                        style = TextStyle(
                            color = if (status != null) LocalFolioWidgetSemanticColors.current.warning
                            else GlanceTheme.colors.onSurfaceVariant,
                            fontSize = if (compact) FolioWidgetTokens.Type.small else FolioWidgetTokens.Type.body,
                        ),
                    )
                }
                Spacer(
                    GlanceModifier.height(
                        if (compact) FolioWidgetTokens.Spacing.tiny else FolioSpacing.small,
                    ),
                )

                if (rows.isNotEmpty()) {
                    rows.forEachIndexed { index, row ->
                        PortfolioAllocationRow(
                            context = context,
                            row = row,
                            compact = compact,
                            colorIndex = index,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PortfolioAllocationRow(
    context: Context,
    row: PortfolioWidgetAllocationRow,
    compact: Boolean,
    colorIndex: Int,
) {
    val otherLabel = context.getString(R.string.widget_portfolio_other)
    val label = if (row.assetType == otherLabel) otherLabel
    else portfolioWidgetAssetTypeLabel(context, row.assetType)
    val percentage = formatPortfolioWidgetPercentage(
        value = row.percentage,
        locale = context.resources.configuration.locales[0] ?: Locale.getDefault(),
    )
    val barWidth = if (compact) FolioWidgetTokens.Size.allocationBarCompact
    else FolioWidgetTokens.Size.allocationBarExpanded
    val roomy = !compact && LocalSize.current.height >= 284.dp
    val fillFraction = (row.percentage.toFloat() / 100f).coerceIn(0f, 1f)
    val fillWidth = max(1f, barWidth.value * fillFraction).coerceAtMost(barWidth.value).dp
    val colors = LocalFolioWidgetSemanticColors.current.allocationSeries
    val color = colors[colorIndex % colors.size]

    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .height(
                if (roomy) FolioWidgetTokens.Size.allocationRowExpanded
                else FolioWidgetTokens.Size.allocationRowCompact,
            )
            .semantics {
                contentDescription = context.getString(
                    R.string.widget_portfolio_allocation_description,
                    label,
                    percentage,
                )
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = GlanceModifier.defaultWeight().padding(end = FolioWidgetTokens.Spacing.allocationLabelGap),
            maxLines = 1,
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = if (roomy) FolioWidgetTokens.Type.bodyLarge else FolioWidgetTokens.Type.small,
            ),
        )
        Box(
            modifier = GlanceModifier
                .width(barWidth)
                .height(FolioWidgetTokens.Size.allocationBarHeight)
                .background(LocalFolioWidgetSemanticColors.current.border)
                .cornerRadius(FolioWidgetTokens.Shape.allocationBar),
        ) {
            Box(
                modifier = GlanceModifier
                    .width(fillWidth)
                    .height(FolioWidgetTokens.Size.allocationBarHeight)
                    .background(color)
                    .cornerRadius(FolioWidgetTokens.Shape.allocationBar),
            ) {}
        }
        Spacer(modifier = GlanceModifier.width(FolioWidgetTokens.Spacing.allocationValueGap))
        Text(
            text = percentage,
            modifier = GlanceModifier.width(
                if (compact) FolioWidgetTokens.Size.allocationValueCompact
                else FolioWidgetTokens.Size.allocationValueExpanded,
            ),
            maxLines = 1,
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = if (roomy) FolioWidgetTokens.Type.bodyLarge else FolioWidgetTokens.Type.small,
                textAlign = TextAlign.End,
            ),
        )
    }
}

private fun portfolioWidgetAssetTypeLabel(context: Context, assetType: String): String =
    context.getString(
        when (assetType) {
            PortfolioCodes.FIXED_INCOME -> R.string.type_fixed_income
            PortfolioCodes.USD -> R.string.type_usd
            PortfolioCodes.CRYPTO -> R.string.type_crypto
            PortfolioCodes.IRAN_STOCK -> R.string.type_iran_stock
            PortfolioCodes.US_STOCK -> R.string.type_us_stock
            PortfolioCodes.GOLD -> R.string.type_gold
            PortfolioCodes.SILVER -> R.string.type_silver
            else -> R.string.type_manual
        },
    )

private fun portfolioWidgetStatus(
    context: Context,
    snapshot: WidgetPortfolioSnapshot,
    isUpdating: Boolean,
): String? {
    val status = when {
        snapshot.isEmpty -> context.getString(R.string.widget_portfolio_empty)
        snapshot.missingCount > 0 && snapshot.total != null -> context.getString(
            R.string.widget_portfolio_partial_value,
            context.resources.getQuantityString(
                R.plurals.widget_portfolio_missing_values,
                snapshot.missingCount,
                snapshot.missingCount,
            ),
        )
        snapshot.missingCount > 0 -> context.getString(
            R.string.widget_portfolio_unavailable_missing,
            context.getString(R.string.widget_portfolio_value_unavailable),
            context.resources.getQuantityString(
                R.plurals.widget_portfolio_missing_values,
                snapshot.missingCount,
                snapshot.missingCount,
            ),
        )
        snapshot.total == null -> context.getString(R.string.widget_portfolio_value_unavailable)
        else -> null
    }
    if (!isUpdating) return status
    val updating = context.getString(R.string.widget_portfolio_updating)
    return status?.let { context.getString(R.string.widget_portfolio_status_combined, updating, it) }
        ?: updating
}

private fun portfolioWidgetAge(
    context: Context,
    updatedAt: Instant?,
    now: Instant,
): String {
    if (updatedAt == null) return context.getString(R.string.widget_portfolio_no_prices)
    val elapsed = Duration.between(updatedAt, now).coerceAtLeast(Duration.ZERO)
    val age = when {
        elapsed < Duration.ofMinutes(1) -> context.getString(R.string.last_updated_just_now)
        elapsed < Duration.ofHours(1) -> context.resources.getQuantityString(
            R.plurals.last_updated_minutes_ago,
            elapsed.toMinutes().toInt(),
            elapsed.toMinutes().toInt(),
        )
        elapsed < Duration.ofDays(1) -> context.resources.getQuantityString(
            R.plurals.last_updated_hours_ago,
            elapsed.toHours().toInt(),
            elapsed.toHours().toInt(),
        )
        elapsed < Duration.ofDays(3) -> context.resources.getQuantityString(
            R.plurals.last_updated_days_ago,
            elapsed.toDays().toInt(),
            elapsed.toDays().toInt(),
        )
        else -> widgetDateFormat.format(updatedAt)
    }
    return context.getString(R.string.widget_portfolio_last_updated, age)
}

internal fun formatPortfolioWidgetPercentage(
    value: BigDecimal,
    locale: Locale,
): String {
    val number = financialNumberFormat(
        locale = locale,
        minimumFractionDigits = 1,
        maximumFractionDigits = 1,
    ).format(value)
    return isolateFinancialText("$number%")
}

private const val MASKED_PORTFOLIO_TOTAL = "••••"
private val widgetDateFormat = DateTimeFormatter
    .ofPattern("yyyy-MM-dd HH:mm", Locale.US)
    .withZone(ZoneId.systemDefault())
