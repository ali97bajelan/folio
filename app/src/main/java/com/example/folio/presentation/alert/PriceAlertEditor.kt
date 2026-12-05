package com.example.folio.presentation.alert

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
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
import com.example.folio.presentation.design.FolioPage
import com.example.folio.presentation.design.FolioPrimaryButton
import com.example.folio.presentation.design.FolioSecondaryButton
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

    FolioPage(title = title, showHeading = false) {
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
            FolioCard(Modifier.fillMaxWidth()) {
                Text(option.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                FolioFinancialValue(
                    value = option.sourceDescription,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                )
                Spacer(Modifier.height(FolioSpacing.small))
                val quoteValue = option.latestValue
                val unit = option.unit
                if (quoteValue != null && unit != null) {
                    FolioFinancialValue(
                        value = buildString {
                            append(formatAlertValue(quoteValue, locale))
                            if (option.target !is PriceAlertTarget.Formula) {
                                append(" ").append(displayAlertUnit(unit))
                            }
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    option.quoteAt?.let { quoteAt ->
                        Text(
                            text = stringResource(R.string.price_alert_quote_age, quoteAge(quoteAt, Instant.now())),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    option.waitReason?.let { reason ->
                        FolioStateMessage(
                            message = stringResource(waitReasonString(reason)),
                            kind = FolioMessageKind.Info,
                        )
                    }
                } else if (option.target == null) {
                    FolioStateMessage(
                        message = stringResource(R.string.price_alert_currency_waiting),
                        kind = FolioMessageKind.Info,
                    )
                } else {
                    FolioStateMessage(
                        message = stringResource(
                            R.string.price_alert_waiting_for_quote,
                            stringResource(waitReasonString(option.waitReason)),
                        ),
                        kind = FolioMessageKind.Info,
                    )
                }
            }
        }

        FolioChoiceChips(
            options = PriceAlertCondition.entries,
            selected = editor.condition,
            onSelected = viewModel::updateCondition,
            label = stringResource(R.string.price_alert_condition),
            optionLabel = { condition ->
                stringResource(
                    if (condition == PriceAlertCondition.AT_OR_ABOVE) {
                        R.string.price_alert_at_or_above
                    } else {
                        R.string.price_alert_at_or_below
                    },
                )
            },
        )
        if (editor.conditionError) {
            FolioStateMessage(
                message = stringResource(R.string.price_alert_condition_required),
                kind = FolioMessageKind.Error,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        val target = editor.targetOption?.target
        val parsed = target?.let { parseAlertThreshold(editor.thresholdText, locale, it) }
        val lastPrice = editor.targetOption?.latestValue?.takeIf {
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
        val visibleThresholdError = editor.thresholdError
            ?.takeUnless {
                it == AlertThresholdError.MUST_EXCEED_CURRENT_PRICE ||
                    it == AlertThresholdError.MUST_BE_BELOW_CURRENT_PRICE
            }
            ?: thresholdDirectionError
        FolioField(
            value = editor.thresholdText,
            onValueChange = viewModel::updateThreshold,
            label = stringResource(
                R.string.price_alert_threshold_label,
                targetUnit(editor.targetOption),
            ),
            modifier = Modifier.fillMaxWidth(),
            isError = visibleThresholdError != null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            supportingText = visibleThresholdError?.let { stringResource(thresholdErrorString(it)) },
        )
        if (target is PriceAlertTarget.Market && lastPrice != null && lastPrice.signum() > 0) {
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
                optionLabel = { percentage ->
                    formatAlertDelta(alertPercentageChange(percentage), locale).removePrefix("+")
                },
            )
        }
        deltaFromLastPrice?.let { delta ->
            val semanticColors = LocalFolioSemanticColors.current
            val deltaColor = when (editor.condition) {
                PriceAlertCondition.AT_OR_ABOVE -> semanticColors.gain
                PriceAlertCondition.AT_OR_BELOW -> semanticColors.loss
                null -> if (delta.signum() >= 0) semanticColors.gain else semanticColors.loss
            }
            Text(
                text = stringResource(
                    R.string.price_alert_delta_from_last_price,
                    formatAlertDelta(delta, locale),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = FolioSpacing.small, top = FolioSpacing.extraSmall),
                style = MaterialTheme.typography.bodySmall,
                color = deltaColor,
            )
        }

        if (target is PriceAlertTarget.Formula) {
            FolioStateMessage(
                message = stringResource(R.string.price_alert_formula_snapshot_note),
                kind = FolioMessageKind.Info,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        editor.sourceTriggerEvent?.let { event ->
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

        FolioStateMessage(
            message = stringResource(R.string.price_alert_schedule_guidance),
            kind = FolioMessageKind.Info,
            modifier = Modifier.fillMaxWidth(),
        )

        val freshValue = (editor.targetOption?.preview as? AlertObservationResult.Ready)?.value
        if (
            target != null &&
            parsed is AlertThresholdResult.Valid &&
            freshValue != null &&
            editor.condition?.let { PriceAlertEvaluator.matches(it, freshValue, parsed.value) } == true
        ) {
            FolioStateMessage(
                message = stringResource(R.string.price_alert_may_trigger_next_check),
                kind = FolioMessageKind.Info,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(Modifier.height(FolioSpacing.small))
        if (state.notice == PriceAlertNotice.CONFLICT) {
            FolioStateMessage(
                message = stringResource(R.string.price_alert_changed_elsewhere),
                kind = FolioMessageKind.Error,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        FolioButtonRow {
            FolioSecondaryButton(
                text = stringResource(R.string.cancel),
                onClick = {
                    viewModel.cancelEditor()
                    onCancel()
                },
                modifier = Modifier.weight(1f),
            )
            FolioPrimaryButton(
                text = stringResource(R.string.price_alert_save),
                onClick = { scope.launch { viewModel.save(locale) } },
                modifier = Modifier.weight(1f),
                enabled = editor.targetOption?.canSave == true &&
                    editor.thresholdText.isNotBlank() &&
                    thresholdDirectionError == null,
            )
        }
    }
}

private val AlertPercentageSuggestions = listOf(-5, -2, 2, 5)

private fun alertPercentageChange(percentage: Int): BigDecimal =
    BigDecimal.valueOf(percentage.toLong()).movePointLeft(2)

@Composable
private fun targetUnit(option: PriceAlertTargetOption?): String =
    when (val target = option?.target) {
        is PriceAlertTarget.Market -> displayAlertUnit(target.expectedCurrency)
        is PriceAlertTarget.Formula -> stringResource(R.string.price_alert_formula_value)
        null -> stringResource(R.string.price_alert_unit_after_quote)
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
