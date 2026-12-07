package com.example.folio.presentation.widget

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import com.example.folio.util.toEnglishDigits
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import com.example.folio.PortfolioCodes
import com.example.folio.R
import com.example.folio.data.widget.FormulaParseErrorCode
import com.example.folio.data.widget.MarketSelection
import com.example.folio.presentation.components.MarketInstrumentPicker
import com.example.folio.presentation.design.FolioSpacing
import com.example.folio.presentation.design.isolateFinancialText

@Composable
internal fun MarketFormulaEditor(
    draft: WidgetFormulaEditorDraft,
    onNameChanged: (String) -> Unit,
    onExpressionChanged: (String, Int) -> Unit,
    onInsertText: (String) -> Unit,
    onInsertMarket: (MarketSelection) -> Unit,
    onAssetTypeChanged: (String) -> Unit,
    onRemoveOperand: (Int) -> Unit,
    onRefreshPreview: () -> Unit,
) {
    val formulaLabel = stringResource(R.string.widget_formula_expression)
    Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.small)) {
        OutlinedTextField(
            value = draft.name.toEnglishDigits(),
            onValueChange = { onNameChanged(it.toEnglishDigits()) },
            label = { Text(stringResource(R.string.widget_formula_name)) },
            singleLine = true,
            isError = draft.name.isBlank() || draft.name.length > 40,
            supportingText = {
                if (draft.name.isBlank() || draft.name.length > 40) {
                    Text(stringResource(R.string.widget_formula_name_invalid))
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )

        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(
                value = TextFieldValue(
                    text = draft.expression.toEnglishDigits(),
                    selection = TextRange(draft.cursor.coerceIn(0, draft.expression.length)),
                ),
                onValueChange = { value ->
                    onExpressionChanged(
                        normalizeFormulaInput(value.text.toEnglishDigits()),
                        value.selection.start,
                    )
                },
                label = { Text(formulaLabel) },
                minLines = 2,
                maxLines = 4,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                modifier = Modifier.fillMaxWidth(),
                isError = draft.parseError != null,
            )
        }
        val parseError = draft.parseError
        if (parseError != null) {
            Text(
                text = stringResource(
                    R.string.widget_formula_error_position,
                    parseError.position + 1,
                ) + " " + stringResource(parseErrorString(parseError.code)),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (draft.limitReached) {
            Text(
                text = stringResource(R.string.widget_formula_limit_markets),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        Row(modifier = Modifier.fillMaxWidth()) {
            FormulaTokenButton("+", "+", onInsertText, Modifier.weight(1f))
            FormulaTokenButton("−", "-", onInsertText, Modifier.weight(1f))
            FormulaTokenButton("×", "*", onInsertText, Modifier.weight(1f))
            FormulaTokenButton("÷", "/", onInsertText, Modifier.weight(1f))
            FormulaTokenButton("(", "(", onInsertText, Modifier.weight(1f))
            FormulaTokenButton(")", ")", onInsertText, Modifier.weight(1f))
        }

        Text(
            text = stringResource(R.string.widget_formula_insert_market),
            style = MaterialTheme.typography.titleSmall,
        )
        AssetTypeSelector(
            selected = draft.assetType,
            onSelected = onAssetTypeChanged,
        )
        MarketInstrumentPicker(
            assetType = draft.assetType,
            initialSelection = null,
            initialSelectionValidated = false,
            onSelectionChanged = { selection -> if (selection != null) onInsertMarket(selection) },
            onManualSelectionValidated = onInsertMarket,
        )

        if (draft.operands.isNotEmpty()) {
            Text(
                text = stringResource(R.string.widget_formula_expression),
                style = MaterialTheme.typography.titleSmall,
            )
            draft.operands.forEachIndexed { index, selection ->
                val provider = stringResource(providerLabel(selection.key.provider))
                val tokenDescription = stringResource(
                    R.string.widget_formula_market_token,
                    index + 1,
                    isolateFinancialText(selection.key.providerSymbol),
                    provider,
                )
                val removeDescription = stringResource(R.string.widget_item_remove, tokenDescription)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = tokenDescription,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    IconButton(
                        onClick = { onRemoveOperand(index) },
                        modifier = Modifier.semantics {
                            contentDescription = removeDescription
                        },
                    ) {
                        androidx.compose.material3.Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = null,
                        )
                    }
                }
            }
        }

        PreviewCard(
            draft = draft,
            onRefreshPreview = onRefreshPreview,
        )
    }
}

@Composable
private fun FormulaTokenButton(
    label: String,
    token: String,
    onInsertText: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    TextButton(
        onClick = { onInsertText(token) },
        modifier = modifier,
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun PreviewCard(
    draft: WidgetFormulaEditorDraft,
    onRefreshPreview: () -> Unit,
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = FolioSpacing.small),
        verticalArrangement = Arrangement.spacedBy(FolioSpacing.extraSmall),
    ) {
        Text(stringResource(R.string.widget_formula_preview), style = MaterialTheme.typography.titleSmall)
        Text(
            text = stringResource(R.string.widget_formula_preview_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val preview = draft.preview
        val valueText = preview?.value?.let {
            formatMarketFormulaValue(it, context.resources.configuration.locales[0])
        }
        if (valueText != null) {
            Text(
                text = valueText,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
        }
        preview?.status?.let { status ->
            Text(
                text = stringResource(formulaStatusString(status)),
                color = if (status == MarketFormulaStatus.STALE || status == MarketFormulaStatus.REFRESH_FAILED) {
                    MaterialTheme.colorScheme.tertiary
                } else {
                    MaterialTheme.colorScheme.error
                },
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        preview?.inputs.orEmpty().forEach { input ->
            val provider = stringResource(providerLabel(input.selection.key.provider))
            val title = "${input.selection.symbol} · ${input.selection.displayName} · $provider"
            val amount = input.presentation.price?.let { price ->
                formatAssetPriceAmount(
                    price = price,
                    currency = requireNotNull(input.presentation.currency),
                    tomanCurrencyLabel = context.getString(R.string.widget_asset_price_currency_irt),
                    locale = context.resources.configuration.locales[0] ?: java.util.Locale.getDefault(),
                )
            } ?: stringResource(R.string.widget_formula_input_waiting)
            Text(
                text = stringResource(
                    R.string.widget_formula_input_quote,
                    isolateFinancialText(title),
                    amount,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (draft.isRefreshing) {
            Text(
                text = stringResource(R.string.widget_formula_preview_loading),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        } else if (draft.previewRefreshFailed) {
            Text(
                text = stringResource(R.string.widget_formula_preview_failed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        OutlinedButton(
            onClick = onRefreshPreview,
            enabled = !draft.isRefreshing && draft.operands.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.widget_formula_refresh_preview))
        }
    }
}

private fun normalizeFormulaInput(value: String): String = buildString(value.length) {
    value.forEach { character ->
        val digit = character.digitToIntOrNull()
        when {
            digit != null -> append(('0'.code + digit).toChar())
            character == ',' || character == '٫' -> append('.')
            else -> append(character)
        }
    }
}

private fun parseErrorString(code: FormulaParseErrorCode): Int = when (code) {
    FormulaParseErrorCode.EMPTY_EXPRESSION -> R.string.widget_formula_error_empty
    FormulaParseErrorCode.INVALID_CHARACTER -> R.string.widget_formula_error_character
    FormulaParseErrorCode.UNKNOWN_REFERENCE -> R.string.widget_formula_error_reference
    FormulaParseErrorCode.MISSING_OPERAND -> R.string.widget_formula_error_operand
    FormulaParseErrorCode.UNEXPECTED_TOKEN -> R.string.widget_formula_error_token
    FormulaParseErrorCode.UNBALANCED_PARENTHESES -> R.string.widget_formula_error_parentheses
    FormulaParseErrorCode.TOO_MANY_TOKENS -> R.string.widget_formula_error_token_limit
    FormulaParseErrorCode.TOO_MANY_MARKETS -> R.string.widget_formula_error_market_limit
    FormulaParseErrorCode.DUPLICATE_MARKET -> R.string.widget_formula_error_duplicate
    FormulaParseErrorCode.UNUSED_MARKET -> R.string.widget_formula_error_unused
}

private fun formulaStatusString(status: MarketFormulaStatus): Int = when (status) {
    MarketFormulaStatus.INVALID_FORMULA -> R.string.widget_formula_invalid
    MarketFormulaStatus.WAITING_FOR_PRICES -> R.string.widget_formula_waiting
    MarketFormulaStatus.PRICE_UNAVAILABLE -> R.string.widget_formula_price_unavailable
    MarketFormulaStatus.DIVISION_BY_ZERO -> R.string.widget_formula_division_by_zero
    MarketFormulaStatus.STALE -> R.string.widget_formula_stale
    MarketFormulaStatus.REFRESH_FAILED -> R.string.widget_formula_refresh_failed
}
