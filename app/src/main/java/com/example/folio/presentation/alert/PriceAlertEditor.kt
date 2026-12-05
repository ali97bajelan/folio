package com.example.folio.presentation.alert

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.folio.R
import com.example.folio.data.alert.AlertObservationResult
import com.example.folio.data.alert.PriceAlertCondition
import com.example.folio.data.alert.PriceAlertEvaluator
import com.example.folio.data.alert.PriceAlertTarget
import com.example.folio.presentation.design.FolioButtonRow
import com.example.folio.presentation.design.FolioCard
import com.example.folio.presentation.design.FolioChoiceChips
import com.example.folio.presentation.design.FolioField
import com.example.folio.presentation.design.FolioFinancialValue
import com.example.folio.presentation.design.FolioMinimumTouchTarget
import com.example.folio.presentation.design.FolioPage
import com.example.folio.presentation.design.FolioPrimaryButton
import com.example.folio.presentation.design.FolioSecondaryButton
import com.example.folio.presentation.design.FolioShapeTokens
import com.example.folio.presentation.design.FolioSpacing
import com.example.folio.presentation.design.FolioStateMessage
import com.example.folio.presentation.design.FolioMessageKind
import com.example.folio.presentation.design.FolioSelector
import com.example.folio.presentation.design.LocalFolioSemanticColors
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun PriceAlertEditor(
    viewModel: PriceAlertsViewModel,
    locale: Locale,
    onDone: () -> Unit,
    onExistingAlert: (Long) -> Unit,
    onCancel: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val editor = state.editor
    val scope = rememberCoroutineScope()
    val title = stringResource(if (editor?.id == null) R.string.price_alert_new else R.string.price_alert_edit)
    var editorWasOpened by remember { mutableStateOf(false) }

    LaunchedEffect(editor) {
        if (editor != null) editorWasOpened = true
    }
    LaunchedEffect(state.notice, editor, editorWasOpened) {
        if (
            editorWasOpened &&
            editor == null &&
            state.notice in setOf(
                PriceAlertNotice.SAVED,
                PriceAlertNotice.EXISTING,
                PriceAlertNotice.TRIGGERED_IMMEDIATELY,
            )
        ) {
            editorWasOpened = false
            if (state.notice == PriceAlertNotice.EXISTING) {
                state.selectedAlert?.id?.let(onExistingAlert) ?: onDone()
            } else {
                onDone()
            }
        }
    }

    val target = editor?.targetOption?.target
    val parsed = if (editor != null && target != null) {
        parseAlertThreshold(editor.thresholdText, locale, target)
    } else {
        null
    }
    val lastPrice = editor?.targetOption?.latestValue?.takeIf {
        target is PriceAlertTarget.Market && it.signum() > 0
    }
    val deltaFromLastPrice = (parsed as? AlertThresholdResult.Valid)?.value?.let { threshold ->
        lastPrice?.let { price ->
            threshold.subtract(price).divide(price, MathContext.DECIMAL64)
        }
    }
    val thresholdDirectionError = target?.let { selectedTarget ->
        (parsed as? AlertThresholdResult.Valid)?.let {
            alertThresholdDirectionError(
                target = selectedTarget,
                condition = editor.condition,
                threshold = it.value,
                currentPrice = lastPrice,
            )
        }
    }
    val visibleThresholdError = editor?.thresholdError
        ?.takeUnless {
            it == AlertThresholdError.MUST_EXCEED_CURRENT_PRICE ||
                it == AlertThresholdError.MUST_BE_BELOW_CURRENT_PRICE
        }
        ?: thresholdDirectionError

    FolioPage(
        title = title,
        showHeading = false,
        contentTopSpacing = FolioSpacing.small,
        footer = {
            if (editor != null && !state.targetsLoading) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Column {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        FolioButtonRow(
                            modifier = Modifier.padding(
                                horizontal = FolioSpacing.large,
                                vertical = FolioSpacing.medium,
                            ),
                        ) {
                            FolioSecondaryButton(
                                text = stringResource(R.string.cancel),
                                onClick = {
                                    viewModel.cancelEditor()
                                    onCancel()
                                },
                                modifier = Modifier.weight(1f),
                                shape = FolioShapeTokens.medium,
                            )
                            FolioPrimaryButton(
                                text = stringResource(R.string.price_alert_save),
                                onClick = { scope.launch { viewModel.save(locale) } },
                                modifier = Modifier.weight(1f),
                                shape = FolioShapeTokens.medium,
                                enabled = editor.targetOption?.canSave == true &&
                                    editor.thresholdText.isNotBlank() &&
                                    thresholdDirectionError == null,
                            )
                        }
                    }
                }
            }
        },
    ) {
        if (editor == null) {
            FolioStateMessage(
                message = stringResource(R.string.loading),
                kind = FolioMessageKind.Loading,
                modifier = Modifier.fillMaxWidth(),
            )
            return@FolioPage
        }

        if (state.notice == PriceAlertNotice.SOURCE_CHANGED) {
            FolioStateMessage(
                title = stringResource(R.string.price_alert_source_changed),
                message = stringResource(R.string.price_alert_source_changed_message),
                kind = FolioMessageKind.Info,
            )
        }

        if (state.targetsLoading) {
            FolioStateMessage(
                message = stringResource(R.string.price_alert_loading_targets),
                kind = FolioMessageKind.Loading,
                modifier = Modifier.fillMaxWidth(),
            )
            return@FolioPage
        }

        val options = state.targetOptions
        val placeholder = PriceAlertTargetOption(
            identity = "",
            displayName = stringResource(R.string.price_alert_choose_target),
            sourceDescription = "",
            target = null,
        )
        if (options.isNotEmpty()) {
            FolioSelector(
                options = options,
                selected = editor.targetOption ?: placeholder,
                onSelected = { viewModel.selectTarget(it.identity) },
                label = stringResource(R.string.price_alert_target),
                optionLabel = { option ->
                    if (option.target is PriceAlertTarget.Market) {
                        "${option.displayName} · ${option.sourceDescription}"
                    } else {
                        option.displayName
                    }
                },
                labelAbove = true,
            )
        } else {
            FolioStateMessage(
                title = stringResource(R.string.price_alert_no_targets_title),
                message = stringResource(R.string.price_alert_no_targets_message),
                kind = FolioMessageKind.Empty,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        editor.targetOption?.let { option ->
            Spacer(Modifier.height(FolioSpacing.small))
            val symbol = (option.target as? PriceAlertTarget.Market)?.symbol
                ?.substringBefore('-')
                ?.substringBefore('/')
                ?.take(4)
                ?.ifBlank { "FX" }
                ?: "FX"
            FolioCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = FolioSpacing.medium,
            ) {
                val semanticColors = LocalFolioSemanticColors.current
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(FolioSpacing.small),
                ) {
                    Surface(
                        modifier = Modifier.size(FolioMinimumTouchTarget),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = symbol,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(FolioSpacing.extraSmall),
                    ) {
                        Text(
                            text = option.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        FolioFinancialValue(
                            value = option.sourceDescription,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    option.quoteAt?.let { quoteAt ->
                        Surface(
                            shape = FolioShapeTokens.pill,
                            color = MaterialTheme.colorScheme.surface,
                        ) {
                            Row(
                                modifier = Modifier.padding(
                                    horizontal = FolioSpacing.small,
                                    vertical = FolioSpacing.extraSmall,
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(FolioSpacing.extraSmall),
                            ) {
                                Box(
                                    Modifier
                                        .size(FolioSpacing.extraSmall)
                                        .clip(CircleShape)
                                        .background(semanticColors.gain),
                                )
                                Text(
                                    text = quoteAge(quoteAt, Instant.now()),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = FolioSpacing.small),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                val quoteValue = option.latestValue
                val unit = option.unit
                if (quoteValue != null && unit != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FolioFinancialValue(
                                value = formatAlertValue(quoteValue, locale),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.width(FolioSpacing.extraSmall))
                            if (option.target !is PriceAlertTarget.Formula) {
                                Text(
                                    text = displayAlertUnit(unit),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (option.target is PriceAlertTarget.Market) {
                            TextButton(
                                onClick = { viewModel.updateThreshold(formatAlertValue(quoteValue, locale)) },
                                modifier = Modifier.heightIn(min = FolioMinimumTouchTarget),
                            ) {
                                Text(
                                    text = stringResource(R.string.price_alert_use_current),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                    option.waitReason?.let { reason ->
                        FolioStateMessage(
                            message = stringResource(waitReasonString(reason)),
                            kind = FolioMessageKind.Info,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else if (option.target == null) {
                    FolioStateMessage(
                        message = stringResource(R.string.price_alert_currency_waiting),
                        kind = FolioMessageKind.Info,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    FolioStateMessage(
                        message = stringResource(
                            R.string.price_alert_waiting_for_quote,
                            stringResource(waitReasonString(option.waitReason)),
                        ),
                        kind = FolioMessageKind.Info,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        Spacer(Modifier.height(FolioSpacing.medium))
        PriceAlertConditionSelector(
            selected = editor.condition,
            label = stringResource(R.string.price_alert_condition),
            aboveLabel = stringResource(R.string.price_alert_at_or_above),
            belowLabel = stringResource(R.string.price_alert_at_or_below),
            onSelected = viewModel::updateCondition,
        )
        if (editor.conditionError) {
            Text(
                text = stringResource(R.string.price_alert_condition_required),
                modifier = Modifier.padding(
                    start = FolioSpacing.small,
                    top = FolioSpacing.extraSmall,
                ),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        Spacer(Modifier.height(FolioSpacing.medium))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.price_alert_target_value),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            deltaFromLastPrice?.let { delta ->
                val semanticColors = LocalFolioSemanticColors.current
                val (deltaColor, deltaContainer) = when (editor.condition) {
                    PriceAlertCondition.AT_OR_ABOVE -> semanticColors.gain to semanticColors.gainContainer
                    PriceAlertCondition.AT_OR_BELOW -> semanticColors.loss to semanticColors.lossContainer
                    null -> if (delta.signum() >= 0) {
                        semanticColors.gain to semanticColors.gainContainer
                    } else {
                        semanticColors.loss to semanticColors.lossContainer
                    }
                }
                Surface(
                    shape = FolioShapeTokens.pill,
                    color = deltaContainer,
                ) {
                    Text(
                        text = stringResource(
                            R.string.price_alert_delta_from_last_price,
                            formatAlertDelta(delta, locale),
                        ),
                        modifier = Modifier.padding(
                            horizontal = FolioSpacing.small,
                            vertical = FolioSpacing.extraSmall,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = deltaColor,
                    )
                }
            }
        }
        Spacer(Modifier.height(FolioSpacing.extraSmall))
        FolioField(
            value = editor.thresholdText,
            onValueChange = viewModel::updateThreshold,
            label = null,
            modifier = Modifier.fillMaxWidth(),
            isError = visibleThresholdError != null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            supportingText = visibleThresholdError?.let { stringResource(thresholdErrorString(it)) },
            suffix = if (target is PriceAlertTarget.Market) {
                {
                    Text(
                        text = displayAlertUnit(target.expectedCurrency),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                null
            },
        )
        if (target is PriceAlertTarget.Market && lastPrice != null) {
            FolioChoiceChips(
                options = AlertPercentageSuggestions,
                selected = null,
                onSelected = { percentage ->
                    val change = alertPercentageChange(percentage)
                    val condition = if (percentage > 0) {
                        PriceAlertCondition.AT_OR_ABOVE
                    } else {
                        PriceAlertCondition.AT_OR_BELOW
                    }
                    viewModel.updateCondition(condition)
                    val suggestedTarget = lastPrice.multiply(BigDecimal.ONE.add(change))
                    viewModel.updateThreshold(formatAlertValue(suggestedTarget, locale))
                },
                modifier = Modifier.fillMaxWidth(),
                equalWidth = true,
                optionLabel = { percentage ->
                    formatAlertDelta(alertPercentageChange(percentage), locale).removePrefix("+")
                },
            )
        }

        if (target is PriceAlertTarget.Formula) {
            Spacer(Modifier.height(FolioSpacing.small))
            FolioStateMessage(
                message = stringResource(R.string.price_alert_formula_snapshot_note),
                kind = FolioMessageKind.Info,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        editor.sourceTriggerEvent?.let { event ->
            Spacer(Modifier.height(FolioSpacing.small))
            FolioStateMessage(
                title = stringResource(R.string.price_alert_set_again),
                message = if (editor.targetOption?.target is PriceAlertTarget.Formula) {
                    stringResource(
                        R.string.price_alert_original_formula_trigger,
                        formatAlertValue(event.observedValue, locale),
                        alertDateTime(event.triggeredAt, locale),
                    )
                } else {
                    stringResource(
                        R.string.price_alert_original_trigger,
                        formatAlertValue(event.observedValue, locale),
                        displayAlertUnit(event.unit),
                        alertDateTime(event.triggeredAt, locale),
                    )
                },
                kind = FolioMessageKind.Info,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(Modifier.height(FolioSpacing.medium))
        AlertInfoCallout(stringResource(R.string.price_alert_schedule_guidance))

        val freshValue = (editor.targetOption?.preview as? AlertObservationResult.Ready)?.value
        if (
            target != null &&
            parsed is AlertThresholdResult.Valid &&
            freshValue != null &&
            editor.condition?.let { PriceAlertEvaluator.matches(it, freshValue, parsed.value) } == true
        ) {
            Spacer(Modifier.height(FolioSpacing.small))
            FolioStateMessage(
                message = stringResource(R.string.price_alert_may_trigger_next_check),
                kind = FolioMessageKind.Info,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (state.notice == PriceAlertNotice.CONFLICT) {
            Spacer(Modifier.height(FolioSpacing.small))
            FolioStateMessage(
                message = stringResource(R.string.price_alert_changed_elsewhere),
                kind = FolioMessageKind.Error,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(Modifier.height(FolioSpacing.medium))
    }
}

private val AlertPercentageSuggestions = listOf(-5, -2, 2, 5)

private fun alertPercentageChange(percentage: Int): BigDecimal =
    BigDecimal.valueOf(percentage.toLong()).movePointLeft(2)

@Composable
private fun PriceAlertConditionSelector(
    selected: PriceAlertCondition?,
    label: String,
    aboveLabel: String,
    belowLabel: String,
    onSelected: (PriceAlertCondition) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.extraSmall)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(FolioShapeTokens.medium)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(FolioSpacing.extraSmall)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(FolioSpacing.extraSmall),
        ) {
            PriceAlertConditionOption(
                modifier = Modifier.weight(1f),
                label = aboveLabel,
                marker = "↗",
                selected = selected == PriceAlertCondition.AT_OR_ABOVE,
                onClick = { onSelected(PriceAlertCondition.AT_OR_ABOVE) },
            )
            PriceAlertConditionOption(
                modifier = Modifier.weight(1f),
                label = belowLabel,
                marker = "↘",
                selected = selected == PriceAlertCondition.AT_OR_BELOW,
                onClick = { onSelected(PriceAlertCondition.AT_OR_BELOW) },
            )
        }
    }
}

@Composable
private fun PriceAlertConditionOption(
    modifier: Modifier = Modifier,
    label: String,
    marker: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surface
    }
    Box(
        modifier
            .heightIn(min = FolioMinimumTouchTarget)
            .clip(FolioShapeTokens.small)
            .background(containerColor)
            .border(
                width = 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = FolioShapeTokens.small,
            )
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.RadioButton,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = FolioSpacing.small),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FolioSpacing.extraSmall),
        ) {
            Text(
                text = marker,
                style = MaterialTheme.typography.bodyMedium,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.primary
                },
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AlertInfoCallout(message: String) {
    val semanticColors = LocalFolioSemanticColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = FolioShapeTokens.medium,
        color = semanticColors.warningContainer,
    ) {
        Row(
            modifier = Modifier.padding(FolioSpacing.medium),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(FolioSpacing.small),
        ) {
            Text(
                text = "ⓘ",
                style = MaterialTheme.typography.titleSmall,
                color = semanticColors.warning,
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = semanticColors.warning,
            )
        }
    }
}

@Composable
private fun displayAlertUnit(unit: String): String =
    if (unit.equals("IRT", ignoreCase = true)) {
        stringResource(R.string.price_alert_unit_irt)
    } else {
        unit
    }

@Composable
private fun quoteAge(quotedAt: Instant, now: Instant): String {
    val elapsed = Duration.between(quotedAt, now).coerceAtLeast(Duration.ZERO)
    return when {
        elapsed < Duration.ofMinutes(1) -> stringResource(R.string.last_updated_just_now)
        elapsed < Duration.ofHours(1) -> pluralStringResource(
            R.plurals.last_updated_minutes_ago,
            elapsed.toMinutes().toInt(),
            elapsed.toMinutes().toInt(),
        )
        elapsed < Duration.ofDays(1) -> pluralStringResource(
            R.plurals.last_updated_hours_ago,
            elapsed.toHours().toInt(),
            elapsed.toHours().toInt(),
        )
        else -> pluralStringResource(
            R.plurals.last_updated_days_ago,
            elapsed.toDays().toInt(),
            elapsed.toDays().toInt(),
        )
    }
}

private fun alertDateTime(value: Instant, locale: Locale): String =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", locale)
        .withZone(ZoneId.systemDefault())
        .format(value)

private fun formatAlertDelta(delta: BigDecimal, locale: Locale): String {
    val formatter = NumberFormat.getPercentInstance(locale).apply {
        minimumFractionDigits = 0
        maximumFractionDigits = 2
        roundingMode = RoundingMode.HALF_UP
    }
    val formatted = formatter.format(delta)
    return if (delta.signum() > 0) "+$formatted" else formatted
}

private fun waitReasonString(reason: com.example.folio.data.alert.AlertObservationWaitReason?): Int =
    when (reason) {
        com.example.folio.data.alert.AlertObservationWaitReason.QUOTE_FAILED -> R.string.price_alert_data_failed
        com.example.folio.data.alert.AlertObservationWaitReason.QUOTE_STALE -> R.string.price_alert_data_stale
        com.example.folio.data.alert.AlertObservationWaitReason.QUOTE_UNSUPPORTED,
        com.example.folio.data.alert.AlertObservationWaitReason.INVALID_SAMPLE,
        com.example.folio.data.alert.AlertObservationWaitReason.UNIT_MISMATCH -> R.string.price_alert_data_unavailable
        com.example.folio.data.alert.AlertObservationWaitReason.QUOTE_FUTURE -> R.string.price_alert_data_future
        com.example.folio.data.alert.AlertObservationWaitReason.DIVISION_BY_ZERO -> R.string.price_alert_formula_invalid
        else -> R.string.price_alert_data_waiting
    }

private fun thresholdErrorString(error: AlertThresholdError): Int =
    when (error) {
        AlertThresholdError.REQUIRED -> R.string.price_alert_threshold_required
        AlertThresholdError.INVALID_NUMBER -> R.string.price_alert_threshold_invalid
        AlertThresholdError.AMBIGUOUS_GROUPING -> R.string.price_alert_threshold_grouping
        AlertThresholdError.MUST_BE_POSITIVE -> R.string.price_alert_threshold_positive
        AlertThresholdError.MUST_EXCEED_CURRENT_PRICE ->
            R.string.price_alert_threshold_must_exceed_current
        AlertThresholdError.MUST_BE_BELOW_CURRENT_PRICE ->
            R.string.price_alert_threshold_must_be_below_current
        AlertThresholdError.UNKNOWN_MARKET_CURRENCY -> R.string.price_alert_currency_waiting
    }
