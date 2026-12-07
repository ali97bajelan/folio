package com.example.folio.presentation.alert

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.folio.R
import com.example.folio.data.alert.AlertObservationWaitReason
import com.example.folio.data.alert.PriceAlert
import com.example.folio.data.alert.PriceAlertCondition
import com.example.folio.data.alert.PriceAlertDeliveryStatus
import com.example.folio.data.alert.PriceAlertStatus
import com.example.folio.data.alert.PriceAlertTarget
import com.example.folio.presentation.design.FolioCard
import com.example.folio.presentation.design.FolioDestructiveButton
import com.example.folio.presentation.design.FolioFinancialValue
import com.example.folio.presentation.design.FolioIconAction
import com.example.folio.presentation.design.FolioListRow
import com.example.folio.presentation.design.FolioMessageKind
import com.example.folio.presentation.design.FolioPage
import com.example.folio.presentation.design.FolioPrimaryButton
import com.example.folio.presentation.design.FolioSecondaryButton
import com.example.folio.presentation.design.FolioSpacing
import com.example.folio.presentation.design.FolioStateMessage
import com.example.folio.presentation.design.FolioDialog
import com.example.folio.presentation.design.LocalFolioSemanticColors
import com.example.folio.util.withEnglishDigits
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun PriceAlertsScreen(
    viewModel: PriceAlertsViewModel,
    onNewAlert: () -> Unit,
    onOpenAlert: (Long) -> Unit,
    onEditAlert: (Long) -> Unit,
    onSetAgain: (Long) -> Unit,
    onNotificationSettings: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var deleteAlertId by rememberSaveable { mutableLongStateOf(0L) }
    var deleteAlertRevision by rememberSaveable { mutableLongStateOf(0L) }

    LaunchedEffect(context) {
        viewModel.updateNotificationAccess(
            resolvePriceAlertNotificationAccess(context, viewModel.state.value.notificationAccess),
        )
    }
    DisposableEffect(lifecycleOwner, context, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.updateNotificationAccess(
                    resolvePriceAlertNotificationAccess(context, viewModel.state.value.notificationAccess),
                )
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val deleteTarget = state.alerts.firstOrNull { it.id == deleteAlertId }
    if (deleteTarget != null) {
        FolioDialog(
            title = androidx.compose.ui.res.stringResource(R.string.price_alert_delete_title),
            text = androidx.compose.ui.res.stringResource(R.string.price_alert_delete_message, deleteTarget.target.displayName),
            confirmText = androidx.compose.ui.res.stringResource(R.string.delete),
            dismissText = androidx.compose.ui.res.stringResource(R.string.cancel),
            destructive = true,
            onConfirm = {
                scope.launch {
                    viewModel.delete(deleteTarget.id, deleteAlertRevision)
                    deleteAlertId = 0L
                    deleteAlertRevision = 0L
                }
            },
            onDismiss = {
                deleteAlertId = 0L
                deleteAlertRevision = 0L
            },
        )
    }

    FolioPage(
        title = androidx.compose.ui.res.stringResource(R.string.price_alerts_title),
        subtitle = androidx.compose.ui.res.stringResource(R.string.price_alerts_hint),
        actions = {
            FolioPrimaryButton(
                text = androidx.compose.ui.res.stringResource(R.string.price_alert_new),
                onClick = onNewAlert,
            )
        },
    ) {
        NotificationAccessMessage(
            access = state.notificationAccess,
            hasSavedAlerts = state.alertsLoading || state.alerts.isNotEmpty(),
            onSettings = onNotificationSettings,
        )

        when {
            state.alertsLoading -> FolioStateMessage(
                message = androidx.compose.ui.res.stringResource(R.string.loading),
                kind = FolioMessageKind.Loading,
                modifier = Modifier.fillMaxWidth(),
            )

            state.alerts.isEmpty() -> FolioStateMessage(
                title = androidx.compose.ui.res.stringResource(R.string.price_alert_empty_title),
                message = androidx.compose.ui.res.stringResource(R.string.price_alert_empty_message),
                kind = FolioMessageKind.Empty,
                modifier = Modifier.fillMaxWidth(),
            )

            else -> state.alerts.forEach { alert ->
                PriceAlertListCard(
                    alert = alert,
                    onOpen = { onOpenAlert(alert.id) },
                    onEdit = { onEditAlert(alert.id) },
                    onPause = { scope.launch { viewModel.pause(alert.id) } },
                    onResume = { scope.launch { viewModel.resume(alert.id) } },
                    onSetAgain = { onSetAgain(alert.id) },
                    onDelete = {
                        deleteAlertId = alert.id
                        deleteAlertRevision = alert.revision
                    },
                )
            }
        }

        when (state.notice) {
            PriceAlertNotice.SAVED -> FolioStateMessage(
                message = androidx.compose.ui.res.stringResource(R.string.price_alert_saved),
                kind = FolioMessageKind.Success,
            )
            PriceAlertNotice.SOURCE_CHANGED -> FolioStateMessage(
                title = androidx.compose.ui.res.stringResource(R.string.price_alert_source_changed),
                message = androidx.compose.ui.res.stringResource(R.string.price_alert_source_changed_message),
                kind = FolioMessageKind.Info,
            )
            PriceAlertNotice.CONFLICT -> FolioStateMessage(
                message = androidx.compose.ui.res.stringResource(R.string.price_alert_changed_elsewhere),
                kind = FolioMessageKind.Info,
            )
            PriceAlertNotice.DELETED -> FolioStateMessage(
                message = androidx.compose.ui.res.stringResource(R.string.price_alert_deleted),
                kind = FolioMessageKind.Success,
            )
            PriceAlertNotice.EXISTING -> FolioStateMessage(
                title = androidx.compose.ui.res.stringResource(R.string.price_alert_duplicate_title),
                message = androidx.compose.ui.res.stringResource(R.string.price_alert_duplicate_message),
                kind = FolioMessageKind.Info,
            )
            PriceAlertNotice.TRIGGERED_IMMEDIATELY -> FolioStateMessage(
                message = androidx.compose.ui.res.stringResource(R.string.price_alert_may_trigger_next_check),
                kind = FolioMessageKind.Info,
            )
            PriceAlertNotice.MISSING -> FolioStateMessage(
                message = androidx.compose.ui.res.stringResource(R.string.price_alert_missing),
                kind = FolioMessageKind.Info,
            )
            else -> Unit
        }
    }
}

@Composable
private fun NotificationAccessMessage(
    access: PriceAlertNotificationAccess,
    hasSavedAlerts: Boolean,
    onSettings: () -> Unit,
) {
    when (access) {
        PriceAlertNotificationAccess.ENABLED, PriceAlertNotificationAccess.UNKNOWN -> Unit
        PriceAlertNotificationAccess.PERMISSION_REQUIRED -> FolioStateMessage(
            title = androidx.compose.ui.res.stringResource(
                if (hasSavedAlerts) R.string.price_alert_notifications_blocked else R.string.price_alert_notifications_needed,
            ),
            message = androidx.compose.ui.res.stringResource(
                if (hasSavedAlerts) R.string.price_alert_notifications_blocked_message
                else R.string.price_alert_notifications_after_save,
            ),
            kind = FolioMessageKind.Info,
            actionLabel = if (hasSavedAlerts) androidx.compose.ui.res.stringResource(R.string.price_alert_notification_settings) else null,
            onAction = onSettings.takeIf { hasSavedAlerts },
            modifier = Modifier.fillMaxWidth(),
        )
        PriceAlertNotificationAccess.PERMISSION_DENIED,
        PriceAlertNotificationAccess.BLOCKED -> FolioStateMessage(
            title = androidx.compose.ui.res.stringResource(R.string.price_alert_notifications_blocked),
            message = androidx.compose.ui.res.stringResource(R.string.price_alert_notifications_blocked_message),
            kind = FolioMessageKind.Info,
            actionLabel = androidx.compose.ui.res.stringResource(R.string.price_alert_notification_settings),
            onAction = onSettings,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PriceAlertListCard(
    alert: PriceAlert,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onSetAgain: () -> Unit,
    onDelete: () -> Unit,
) {
    val semanticColors = LocalFolioSemanticColors.current
    val deliveryBlocked =
        alert.status == PriceAlertStatus.TRIGGERED &&
            alert.triggerEvent?.deliveryStatus == PriceAlertDeliveryStatus.BLOCKED
    val statusText = androidx.compose.ui.res.stringResource(
        if (deliveryBlocked) R.string.price_alert_status_triggered_blocked else statusString(alert.status),
    )
    val rowDescription = androidx.compose.ui.res.stringResource(
        R.string.price_alert_row_accessibility,
        alert.target.displayName,
        statusText,
        conditionLabel(alert.condition),
        formatAlertValue(alert.threshold),
        alertUnit(alert),
    )
    FolioCard(Modifier.fillMaxWidth()) {
        FolioListRow(
            modifier = Modifier.fillMaxWidth().semantics {
                contentDescription = rowDescription
                role = Role.Button
            },
            onClick = onOpen,
            trailing = {
                Text(
                    text = statusText,
                    color = when (alert.status) {
                        PriceAlertStatus.ENABLED -> semanticColors.gain
                        PriceAlertStatus.PAUSED -> semanticColors.warning
                        PriceAlertStatus.TRIGGERED -> semanticColors.loss
                    },
                    style = MaterialTheme.typography.labelLarge,
                )
            },
        ) {
            Text(alert.target.displayName, fontWeight = FontWeight.SemiBold)
            when (val target = alert.target) {
                is PriceAlertTarget.Market -> FolioFinancialValue(
                    value = "${target.symbol} · ${target.key.provider}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                is PriceAlertTarget.Formula -> FolioFinancialValue(
                    value = target.expression,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
            FolioFinancialValue(
                value = thresholdSummary(alert),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            AlertCheckSummary(alert)
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(FolioSpacing.small),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.small),
        ) {
            if (alert.status == PriceAlertStatus.TRIGGERED) {
                FolioSecondaryButton(
                    text = androidx.compose.ui.res.stringResource(R.string.price_alert_set_again),
                    onClick = onSetAgain,
                )
            } else {
                FolioSecondaryButton(
                    text = androidx.compose.ui.res.stringResource(R.string.edit),
                    onClick = onEdit,
                )
                FolioSecondaryButton(
                    text = androidx.compose.ui.res.stringResource(
                        if (alert.status == PriceAlertStatus.PAUSED) R.string.price_alert_resume else R.string.price_alert_pause,
                    ),
                    onClick = if (alert.status == PriceAlertStatus.PAUSED) onResume else onPause,
                )
            }
            FolioDestructiveButton(
                text = androidx.compose.ui.res.stringResource(R.string.delete),
                onClick = onDelete,
            )
        }
    }
    Spacer(Modifier.height(FolioSpacing.medium))
}

@Composable
private fun AlertCheckSummary(alert: PriceAlert) {
    val check = alert.lastCheck ?: return
    check.observation?.let { observation ->
        FolioFinancialValue(
            value = if (alert.target is PriceAlertTarget.Formula) {
                androidx.compose.ui.res.stringResource(
                    R.string.price_alert_last_formula_observation,
                    formatAlertValue(observation.value),
                    alertDateTime(observation.quoteAt),
                )
            } else {
                androidx.compose.ui.res.stringResource(
                    R.string.price_alert_last_observation,
                    formatAlertValue(observation.value),
                    displayAlertUnit(observation.unit),
                    alertDateTime(observation.quoteAt),
                )
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    check.waitReason?.let { reason ->
        Text(
            text = androidx.compose.ui.res.stringResource(waitReasonString(reason)),
            style = MaterialTheme.typography.bodySmall,
            color = LocalFolioSemanticColors.current.warning,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PriceAlertDetailScreen(
    alertId: Long,
    viewModel: PriceAlertsViewModel,
    onEdit: (Long) -> Unit,
    onSetAgain: (Long) -> Unit,
    onDeleted: () -> Unit,
    onNotificationSettings: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var deleteRevision by rememberSaveable { mutableLongStateOf(0L) }
    val alert = state.selectedAlert?.takeIf { it.id == alertId }

    if (deleteRevision != 0L && alert != null) {
        FolioDialog(
            title = androidx.compose.ui.res.stringResource(R.string.price_alert_delete_title),
            text = androidx.compose.ui.res.stringResource(R.string.price_alert_delete_message, alert.target.displayName),
            confirmText = androidx.compose.ui.res.stringResource(R.string.delete),
            dismissText = androidx.compose.ui.res.stringResource(R.string.cancel),
            destructive = true,
            onConfirm = {
                scope.launch {
                    val deleted = viewModel.delete(alert.id, deleteRevision)
                    deleteRevision = 0L
                    if (deleted) onDeleted()
                }
            },
            onDismiss = { deleteRevision = 0L },
        )
    }

    FolioPage(
        title = androidx.compose.ui.res.stringResource(R.string.price_alert_details),
        showHeading = false,
    ) {
        if (alert == null) {
            FolioStateMessage(
                message = androidx.compose.ui.res.stringResource(
                    if (state.notice == PriceAlertNotice.MISSING) R.string.price_alert_missing else R.string.loading,
                ),
                kind = if (state.notice == PriceAlertNotice.MISSING) FolioMessageKind.Info else FolioMessageKind.Loading,
                modifier = Modifier.fillMaxWidth(),
            )
            return@FolioPage
        }

        NotificationAccessMessage(
            access = state.notificationAccess,
            hasSavedAlerts = state.alertsLoading || state.alerts.isNotEmpty(),
            onSettings = onNotificationSettings,
        )
        if (state.notice == PriceAlertNotice.CONFLICT) {
            FolioStateMessage(
                message = androidx.compose.ui.res.stringResource(R.string.price_alert_changed_elsewhere),
                kind = FolioMessageKind.Error,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        FolioCard(Modifier.fillMaxWidth()) {
            Text(alert.target.displayName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                text = androidx.compose.ui.res.stringResource(statusString(alert.status)),
                color = when (alert.status) {
                    PriceAlertStatus.ENABLED -> LocalFolioSemanticColors.current.gain
                    PriceAlertStatus.PAUSED -> LocalFolioSemanticColors.current.warning
                    PriceAlertStatus.TRIGGERED -> LocalFolioSemanticColors.current.loss
                },
            )
            when (val target = alert.target) {
                is PriceAlertTarget.Market -> FolioFinancialValue(
                    value = "${target.symbol} · ${target.key.provider} · ${displayAlertUnit(target.expectedCurrency)}",
                )
                is PriceAlertTarget.Formula -> {
                    FolioFinancialValue(value = target.expression, maxLines = 3)
                    Text(
                        text = androidx.compose.ui.res.stringResource(R.string.price_alert_formula_snapshot_note),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            FolioFinancialValue(
                value = thresholdSummary(alert),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }

        alert.triggerEvent?.let { event ->
            Spacer(Modifier.height(FolioSpacing.medium))
            FolioCard(Modifier.fillMaxWidth()) {
                Text(
                    text = androidx.compose.ui.res.stringResource(R.string.price_alert_triggered_details),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                DetailLine(
                    androidx.compose.ui.res.stringResource(R.string.price_alert_observed_value),
                    displayedObservationValue(alert, event.observedValue, event.unit),
                )
                DetailLine(
                    androidx.compose.ui.res.stringResource(R.string.price_alert_trigger_target),
                    displayedObservationValue(alert, event.targetValue, event.unit),
                )
                DetailLine(
                    androidx.compose.ui.res.stringResource(R.string.price_alert_quote_time),
                    alertDateTime(event.quoteAt),
                )
                DetailLine(
                    androidx.compose.ui.res.stringResource(R.string.price_alert_trigger_time),
                    alertDateTime(event.triggeredAt),
                )
                DetailLine(
                    androidx.compose.ui.res.stringResource(R.string.price_alert_delivery),
                    androidx.compose.ui.res.stringResource(deliveryString(event.deliveryStatus)),
                )
            }
        }

        alert.lastCheck?.let { check ->
            Spacer(Modifier.height(FolioSpacing.medium))
            FolioCard(Modifier.fillMaxWidth()) {
                Text(
                    text = androidx.compose.ui.res.stringResource(R.string.price_alert_last_check),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                DetailLine(
                    androidx.compose.ui.res.stringResource(R.string.price_alert_checked_at),
                    alertDateTime(check.checkedAt),
                )
                check.observation?.let { observation ->
                    DetailLine(
                        androidx.compose.ui.res.stringResource(R.string.price_alert_latest_value),
                        displayedObservationValue(alert, observation.value, observation.unit),
                    )
                    DetailLine(
                        androidx.compose.ui.res.stringResource(R.string.price_alert_quote_time),
                        alertDateTime(observation.quoteAt),
                    )
                }
                check.waitReason?.let { reason ->
                    FolioStateMessage(
                        message = androidx.compose.ui.res.stringResource(waitReasonString(reason)),
                        kind = FolioMessageKind.Info,
                    )
                }
            }
        }

        Spacer(Modifier.height(FolioSpacing.medium))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(FolioSpacing.small),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.small),
        ) {
            when (alert.status) {
                PriceAlertStatus.ENABLED -> {
                    FolioSecondaryButton(
                        text = androidx.compose.ui.res.stringResource(R.string.edit),
                        onClick = { onEdit(alert.id) },
                    )
                    FolioSecondaryButton(
                        text = androidx.compose.ui.res.stringResource(R.string.price_alert_pause),
                        onClick = { scope.launch { viewModel.pause(alert.id) } },
                    )
                }
                PriceAlertStatus.PAUSED -> {
                    FolioSecondaryButton(
                        text = androidx.compose.ui.res.stringResource(R.string.edit),
                        onClick = { onEdit(alert.id) },
                    )
                    FolioSecondaryButton(
                        text = androidx.compose.ui.res.stringResource(R.string.price_alert_resume),
                        onClick = { scope.launch { viewModel.resume(alert.id) } },
                    )
                }
                PriceAlertStatus.TRIGGERED -> FolioSecondaryButton(
                    text = androidx.compose.ui.res.stringResource(R.string.price_alert_set_again),
                    onClick = { onSetAgain(alert.id) },
                )
            }
            FolioDestructiveButton(
                text = androidx.compose.ui.res.stringResource(R.string.delete),
                onClick = { deleteRevision = alert.revision },
            )
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FolioFinancialValue(value)
    }
}

@Composable
private fun conditionLabel(condition: PriceAlertCondition): String =
    androidx.compose.ui.res.stringResource(
        if (condition == PriceAlertCondition.AT_OR_ABOVE) R.string.price_alert_at_or_above else R.string.price_alert_at_or_below,
    )

@Composable
private fun alertUnit(alert: PriceAlert): String = when (val target = alert.target) {
    is PriceAlertTarget.Market -> displayAlertUnit(target.expectedCurrency)
    is PriceAlertTarget.Formula -> ""
}

@Composable
private fun thresholdSummary(alert: PriceAlert): String =
    "${conditionLabel(alert.condition)} ${formatAlertValue(alert.threshold)}${alertUnit(alert).let { if (it.isBlank()) "" else " $it" }}"

@Composable
private fun displayedObservationValue(alert: PriceAlert, value: BigDecimal, unit: String): String =
    buildString {
        append(formatAlertValue(value))
        if (alert.target is PriceAlertTarget.Market) append(" ").append(displayAlertUnit(unit))
    }

@Composable
private fun displayAlertUnit(unit: String): String =
    if (unit.equals("IRT", ignoreCase = true)) {
        androidx.compose.ui.res.stringResource(R.string.price_alert_unit_irt)
    } else {
        unit
    }

private fun alertDateTime(value: Instant): String =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.getDefault().withEnglishDigits())
        .withZone(ZoneId.systemDefault())
        .format(value)

private fun statusString(status: PriceAlertStatus): Int = when (status) {
    PriceAlertStatus.ENABLED -> R.string.price_alert_status_enabled
    PriceAlertStatus.PAUSED -> R.string.price_alert_status_paused
    PriceAlertStatus.TRIGGERED -> R.string.price_alert_status_triggered
}

private fun deliveryString(status: PriceAlertDeliveryStatus): Int = when (status) {
    PriceAlertDeliveryStatus.PENDING -> R.string.price_alert_delivery_pending
    PriceAlertDeliveryStatus.DELIVERED -> R.string.price_alert_delivery_delivered
    PriceAlertDeliveryStatus.BLOCKED -> R.string.price_alert_delivery_blocked
}

private fun waitReasonString(reason: AlertObservationWaitReason): Int = when (reason) {
    AlertObservationWaitReason.QUOTE_FAILED -> R.string.price_alert_data_failed
    AlertObservationWaitReason.QUOTE_STALE -> R.string.price_alert_data_stale
    AlertObservationWaitReason.QUOTE_UNSUPPORTED,
    AlertObservationWaitReason.INVALID_SAMPLE,
    AlertObservationWaitReason.UNIT_MISMATCH -> R.string.price_alert_data_unavailable
    AlertObservationWaitReason.QUOTE_FUTURE -> R.string.price_alert_data_future
    AlertObservationWaitReason.DIVISION_BY_ZERO -> R.string.price_alert_formula_invalid
    else -> R.string.price_alert_data_waiting
}

internal fun resolvePriceAlertNotificationAccess(
    context: Context,
    previous: PriceAlertNotificationAccess,
): PriceAlertNotificationAccess {
    if (
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) {
        return if (previous == PriceAlertNotificationAccess.PERMISSION_DENIED) {
            PriceAlertNotificationAccess.PERMISSION_DENIED
        } else {
            PriceAlertNotificationAccess.PERMISSION_REQUIRED
        }
    }
    if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return PriceAlertNotificationAccess.BLOCKED
    val channel = context.getSystemService(NotificationManager::class.java)
        ?.getNotificationChannel(com.example.folio.data.alert.PriceAlertNotifications.CHANNEL_ID)
    if (channel?.importance == NotificationManager.IMPORTANCE_NONE) return PriceAlertNotificationAccess.BLOCKED
    return PriceAlertNotificationAccess.ENABLED
}
