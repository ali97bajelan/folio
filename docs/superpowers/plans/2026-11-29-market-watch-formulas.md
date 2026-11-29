# Market Watch Formula Items Implementation Plan

> **For agentic workers:** Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task by task. Steps use checkboxes for tracking.

**Goal** — Let users create, preview, and edit formula rows in any Market Watch widget.

**Architecture** — Keep the existing market selection and quote tables. Store formula rows and their operand references in two additive tables. Load one ordered list of market and formula items per widget, and share one pure Kotlin evaluator between the Compose editor and Glance widget.

**Tech stack** — Kotlin, BigDecimal, Room, Compose, Glance, and the existing WorkManager refresh path.

**Spec** — [Market Watch Formula Items](../specs/2026-11-29-market-watch-formulas-design.md)

Paths ending in `.kt` below are relative to `app/src/main/java/com/example/folio/` for production and `app/src/test/java/com/example/folio/` for JVM tests.

## Global constraints

- Require a nonblank name of up to 40 characters, with at most 64 expression tokens and 16 distinct markets per formula. Count inserted markets, operators, and parentheses as one token each.
- Use canonical provider and symbol as the market identity, and use native quotes for arithmetic. Keep the current six-hour threshold and refresh schedule.
- Preserve existing market rows, quote cache, widget restoration, and portfolio widget behavior during the database upgrade. Keep English and Persian support and the existing launcher row sizing.

## Review focus

1. A hyphenated pair is one operand. Two providers with the same symbol stay distinct.
2. An older preview response or pre-edit refresh cannot replace state for a newer expression.
3. An input used only in a formula remains fetchable and cached when its visible asset row is removed.
4. A valid zero or negative result renders as a number and a calculated zero divisor renders as an error.
5. A failed input that still has a usable cached quote contributes to the result and keeps its original quote age.

### Task 1 — Define the expression and evaluator

**Files** — Create `data/widget/MarketFormula.kt` and `data/widget/MarketFormulaTest.kt`. Extend `data/widget/WidgetModels.kt`.

- [ ] Add failing JVM cases for `A - B * C` and `(A - B) * C` yielding `4` and `64` with `A=20, B=4, C=4`, and `A / B / C` yielding `1.25`. Cover repeated references, an unknown operand, a trailing operator, implicit multiplication, mismatched parentheses, token and distinct-market limits, missing prices, `A / (B - B)`, `B - B`, and `B - A`.
- [ ] Add `WatchItem.Market(selection: MarketSelection)` and `WatchItem.Formula(formulaId: Long, name: String, expression: String, operands: List<MarketSelection>)`. Canonical storage uses space-separated tokens such as `@1 / (@2 - @3)`. One-based operand slots distinguish provider identities and can be reused. A new unsaved formula has `formulaId = 0L`.
- [ ] Implement `parseMarketFormula(expression: String, operands: List<MarketSelection>): FormulaParseResult` as a bounded parser with structured error codes and token positions. Reject empty expressions, invalid references, duplicate canonical operand entries, unused slots, adjacent operands, and unbalanced parentheses. Validate the name at the item level.
- [ ] Implement `evaluateMarketFormula(formula: ParsedMarketFormula, prices: Map<MarketKey, BigDecimal>): FormulaEvaluation` with `Value`, `MissingPrices`, and `DivisionByZero` outcomes. Resolve missing inputs before arithmetic. Use `MathContext.DECIMAL128` consistently and check divisors with `signum()`.
- [ ] Run `./gradlew :app:testDebugUnitTest --tests '*MarketFormulaTest'` and verify all assertions pass.

### Task 2 — Persist the mixed list and market references

**Files** — Modify `data/widget/WidgetModels.kt`, `data/widget/WidgetStorage.kt`, `data/widget/WidgetRepository.kt`, `data/local/PortfolioDatabase.kt`, and `FolioApplication.kt`. Add the exported `app/schemas/com.example.folio.data.local.PortfolioDatabase/8.json` and `app/src/androidTest/java/com/example/folio/data/widget/WidgetFormulaStorageTest.kt`. Add Room’s matching test dependency and expose schema assets to instrumented tests through `gradle/libs.versions.toml` and `app/build.gradle.kts`.

- [ ] Add a Room migration test using the exported v7 schema. Seed two ordered selections, a cached quote, and a portfolio configuration. Open v8 through the app’s migration and verify the same rows, order, IDs, revision, and price. Add round-trip tests for a formula-only widget, mixed reorder, formula edit, widget ID remap, and cache retention when a market survives only as an operand.
- [ ] Add `widget_formula_item` with an auto-generated ID, widget ID, mixed-list position, name, and expression. Add `widget_formula_operand` keyed by formula ID and one-based slot, with the market key and picker label metadata. Cascade widget ID updates and deletions to formula rows, and formula deletions to operand rows. Index widget/order and operand market key lookups. Register additive `MIGRATION_7_8`.
- [ ] Make `WidgetConfiguration.items: List<WatchItem>` its ordered source. Derive `markets` for asset-only readers and `quoteKeys: Set<MarketKey>` for refresh. Merge market and formula relations by position on read. Update model construction and fixtures to use items. Preserve existing market IDs by key and formula IDs across edits, and reject formula IDs that belong to a different widget.
- [ ] In the existing save transaction, validate all items, write both item types with global positions, replace changed formula operands, increment the revision, then prune quotes absent from both reference tables. In the guarded quote write, accept references from either table with the matching widget ID and revision. Keep ID remap and deletion transactional.
- [ ] Add `WidgetRepository.marketWatchSnapshot(appWidgetId: Int): MarketWatchSnapshot?` backed by one Room read transaction for the configuration and its required cached quotes. The snapshot uses the configuration’s exact revision and keys.
- [ ] Run `./gradlew :app:testDebugUnitTest --tests '*WidgetRepositoryTest'` and `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.folio.data.widget.WidgetFormulaStorageTest` with a connected test device. Verify the exported v8 schema and successful v7 migration.

### Task 3 — Refresh and present formula rows

**Files** — Modify `data/network/MarketRefreshOperation.kt`, `presentation/widget/AssetPriceWidget.kt`, and `presentation/widget/AssetPriceWidgetPresentation.kt`. Create `presentation/widget/MarketFormulaPresentation.kt` and `presentation/widget/MarketFormulaPresentationTest.kt`. Extend `data/network/MarketRefreshOperationTest.kt` and both `app/src/main/res/values*/strings.xml` locale files.

- [ ] Add failing refresh cases where one canonical dependency is shared by a formula-only widget, an asset row, and a portfolio holding. Verify one provider request and one write token per widget and key, including a widget that both displays and references the same market. Verify a token for an edited or deleted configuration is ignored. Add presentation cases for cached failure and stale input, zero and negative values, tiny and large scientific values, unattempted and attempted missing inputs, corrupt formulas, and healthy neighboring rows.
- [ ] Build refresh targets and check current membership using `quoteKeys`. Keep both the in-memory token check and the Room transaction’s revision guard. Reuse the refresh completion invalidation for launcher, periodic, configuration-save, and app refresh entry points.
- [ ] Implement `presentMarketFormula(item: WatchItem.Formula, quotes: Map<MarketKey, WidgetQuote>, now: Instant): MarketFormulaPresentation` using `presentAssetPriceQuote` for input usability. Use the oldest contributing quote timestamp and the spec’s state precedence. An attempted missing input takes priority over waiting on an unattempted one. Keep the result if all inputs remain usable after a failure, and localize signed, zero, and scientific results per the spec.
- [ ] Load the snapshot in Glance and keep the current revision recheck before publishing it. Retry a mismatched load and render mixed items in the existing viewport. Give both types stable, disjoint list IDs, and keep formula age and errors legible at compact sizes. Use the displayed rows’ timestamps for header and per-row age. Verify a formula-only widget bypasses the setup prompt.
- [ ] Run `./gradlew :app:testDebugUnitTest --tests '*MarketRefreshOperationTest' --tests '*MarketFormulaPresentationTest' --tests '*AssetPriceWidgetPresentationTest'`. Verify formula rows in compact and expanded sizes with the launcher.

### Task 4 — Add the configuration editor and preview

**Files** — Modify `presentation/widget/WidgetConfigurationActivity.kt`, `WidgetConfigurationViewModel.kt`, `WidgetConfigurationScreen.kt`, and `WidgetManagementScreen.kt` in the same package. Add `presentation/widget/MarketFormulaEditor.kt`, extend `presentation/widget/WidgetConfigurationViewModelTest.kt`, and add English and Persian resources under `app/src/main/res/`.

- [ ] Extend ViewModel tests for formula-only save, mixed reorder, edit retaining the item ID and position, editor cancellation, activity recreation, and a late preview from a superseded expression. Confirm the add action blocks syntax errors and permits valid formulas with a missing price or zero divisor. Exercise one hyphenated pair and two provider-qualified tokens with the same displayed symbol.
- [ ] Model the main list and editor as separate drafts in `SavedStateHandle`, including stable draft row IDs and the editor cursor. Expose `openFormulaEditor(itemIndex: Int?)`, `applyFormulaDraft()`, `cancelFormulaEdit()`, and `refreshFormulaPreview()`. Route draft validation through the same parser used at save and render time.
- [ ] In Compose, reuse `MarketInstrumentPicker` for inserting markets and show provider-qualified operand tokens. Use a single mixed list with accessible move and remove actions. Keep the preview visible with its per-input details and make the formula name visible in widget management. Update the setup copy to cover formulas.
- [ ] On editor changes, reevaluate cached quotes. On explicit preview refresh, fetch once via `MarketQuoteClient.fetchAll` for distinct canonical keys and merge attempts into preview-local state using the existing quote merge rules. Cancel superseded work and verify the active draft and request identity before publishing. Keep preview-only quotes out of durable storage. Outer Save uses the existing widget invalidation and queued refresh.
- [ ] Run `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`. On a launcher, add `BTC-IRT / BTC-USDT`, then exercise preview, edit, reorder, cancellation, missing and recovered prices, and manual refresh. Verify a second widget using the same market, plus compact layout, Persian RTL, and TalkBack.
