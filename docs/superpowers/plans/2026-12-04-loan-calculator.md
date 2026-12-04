# Loan Calculator Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add the reference loan calculator as a localized native Compose screen reachable from More.

**Architecture:** Keep the IRR calculation and input parsing in a focused Kotlin helper. Add a dedicated Compose screen that uses Folio components and owns editable form state; wire it into the existing More route and localized resources.

**Tech Stack:** Kotlin, Jetpack Compose, Material 3, Android string resources.

**Spec:** [2026-12-04-loan-calculator-design.md](../specs/2026-12-04-loan-calculator-design.md)

## Global Constraints

- Provide the reference's five inputs and sample defaults.
- The initial cash flow is loan amount minus upfront payment and fee; each installment is paid at the end of a month.
- Annual effective rate is (1 + monthly IRR)^12 - 1; full-term effective rate is (1 + monthly IRR)^term - 1.
- Require positive loan amount, installment, and term; nonnegative upfront payment and fee; upfront payment below the loan amount; and positive net proceeds after fees.
- Localize entry, screen, validation, and result labels in English and Persian.
- Use FolioTheme, existing Folio components/tokens, and selected light or dark theme.
- Do not display the fixed 88% comparison for Tir 1405. Add no loan-history persistence, backend integration, live inflation data, or dependencies; save calculator form and submitted values only for activity recreation.

## Review Focus

- Empty, malformed, or Persian-digit fields should produce a useful localized validation message instead of crashing.
- Zero or negative principal, installment, or term should be rejected.
- Upfront payment equal to or above principal should be rejected.
- A fee that leaves zero or negative proceeds should be rejected before IRR calculation.
- IRR bracketing should handle both positive and negative monthly rates and report an unavailable rate if no valid root is found.

---

### Task 1: Implement calculator input parsing and IRR metrics

**Files:**
- Create: `app/src/main/java/com/example/folio/presentation/LoanCalculator.kt`

**Interfaces:**
- Produces `LoanCalculatorInput(loanAmount: Double, upfrontPayment: Double, installmentAmount: Double, termMonths: Int, purchaseFeePercent: Double)`.
- Produces `LoanCalculatorMetrics(netAmount: Double, feeAmount: Double, monthlyRate: Double, annualRate: Double, totalPeriodRate: Double, termMonths: Int, totalPayments: Double, totalOutflow: Double, financingCost: Double)`.
- Produces `LoanCalculatorOutcome.Success(metrics)` or `LoanCalculatorOutcome.Invalid(reason)`, where reasons distinguish invalid numbers, upfront payment, net proceeds, and missing IRR.
- Produces `parseLoanCalculatorNumber(text: String): Double?` and `calculateLoanMetrics(input: LoanCalculatorInput): LoanCalculatorOutcome`.

- [x] Implement numeric normalization for ASCII, Persian, and Arabic-Indic digits, grouping separators, and decimal separators in `parseLoanCalculatorNumber`.
- [x] Implement input validation and bisection IRR over the initial net proceeds and one negative installment per month in `calculateLoanMetrics`.
- [x] Compute fee as principal × fee percentage / 100, payment sum as installment × term, total outflow as upfront payment + fee + payment sum, financing cost as payment sum + fee - principal, and annual and term rates using the spec's formulas.

### Task 2: Add localized calculator strings

**Files:**
- Modify: `app/src/main/res/values/strings.xml`
- Modify: `app/src/main/res/values-fa/strings.xml`

**Interfaces:**
- Produces localized resources for the More entry, calculator title, input labels, units, calculate action, result labels, explanatory note, and validation messages.

- [x] Add matching English and Persian resources for the calculator entry, title, input section heading, all five inputs, amount units, percentage and installment units, calculate action, result metrics, explanatory note, and validation messages.

### Task 3: Build the calculator screen and review themes

**Files:**
- Create: `app/src/main/java/com/example/folio/presentation/LoanCalculatorScreen.kt`

**Interfaces:**
- Consumes `LoanCalculatorInput`, `LoanCalculatorMetrics`, `LoanCalculatorOutcome`, `parseLoanCalculatorNumber`, and `calculateLoanMetrics` from Task 1.
- Consumes the localized string resources from Task 2.
- Produces the `LoanCalculatorScreen()` composable for Task 4.

- [x] Implement a vertically scrollable Folio screen with the five sample inputs, amount units, calculate action, localized validation, and reference result metrics.
- [x] Restore form and last submitted values after activity recreation; hide prior results after an invalid submission.
- [x] Format displayed amounts and rates for the active app locale; keep financial values directionally isolated in RTL text.
- [x] Use FolioPage, FolioCard, FolioField, FolioPrimaryButton, FolioFinancialValue, spacing tokens, and MaterialTheme styling.
- [x] Add light and dark Compose previews wrapped in FolioTheme for English and Persian.
- [x] Render light and dark previews in English and Persian in Android Studio and inspect the narrow layout for readable inputs and result metrics.
- [x] Run Android Studio file analysis on LoanCalculator.kt and LoanCalculatorScreen.kt; resolve reported errors.

### Task 4: Add the More entry and navigation route

**Files:**
- Modify: `app/src/main/java/com/example/folio/presentation/PortfolioApp.kt`

**Interfaces:**
- Consumes `LoanCalculatorScreen()` from Task 3 and the calculator title and entry strings from Task 2.
- Uses internal route `loan-calculator`.

- [x] Add a calculator row to Settings and pass its navigation callback from the settings destination.
- [x] Add the `loan-calculator` NavHost destination and contextual top-bar title, preserving existing back behavior and top-level navigation visibility.
- [x] Run Android Studio file analysis on PortfolioApp.kt; resolve reported errors.

---

## Self-review

- Spec coverage: localization is in Task 2; inputs, calculations, validation, theming, and responsive scrolling are in Task 3; navigation and the More entry are in Task 4; the fixed inflation badge is omitted.
- Step scan: each checkbox makes one implementation or visual-review change; no task depends on an interface before it is defined.
- Type consistency: the input, metrics, outcome, parser, and calculation signatures in Task 1 are the interfaces consumed in Task 3.
- Review focus: malformed/localized digits, invalid ranges, nonpositive proceeds, and absent IRR are addressed by Task 1 validation and Task 3 localized error display.
- Proportion: four focused tasks cover the calculation, localized resources, screen, and integration.
