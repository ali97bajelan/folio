package com.example.folio.presentation.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selectableGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import com.example.folio.util.toEnglishDigits
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.res.stringResource
import com.example.folio.R
import com.example.folio.presentation.AppTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FolioPage(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    showHeading: Boolean = true,
    actionAlignment: Alignment.Horizontal = Alignment.End,
    actions: (@Composable () -> Unit)? = null,
    contentTopPadding: Dp = FolioSpacing.large,
    contentTopSpacing: Dp = FolioSpacing.extraLarge,
    footer: (@Composable () -> Unit)? = null,
    /** Maximum page width, including the page gutters and fixed footer. */
    contentMaxWidth: Dp = FolioWindowTokens.Content.standardMaxWidth,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier
                .weight(1f)
                .widthIn(max = contentMaxWidth)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = FolioSpacing.large, top = contentTopPadding, end = FolioSpacing.large, bottom = FolioSpacing.large),
        ) {
            if (showHeading) {
                Column {
                    subtitle?.let {
                        Text(
                            text = it,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (actions != null) {
                if (showHeading) Spacer(Modifier.height(FolioSpacing.small))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(FolioSpacing.medium, actionAlignment),
                    verticalArrangement = Arrangement.spacedBy(FolioSpacing.small),
                ) {
                    actions()
                }
            }
            Spacer(Modifier.height(contentTopSpacing))
            content()
        }
        footer?.let { footerContent ->
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(max = contentMaxWidth)
                        .fillMaxWidth(),
                ) {
                    footerContent()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolioTopBar(
    title: String,
    onBack: () -> Unit,
    backDescription: String,
    modifier: Modifier = Modifier,
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        modifier = modifier,
        windowInsets = windowInsets,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        navigationIcon = {
            FolioIconAction(
                onClick = onBack,
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = backDescription,
            )
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
        ),
    )
}

@Composable
fun FolioPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    shape: Shape = ButtonDefaults.shape,
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = FolioMinimumTouchTarget),
        enabled = enabled,
        shape = shape,
    ) {
        leadingIcon?.let {
            Icon(it, contentDescription = null, modifier = Modifier.size(FolioIconSize.medium))
            Spacer(Modifier.size(FolioSpacing.small))
        }
        Text(text)
    }
}

@Composable
fun FolioSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    shape: Shape = ButtonDefaults.shape,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = FolioMinimumTouchTarget),
        enabled = enabled,
        shape = shape,
    ) {
        leadingIcon?.let {
            Icon(it, contentDescription = null, modifier = Modifier.size(FolioIconSize.medium))
            Spacer(Modifier.size(FolioSpacing.small))
        }
        Text(text)
    }
}

@Composable
fun FolioDestructiveButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = FolioMinimumTouchTarget),
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
        ),
    ) {
        Text(text)
    }
}

@Composable
fun FolioButtonRow(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(FolioSpacing.small),
        content = content,
    )
}

@Composable
fun FolioIconAction(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurface,
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.sizeIn(
            minWidth = FolioMinimumTouchTarget,
            minHeight = FolioMinimumTouchTarget,
        ),
        enabled = enabled,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(FolioIconSize.large),
        )
    }
}

@Composable
fun FolioCard(
    modifier: Modifier = Modifier,
    contentPadding: Dp = FolioSpacing.large,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier,
        shape = FolioShapeTokens.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = FolioElevation.level0,
            pressedElevation = FolioElevation.level1,
            focusedElevation = FolioElevation.level1,
            hoveredElevation = FolioElevation.level2,
            draggedElevation = FolioElevation.level2,
        ),
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content,
        )
    }
}

@Composable
fun FolioListRow(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    verticalPadding: Dp = FolioSpacing.small,
    content: @Composable ColumnScope.() -> Unit,
) {
    val clickableModifier = if (onClick != null) {
        Modifier.clickable(onClick = onClick)
    } else {
        Modifier
    }
    Row(
        modifier
            .then(clickableModifier)
            .heightIn(min = FolioMinimumTouchTarget)
            .padding(horizontal = FolioSpacing.medium, vertical = verticalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FolioSpacing.medium),
    ) {
        leading?.invoke()
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.extraSmall),
            content = content,
        )
        trailing?.invoke()
    }
}

@Composable
fun FolioFinancialValue(
    value: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    fontWeight: FontWeight? = null,
    maxLines: Int = 1,
    isolateDirection: Boolean = true,
) {
    Text(
        text = if (isolateDirection) isolateFinancialText(value) else value,
        modifier = modifier,
        color = color,
        style = style,
        fontWeight = fontWeight,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun FolioField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String?,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    placeholder: String? = null,
    isError: Boolean = false,
    singleLine: Boolean = false,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    suffix: (@Composable () -> Unit)? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    OutlinedTextField(
        value = value.toEnglishDigits(),
        onValueChange = { onValueChange(it.toEnglishDigits()) },
        modifier = modifier,
        label = label?.let { labelText -> { Text(labelText) } },
        placeholder = placeholder?.let { hint -> { Text(hint) } },
        supportingText = supportingText?.let { message -> { Text(message) } },
        isError = isError,
        singleLine = singleLine,
        enabled = enabled,
        readOnly = readOnly,
        keyboardOptions = keyboardOptions,
        visualTransformation = visualTransformation,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        suffix = suffix,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> FolioChoiceChips(
    options: List<T>,
    selected: T?,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    centerHorizontally: Boolean = false,
    equalWidth: Boolean = false,
    optionLabel: @Composable (T) -> String = { it.toString() },
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(FolioSpacing.small)) {
        label?.let { Text(it, style = MaterialTheme.typography.labelLarge) }
        if (equalWidth) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(FolioSpacing.small),
            ) {
                options.forEach { option ->
                    FilterChip(
                        selected = option == selected,
                        onClick = { onSelected(option) },
                        label = { Text(optionLabel(option)) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = FolioMinimumTouchTarget),
                    )
                }
            }
        } else {
            FlowRow(
                modifier = if (centerHorizontally) Modifier.fillMaxWidth() else Modifier,
                horizontalArrangement = if (centerHorizontally) {
                    Arrangement.spacedBy(FolioSpacing.small, Alignment.CenterHorizontally)
                } else {
                    Arrangement.spacedBy(FolioSpacing.small)
                },
                verticalArrangement = Arrangement.spacedBy(FolioSpacing.small),
            ) {
                options.forEach { option ->
                    FilterChip(
                        selected = option == selected,
                        onClick = { onSelected(option) },
                        label = { Text(optionLabel(option)) },
                        modifier = Modifier.heightIn(min = FolioMinimumTouchTarget),
                    )
                }
            }
        }
    }
}

/**
 * Single-choice control for persistent, mutually exclusive options.
 *
 * Full-width groups use primary fill on a surface-variant track. Compact inline groups
 * use a 32dp-minimum selected tile and keep the same 48dp touch target.
 */
@Composable
fun <T> FolioSegmentedSelector(
    options: List<T>,
    selected: T?,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    expandToWidth: Boolean = true,
    optionWeight: (T) -> Float = { 1f },
    optionLabel: @Composable (T) -> String = { it.toString() },
    optionContent: (@Composable BoxScope.(option: T, selected: Boolean, contentColor: Color) -> Unit)? = null,
) {
    Column(
        modifier = if (expandToWidth) modifier.fillMaxWidth() else modifier,
        verticalArrangement = Arrangement.spacedBy(FolioSpacing.small),
    ) {
        label?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val trackModifier = if (expandToWidth) {
            Modifier
                .fillMaxWidth()
                .clip(FolioShapeTokens.pill)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .semantics { selectableGroup() }
                .padding(FolioSpacing.segmentedGroupInset)
        } else {
            Modifier.semantics { selectableGroup() }
        }
        Row(
            modifier = trackModifier,
            horizontalArrangement = Arrangement.spacedBy(
                if (expandToWidth) FolioSpacing.segmentedItemGap else FolioSpacing.extraSmall,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEach { option ->
                val isSelected = option == selected
                val contentColor by animateColorAsState(
                    targetValue = when {
                        !isSelected -> MaterialTheme.colorScheme.onSurfaceVariant
                        expandToWidth -> MaterialTheme.colorScheme.onPrimary
                        else -> MaterialTheme.colorScheme.onPrimaryContainer
                    },
                    animationSpec = tween(durationMillis = FolioMotion.SHORT_MILLIS),
                )
                val containerColor by animateColorAsState(
                    targetValue = when {
                        !isSelected -> Color.Transparent
                        expandToWidth -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.primaryContainer
                    },
                    animationSpec = tween(durationMillis = FolioMotion.SHORT_MILLIS),
                )
                val segmentModifier = Modifier
                    .then(if (expandToWidth) Modifier.weight(optionWeight(option)) else Modifier)
                    .heightIn(min = FolioMinimumTouchTarget)
                    .selectable(
                        selected = isSelected,
                        onClick = { onSelected(option) },
                        role = Role.RadioButton,
                    )
                Box(
                    modifier = segmentModifier,
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        modifier = if (expandToWidth) {
                            Modifier.fillMaxWidth().heightIn(min = FolioMinimumTouchTarget)
                        } else {
                            Modifier.heightIn(min = FolioControlSize.segmentedVisualHeight)
                        },
                        shape = if (expandToWidth) FolioShapeTokens.pill else FolioShapeTokens.small,
                        color = containerColor,
                        contentColor = contentColor,
                    ) {
                        Box(
                            modifier = if (expandToWidth) Modifier.fillMaxWidth().heightIn(min = FolioMinimumTouchTarget) else Modifier,
                            contentAlignment = Alignment.Center,
                        ) {
                            if (optionContent != null) {
                                optionContent(option, isSelected, contentColor)
                            } else {
                                Text(
                                    text = optionLabel(option),
                                    modifier = Modifier.padding(
                                        horizontal = if (expandToWidth) {
                                            FolioSpacing.segmentedLabelInset
                                        } else {
                                            FolioSpacing.small
                                        },
                                    ),
                                    color = contentColor,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> FolioSelector(
    options: List<T>,
    selected: T,
    onSelected: (T) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    optionLabel: @Composable (T) -> String = { it.toString() },
    labelAbove: Boolean = false,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = optionLabel(selected)

    Column(modifier.fillMaxWidth()) {
        if (labelAbove) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(FolioSpacing.extraSmall))
        }
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it },
            modifier = Modifier.fillMaxWidth(),
        ) {
            FolioField(
                value = selectedLabel,
                onValueChange = {},
                label = if (labelAbove) null else label,
                modifier = Modifier
                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth(),
                singleLine = true,
                readOnly = true,
                trailingIcon = {
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                },
            )
            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(optionLabel(option)) },
                        onClick = {
                            onSelected(option)
                            expanded = false
                        },
                        modifier = Modifier.heightIn(min = FolioMinimumTouchTarget),
                    )
                }
            }
        }
    }
}

@Composable
fun FolioDialog(
    title: String,
    text: String,
    confirmText: String,
    dismissText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
    supportingError: String? = null,
    working: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.small)) {
                Text(text)
                supportingError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
                if (working) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(FolioIconSize.large),
                    )
                }
            }
        },
        confirmButton = {
            if (destructive) {
                FolioDestructiveButton(confirmText, onConfirm, enabled = !working)
            } else {
                FolioPrimaryButton(confirmText, onConfirm, enabled = !working)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = FolioMinimumTouchTarget),
                enabled = !working,
            ) {
                Text(dismissText)
            }
        },
    )
}

enum class FolioMessageKind {
    Loading,
    Error,
    Empty,
    Info,
    Success,
}

@Composable
fun FolioStateMessage(
    message: String,
    modifier: Modifier = Modifier,
    title: String? = null,
    kind: FolioMessageKind = FolioMessageKind.Empty,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val semanticColors = LocalFolioSemanticColors.current
    val messageColor = when (kind) {
        FolioMessageKind.Error -> MaterialTheme.colorScheme.error
        FolioMessageKind.Loading -> MaterialTheme.colorScheme.primary
        FolioMessageKind.Info -> semanticColors.warning
        FolioMessageKind.Empty -> MaterialTheme.colorScheme.onSurfaceVariant
        FolioMessageKind.Success -> MaterialTheme.colorScheme.secondary
    }
    Column(
        modifier.semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(FolioSpacing.small),
    ) {
        if (kind == FolioMessageKind.Loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(FolioIconSize.large),
                color = MaterialTheme.colorScheme.primary,
            )
        }
        title?.let {
            Text(it, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        Text(message, color = messageColor, style = MaterialTheme.typography.bodyMedium)
        if (actionLabel != null && onAction != null) {
            FolioSecondaryButton(actionLabel, onAction)
        }
    }
}

@Preview(name = "Form width light", showBackground = true, widthDp = 1024, heightDp = 768)
@Composable
private fun FolioPageFormWidthLightPreview() {
    FolioPageFormWidthPreview(theme = AppTheme.LIGHT)
}

@Preview(name = "Form width dark", showBackground = true, widthDp = 1024, heightDp = 768)
@Composable
private fun FolioPageFormWidthDarkPreview() {
    FolioPageFormWidthPreview(theme = AppTheme.DARK)
}

@Preview(name = "Form width Persian", showBackground = true, widthDp = 1024, heightDp = 768, locale = "fa")
@Composable
private fun FolioPageFormWidthPersianPreview() {
    FolioPageFormWidthPreview(theme = AppTheme.LIGHT)
}

@Preview(name = "Form width compact Persian", showBackground = true, widthDp = 360, heightDp = 800, locale = "fa")
@Composable
private fun FolioPageFormWidthCompactPersianPreview() {
    FolioPageFormWidthPreview(theme = AppTheme.LIGHT)
}

@Preview(name = "Form IME hidden light", showBackground = true, widthDp = 700, heightDp = 900)
@Composable
private fun FolioPageFormImeHiddenLightPreview() {
    FolioPageFormWidthPreview(theme = AppTheme.LIGHT)
}

@Preview(name = "Form IME visible light", showBackground = true, widthDp = 700, heightDp = 900)
@Composable
private fun FolioPageFormImeVisibleLightPreview() {
    FolioPageFormWidthPreview(theme = AppTheme.LIGHT, imeBottom = 280.dp)
}

@Preview(name = "Form IME hidden dark", showBackground = true, widthDp = 700, heightDp = 900)
@Composable
private fun FolioPageFormImeHiddenDarkPreview() {
    FolioPageFormWidthPreview(theme = AppTheme.DARK)
}

@Preview(name = "Form IME visible dark", showBackground = true, widthDp = 700, heightDp = 900)
@Composable
private fun FolioPageFormImeVisibleDarkPreview() {
    FolioPageFormWidthPreview(theme = AppTheme.DARK, imeBottom = 280.dp)
}

@Preview(name = "Form IME hidden compact light", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun FolioPageFormImeHiddenCompactLightPreview() {
    FolioPageFormWidthPreview(theme = AppTheme.LIGHT)
}

@Preview(name = "Form IME visible compact light", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun FolioPageFormImeVisibleCompactLightPreview() {
    FolioPageFormWidthPreview(theme = AppTheme.LIGHT, imeBottom = 280.dp)
}

@Preview(name = "Form IME hidden compact dark", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun FolioPageFormImeHiddenCompactDarkPreview() {
    FolioPageFormWidthPreview(theme = AppTheme.DARK)
}

@Preview(name = "Form IME visible compact dark", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun FolioPageFormImeVisibleCompactDarkPreview() {
    FolioPageFormWidthPreview(theme = AppTheme.DARK, imeBottom = 280.dp)
}

@Composable
private fun FolioPageFormWidthPreview(theme: AppTheme, imeBottom: Dp = 0.dp) {
    FolioTheme(theme = theme) {
        val density = LocalDensity.current
        val syntheticImeInsets = remember(density, imeBottom) {
            WindowInsets(bottom = with(density) { imeBottom.roundToPx() })
        }
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                FolioPage(
                    title = stringResource(R.string.add_transaction_title),
                    modifier = Modifier.windowInsetsPadding(syntheticImeInsets),
                    contentTopSpacing = FolioSpacing.small,
                    contentMaxWidth = FolioWindowTokens.Content.formMaxWidth,
                    actions = {
                        FolioSecondaryButton(
                            text = stringResource(R.string.price_alert_asset_action),
                            onClick = {},
                        )
                        FolioPrimaryButton(
                            text = stringResource(R.string.add_transaction_title),
                            onClick = {},
                        )
                    },
                    footer = {
                        Surface(color = MaterialTheme.colorScheme.surface) {
                            FolioButtonRow(
                                modifier = Modifier.padding(
                                    horizontal = FolioSpacing.large,
                                    vertical = FolioSpacing.medium,
                                ),
                            ) {
                                FolioSecondaryButton(
                                    text = stringResource(R.string.cancel),
                                    onClick = {},
                                    modifier = Modifier.weight(1f),
                                )
                                FolioPrimaryButton(
                                    text = stringResource(R.string.price_alert_save),
                                    onClick = {},
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    },
                ) {
                    FolioCard(modifier = Modifier.fillMaxWidth()) {
                        FolioField(
                            value = "",
                            onValueChange = {},
                            label = stringResource(R.string.name),
                        )
                        FolioField(
                            value = "",
                            onValueChange = {},
                            label = stringResource(R.string.notes),
                        )
                        FolioField(
                            value = "",
                            onValueChange = {},
                            label = stringResource(R.string.quantity),
                        )
                        FolioField(
                            value = "",
                            onValueChange = {},
                            label = stringResource(R.string.price),
                        )
                        FolioField(
                            value = "",
                            onValueChange = {},
                            label = stringResource(R.string.currency),
                        )
                        FolioField(
                            value = "",
                            onValueChange = {},
                            label = stringResource(R.string.location),
                        )
                    }
                }
                if (imeBottom > 0.dp) {
                    Surface(
                        modifier = Modifier.align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(imeBottom),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                "Keyboard area (synthetic)",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }
    }
}
