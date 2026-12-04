# Loan calculator design

## Intent

Add a native loan calculator to Folio's More tab, using the supplied HTML calculator as the behavior reference. The calculator helps users estimate the effective cost of a loan after an upfront payment and purchase fee.

## Goals

- Add a More entry and an in-app calculator destination that uses Folio's existing Compose navigation and back behavior.
- Provide the reference's five inputs: loan amount, upfront payment, monthly installment, installment count, and purchase fee percentage. Start with the reference's sample values.
- Calculate the net amount received, monthly IRR, annual effective rate, full-term effective rate, term, payment sum, total outflow, fee amount, and financing cost.
- Validate inputs, explain invalid cases, and format amounts in toman.
- Localize the entry, screen, validation, and result labels in English and Persian. Use FolioTheme, existing Folio components/tokens, and adapt to the selected light or dark theme.

## Non-goals

- No persistent loan records, backend integration, live inflation data, or new dependencies.
- Do not display the HTML's fixed 88% inflation comparison for Tir 1405, since that date has passed and the reference provides no data source.

## Constraints and behavior

- The initial cash flow is loan amount minus upfront payment and fee (fee percentage applied to the loan amount); each installment is paid at the end of a month.
- Require a positive loan amount, installment, and term; nonnegative upfront payment and fee; upfront payment below the loan amount; and positive net proceeds after fees.
- Annual effective rate is (1 + monthly IRR)^12 - 1; full-term effective rate is (1 + monthly IRR)^term - 1.
- Keep the inputs and results in a vertically scrollable native screen that works on narrow devices and follows Folio spacing, shape, typography, and semantic color tokens.
- Restore editable inputs and the last submitted calculation across activity recreation; hide prior results when a submission is invalid.

## Approaches

1. **Full native Compose port without the fixed inflation badge (selected):** Retains the reference's inputs, calculations, validation, and result detail while fitting Folio's navigation, localization, and theme.
2. **Full native Compose port with the fixed badge:** Closer to the HTML text, but would keep a dated inflation figure without a live source.
3. **Compact native calculator:** Less vertical content, but removes result detail the reference explicitly shows.

## Implementation calls

Use the existing More settings row and internal destination pattern. Place calculator UI and calculation helpers in a focused presentation file, with localized strings in both existing resource sets. No new shared design role is needed.
