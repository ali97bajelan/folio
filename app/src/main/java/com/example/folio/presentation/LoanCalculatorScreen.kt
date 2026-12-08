package com.example.folio.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.foundation.text.KeyboardOptions
import com.example.folio.R
import com.example.folio.data.network.IranInflation
import com.example.folio.data.network.fetchIranInflation
import kotlinx.coroutines.CancellationException
import com.example.folio.util.withEnglishDigits
import com.example.folio.presentation.design.FolioCard
import com.example.folio.presentation.design.FolioElevation
import com.example.folio.presentation.design.FolioField
import com.example.folio.presentation.design.FolioFinancialValue
import com.example.folio.presentation.design.FolioMessageKind
import com.example.folio.presentation.design.FolioPage
import com.example.folio.presentation.design.FolioPrimaryButton
import com.example.folio.presentation.design.FolioShapeTokens
import com.example.folio.presentation.design.FolioSpacing
import com.example.folio.presentation.design.FolioStateMessage
import com.example.folio.presentation.design.FolioTheme
import com.example.folio.presentation.design.FolioWindowTokens
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.util.Locale
import com.example.folio.util.financialNumberFormat
import com.example.folio.util.financialPercentFormat

private val sampleLoanCalculatorInput = LoanCalculatorInput(
    loanAmount = 100_000_000.0,
    upfrontPayment = 15_000_000.0,
    installmentAmount = 9_400_000.0,
    termMonths = 12,
    purchaseFeePercent = 0.0,
)

@Composable
internal fun LoanCalculatorScreen() {
    val configuration = LocalConfiguration.current
    val locale = (configuration.locales[0] ?: Locale.getDefault()).withEnglishDigits()
    val moneyFormatter = remember(locale) {
        financialNumberFormat(
            locale = locale,
            maximumFractionDigits = 0,
            groupingUsed = true,
        )
    }
    val percentFormatter = remember(locale) {
        financialPercentFormat(
            locale = locale,
            maximumFractionDigits = 2,
            groupingUsed = false,
        )
    }
    val moneyInputTransformation = remember(locale) { groupedLoanInputTransformation(locale) }

    var inflation by remember { mutableStateOf<IranInflation?>(null) }
    var inflationLoading by remember { mutableStateOf(true) }
    var inflationRetry by remember { mutableIntStateOf(0) }
    LaunchedEffect(inflationRetry) {
        inflationLoading = true
        inflation = try {
            fetchIranInflation()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        inflationLoading = false
    }

    var loanAmount by rememberSaveable { mutableStateOf("100000000") }
    var upfrontPayment by rememberSaveable { mutableStateOf("15000000") }
    var installmentAmount by rememberSaveable { mutableStateOf("9400000") }
    var installmentCount by rememberSaveable { mutableStateOf("12") }
    var purchaseFee by rememberSaveable { mutableStateOf("0") }
    var error by rememberSaveable { mutableStateOf<LoanCalculatorError?>(null) }

    var calculatedLoanAmount by rememberSaveable {
        mutableDoubleStateOf(sampleLoanCalculatorInput.loanAmount)
    }
    var calculatedUpfrontPayment by rememberSaveable {
        mutableDoubleStateOf(sampleLoanCalculatorInput.upfrontPayment)
    }
    var calculatedInstallmentAmount by rememberSaveable {
        mutableDoubleStateOf(sampleLoanCalculatorInput.installmentAmount)
    }
    var calculatedTermMonths by rememberSaveable {
        mutableIntStateOf(sampleLoanCalculatorInput.termMonths)
    }
    var calculatedPurchaseFeePercent by rememberSaveable {
        mutableDoubleStateOf(sampleLoanCalculatorInput.purchaseFeePercent)
    }
    var showResults by rememberSaveable { mutableStateOf(value = true) }
    val metrics = remember(
        calculatedLoanAmount,
        calculatedUpfrontPayment,
        calculatedInstallmentAmount,
        calculatedTermMonths,
        calculatedPurchaseFeePercent,
    ) {
        (calculateLoanMetrics(
            LoanCalculatorInput(
                loanAmount = calculatedLoanAmount,
                upfrontPayment = calculatedUpfrontPayment,
                installmentAmount = calculatedInstallmentAmount,
                termMonths = calculatedTermMonths,
                purchaseFeePercent = calculatedPurchaseFeePercent,
            ),
        ) as? LoanCalculatorOutcome.Success)?.metrics
    }

    fun calculate() {
        val loan = parseLoanCalculatorNumber(loanAmount, locale)
        val upfront = parseLoanCalculatorNumber(upfrontPayment, locale)
        val installment = parseLoanCalculatorNumber(installmentAmount, locale)
        val monthsValue = parseLoanCalculatorNumber(installmentCount, locale)
        val feePercent = parseLoanCalculatorNumber(purchaseFee, locale)
        val months = monthsValue
            ?.takeIf { (it >= 1.0) && (it <= Int.MAX_VALUE.toDouble()) && ((it % 1.0) == 0.0) }
            ?.toInt()

        if ((loan == null) || (upfront == null) || (installment == null) || (months == null) || (feePercent == null)) {
            error = LoanCalculatorError.InvalidNumbers
            showResults = false
            return
        }

        val input = LoanCalculatorInput(
            loanAmount = loan,
            upfrontPayment = upfront,
            installmentAmount = installment,
            termMonths = months,
            purchaseFeePercent = feePercent,
        )
        when (val outcome = calculateLoanMetrics(input)) {
            is LoanCalculatorOutcome.Success -> {
                calculatedLoanAmount = input.loanAmount
                calculatedUpfrontPayment = input.upfrontPayment
                calculatedInstallmentAmount = input.installmentAmount
                calculatedTermMonths = input.termMonths
                calculatedPurchaseFeePercent = input.purchaseFeePercent
                showResults = true
                error = null
            }
            is LoanCalculatorOutcome.Invalid -> {
                error = outcome.reason
                showResults = false
            }
        }
    }

    val errorMessage = when (error) {
        LoanCalculatorError.InvalidNumbers -> R.string.loan_error_invalid_numbers
        LoanCalculatorError.UpfrontPayment -> R.string.loan_error_upfront_payment
        LoanCalculatorError.NetProceeds -> R.string.loan_error_net_proceeds
        LoanCalculatorError.RateUnavailable -> R.string.loan_error_rate_unavailable
        null -> null
    }

    FolioPage(
        title = stringResource(R.string.loan_calculator_title),
        modifier = Modifier.imePadding(),
        showHeading = false,
        contentTopSpacing = FolioSpacing.small,
        contentMaxWidth = FolioWindowTokens.Content.formMaxWidth,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(FolioSpacing.large)) {
            FolioCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.loan_inflation_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(FolioSpacing.extraSmall))
                val currentInflation = inflation
                when {
                    inflationLoading -> Text(stringResource(R.string.loan_inflation_loading), style = MaterialTheme.typography.bodyMedium)
                    currentInflation != null -> {
                        FolioFinancialValue(
                            value = percentFormatter.format(currentInflation.percent / 100.0),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = stringResource(R.string.loan_inflation_source, currentInflation.period),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    else -> {
                        Text(stringResource(R.string.loan_inflation_unavailable), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { inflationRetry++ }) {
                            Text(stringResource(R.string.loan_inflation_retry))
                        }
                    }
                }
            }
            FolioCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.loan_inputs_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(FolioSpacing.small))
                LoanCalculatorField(
                    value = loanAmount,
                    onValueChange = { loanAmount = it },
                    label = stringResource(R.string.loan_label_loan_amount),
                    unit = stringResource(R.string.loan_unit_toman),
                    keyboardType = KeyboardType.Number,
                    visualTransformation = moneyInputTransformation,
                )
                LoanCalculatorField(
                    value = upfrontPayment,
                    onValueChange = { upfrontPayment = it },
                    label = stringResource(R.string.loan_label_upfront_payment),
                    unit = stringResource(R.string.loan_unit_toman),
                    keyboardType = KeyboardType.Number,
                    visualTransformation = moneyInputTransformation,
                )
                LoanCalculatorField(
                    value = installmentAmount,
                    onValueChange = { installmentAmount = it },
                    label = stringResource(R.string.loan_label_installment_amount),
                    unit = stringResource(R.string.loan_unit_toman),
                    keyboardType = KeyboardType.Number,
                    visualTransformation = moneyInputTransformation,
                )
                LoanCalculatorField(
                    value = installmentCount,
                    onValueChange = { installmentCount = it },
                    label = stringResource(R.string.loan_label_installment_count),
                    unit = stringResource(R.string.loan_unit_installments),
                    keyboardType = KeyboardType.Number,
                )
                LoanCalculatorField(
                    value = purchaseFee,
                    onValueChange = { purchaseFee = it },
                    label = stringResource(R.string.loan_label_purchase_fee),
                    unit = stringResource(R.string.loan_unit_percent),
                    keyboardType = KeyboardType.Decimal,
                )
                Spacer(Modifier.height(FolioSpacing.small))
                FolioPrimaryButton(
                    text = stringResource(R.string.loan_calculate),
                    onClick = ::calculate,
                    modifier = Modifier.fillMaxWidth(),
                )
                errorMessage?.let { messageId ->
                    Spacer(Modifier.height(FolioSpacing.small))
                    FolioStateMessage(
                        message = stringResource(messageId),
                        modifier = Modifier.fillMaxWidth(),
                        kind = FolioMessageKind.Error,
                    )
                }
            }

            if ((showResults) && (metrics != null)) {
                FolioCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.loan_results_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(FolioSpacing.medium))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(FolioSpacing.small),
                    ) {
                        LoanCalculatorMetric(
                            label = stringResource(R.string.loan_result_annual_rate),
                            value = percentFormatter.format(metrics.annualRate),
                            modifier = Modifier.weight(1f),
                        )
                        LoanCalculatorMetric(
                            label = stringResource(R.string.loan_result_total_rate),
                            value = percentFormatter.format(metrics.totalPeriodRate),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(FolioSpacing.small))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(FolioSpacing.small),
                    ) {
                        LoanCalculatorMetric(
                            label = stringResource(R.string.loan_result_monthly_rate),
                            value = percentFormatter.format(metrics.monthlyRate),
                            modifier = Modifier.weight(1f),
                        )
                        LoanCalculatorMetric(
                            label = stringResource(R.string.loan_result_term),
                            value = stringResource(R.string.loan_result_term_months, metrics.termMonths),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(FolioSpacing.medium))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    LoanCalculatorDetail(
                        label = stringResource(R.string.loan_result_net_amount),
                        value = formatLoanAmount(metrics.netAmount, moneyFormatter, stringResource(R.string.loan_unit_toman)),
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    LoanCalculatorDetail(
                        label = stringResource(R.string.loan_result_fee_amount),
                        value = formatLoanAmount(metrics.feeAmount, moneyFormatter, stringResource(R.string.loan_unit_toman)),
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    LoanCalculatorDetail(
                        label = stringResource(R.string.loan_result_total_payments),
                        value = formatLoanAmount(metrics.totalPayments, moneyFormatter, stringResource(R.string.loan_unit_toman)),
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    LoanCalculatorDetail(
                        label = stringResource(R.string.loan_result_total_outflow),
                        value = formatLoanAmount(metrics.totalOutflow, moneyFormatter, stringResource(R.string.loan_unit_toman)),
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    LoanCalculatorDetail(
                        label = stringResource(R.string.loan_result_financing_cost),
                        value = formatLoanAmount(metrics.financingCost, moneyFormatter, stringResource(R.string.loan_unit_toman)),
                    )
                    Spacer(Modifier.height(FolioSpacing.small))
                    Text(
                        text = stringResource(R.string.loan_calculation_note),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun LoanCalculatorField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    unit: String,
    keyboardType: KeyboardType,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    FolioField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = visualTransformation,
        trailingIcon = {
            Text(
                text = unit,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
            )
        },
    )
}

/** Displays grouping separators while keeping the stored text and caret offsets unformatted. */
private fun groupedLoanInputTransformation(locale: Locale): VisualTransformation {
    val symbols = DecimalFormatSymbols.getInstance(locale)
    val groupingSeparator = symbols.groupingSeparator
    val decimalSeparators = setOf('.', '\u066B', symbols.decimalSeparator) - groupingSeparator
    val groupingSeparators = setOf(',', '\u066C', groupingSeparator) - decimalSeparators

    return VisualTransformation { text ->
        val original = text.text
        val decimalIndex = original.indexOfFirst { it in decimalSeparators }
        val integerEnd = if (decimalIndex < 0) original.length else decimalIndex
        val integerStart = when (original.firstOrNull()) {
            '+', '-', '\u2212' -> 1
            else -> 0
        }
        val integerDigitCount = (integerStart until integerEnd).count { original[it].isLoanDigit() }
        val transformed = StringBuilder(original.length + (integerDigitCount / 3))
        val originalToTransformed = IntArray(original.length + 1)
        val transformedToOriginal = mutableListOf(0)
        var digitsSeen = 0

        original.forEachIndexed { index, character ->
            originalToTransformed[index] = transformed.length
            val isIntegerCharacter = (index >= integerStart) && (index < integerEnd)
            if (isIntegerCharacter && (character in groupingSeparators)) {
                originalToTransformed[index + 1] = transformed.length
                transformedToOriginal[transformed.length] = index + 1
            } else {
                transformed.append(character)
                transformedToOriginal += index + 1
                if (isIntegerCharacter && character.isLoanDigit()) {
                    digitsSeen++
                    val digitsRemaining = integerDigitCount - digitsSeen
                    val needsGroupingSeparator = (digitsRemaining > 0) && ((digitsRemaining % 3) == 0)
                    if (needsGroupingSeparator) {
                        transformed.append(groupingSeparator)
                        transformedToOriginal += index + 1
                    }
                }
                originalToTransformed[index + 1] = transformed.length
            }
        }

        TransformedText(
            text = AnnotatedString(transformed.toString()),
            offsetMapping = object : OffsetMapping {
                override fun originalToTransformed(offset: Int): Int =
                    originalToTransformed[offset.coerceIn(0, original.length)]

                override fun transformedToOriginal(offset: Int): Int =
                    transformedToOriginal[offset.coerceIn(0, transformedToOriginal.lastIndex)]
            },
        )
    }
}

private fun Char.isLoanDigit(): Boolean = when (this) {
    in '0'..'9', in '\u0660'..'\u0669', in '\u06F0'..'\u06F9' -> true
    else -> false
}

@Composable
private fun LoanCalculatorMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surface,
        shape = FolioShapeTokens.medium,
        tonalElevation = FolioElevation.level0,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(FolioSpacing.medium),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.extraSmall),
        ) {
            Text(
                text = label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
            )
            FolioFinancialValue(
                value = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun LoanCalculatorDetail(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = FolioSpacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
        )
        Spacer(Modifier.width(FolioSpacing.small))
        FolioFinancialValue(
            value = value,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
        )
    }
}

private fun formatLoanAmount(
    amount: Double,
    formatter: NumberFormat,
    unit: String,
): String = "${formatter.format(amount)} $unit"

@Preview(name = "Loan calculator light", showBackground = true, widthDp = 360)
@Composable
private fun LoanCalculatorLightPreview() {
    FolioTheme(theme = AppTheme.LIGHT) {
        LoanCalculatorScreen()
    }
}

@Preview(name = "Loan calculator dark", showBackground = true, widthDp = 360)
@Composable
private fun LoanCalculatorDarkPreview() {
    FolioTheme(theme = AppTheme.DARK) {
        LoanCalculatorScreen()
    }
}

@Preview(name = "Loan calculator Persian light", showBackground = true, widthDp = 360, locale = "fa")
@Composable
private fun LoanCalculatorPersianLightPreview() {
    FolioTheme(theme = AppTheme.LIGHT) {
        LoanCalculatorScreen()
    }
}

@Preview(name = "Loan calculator Persian dark", showBackground = true, widthDp = 360, locale = "fa")
@Composable
private fun LoanCalculatorPersianDarkPreview() {
    FolioTheme(theme = AppTheme.DARK) {
        LoanCalculatorScreen()
    }
}
