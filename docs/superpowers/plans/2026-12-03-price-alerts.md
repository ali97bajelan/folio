# Folio Price Alerts Implementation Plan

> For agentic workers, use superpowers:executing-plans or superpowers:subagent-driven-development when authorized. Track progress in the linked checklist.

**Goal** — Deliver one-shot Android notifications for qualifying market prices and saved Market Watch formulas.

**Architecture** — Store independent alert rules and trigger events in Room. Use the existing shared quote refresh pipeline for evaluation, with unique WorkManager scheduling and a notification dispatcher that reads durable events. The app and Glance widget share one alert destination.

**Stack** — Kotlin, Room, WorkManager, Compose Material 3, Glance, Android notifications.

**Spec** — [Folio Price Alerts](../specs/2026-12-03-price-alerts-design.md) · [Task checklist](../tasks/2026-12-03-price-alerts.md)

## Global constraints

- Local one-shot alerts. Inclusive, decimal comparisons in the target's native units.
- Use only current-refresh successful samples at most six hours old. All formula operands must qualify in the same refresh.
- Alert scheduling is independent of installed widgets, with a network-constrained 15-minute WorkManager repeat interval.
- Use the Folio design system, localized English and Persian resources, and accessible text status. Emulator QA is PA07, the final task after implementation and host verification.
- Existing migration paths and existing portfolio and widget behavior must remain supported. Stage and commit only by user request.

## Review focus

| Failure mode | Owning check |
| --- | --- |
| Old refresh completes after an edit or pause/resume | PA03 revision mismatch test |
| Provider changes units or gives an older sample | PA02 quote validation and PA03 ordering tests |
| Formula edit, widget removal or widget ID reuse | PA01 snapshot persistence and PA05 route resolution tests |
| Process death around notification posting | PA03 stable notification tag and recovery tests |
| Persian decimal input and widget layout on a narrow launcher | PA04 parser tests and PA07 emulator scenarios |

Paths below are relative to the project root. Kotlin application paths are relative to `app/src/main/java/com/example/folio/`. Mirror package paths under `app/src/test/java/com/example/folio/` for JVM tests.

## PA01 — Persist rules, targets and trigger records

**Files** — Create `data/alert/PriceAlertModels.kt`, `PriceAlertStorage.kt` and `PriceAlertRepository.kt` in the same package. Modify `data/local/PortfolioDatabase.kt`, `FolioApplication.kt` and the exported `app/schemas` for the additive 11→12 migration.

**Contracts** — `PriceAlertTarget` has Market and Formula variants. Persist provider keys and expected currency for Market. Persist parsed expression identity, original expression, ordered operands and display metadata for Formula. Use an alert ID and monotonically changing revision; store status, condition, threshold and creation/updated times. A trigger event has a unique alert ID, original revision, observed and target values, unit, quote and trigger times and delivery status. Repository operations include `observeAlerts(): Flow<List<PriceAlert>>`, `enabledAlerts(): List<PriceAlert>`, `save(draft: PriceAlertDraft): SaveAlertResult` and version-checked pause/resume/delete. Model `claimTrigger(id: Long, revision: Long, observation: AlertObservation): Boolean` as a single transaction that both transitions the rule and inserts its event. Make duplicate open-rule detection transactional using canonical decimal and target identity. A triggered alert is immutable except for deletion and delivery metadata.

- [ ] Add failing persistence cases for decimal-equivalent duplicate rules, distinct directions, an immutable formula snapshot after editing or deleting its widget, and duplicate claims.
- [ ] Implement persistence, migration registration and schema export. Keep widget and holding IDs out of alert ownership foreign keys.
- [ ] Verify schema generation with `./gradlew :app:assembleDebug` and exercise 11→12 migration SQL using host SQLite and a v11 fixture. Preserve existing rows and previous upgrade paths. Add any Room instrumentation checks now and execute them only in PA07.

## PA02 — Evaluate qualifying refresh samples

**Files** — Create `data/alert/PriceAlertEvaluator.kt` and `PriceAlertEvaluatorTest.kt`. Reuse `data/widget/MarketFormula.kt`, `MarketKey`, and quote normalization from `data/network/MarketQuoteClient.kt`.

**Contract** — `observe(target: PriceAlertTarget, samples: Map<MarketKey, WidgetQuote>, now: Instant): AlertObservationResult` yields a value, unit and effective timestamp or a typed reason for waiting. `matches(direction: AlertDirection, observed: BigDecimal, target: BigDecimal): Boolean` uses BigDecimal.compareTo. The map contains only current-run outcomes, while UI previews may read cached data. For formulas, reuse parser and evaluation semantics and verify currency consistency with the same native market definitions used in the widget.

- [ ] Add failing cases for 99→100 and 99→101 at an upper target of 100, 101→100 at a lower target of 100, formula values of zero and −1, stale and future quote times, wrong units, one failed operand and a zero divisor. Test exactly six hours and six hours plus one millisecond.
- [ ] Implement validation and evaluation. Compare the canonical provider-symbol key and preserve the oldest operand time.
- [ ] Run `./gradlew :app:testDebugUnitTest --tests '*PriceAlertEvaluatorTest'` and require all cases to pass.

## PA03 — Connect refresh, scheduling and notification delivery

**Files** — Create `data/alert/PriceAlertRefreshWorker.kt`, `PriceAlertScheduler.kt`, and `PriceAlertNotifications.kt`. Modify `data/network/MarketRefreshOperation.kt`, `data/network/PriceRefreshWorker.kt`, `FolioApplication.kt`, and `app/src/main/AndroidManifest.xml`. Extend `MarketRefreshOperationTest.kt` and add `PriceAlertDeliveryTest.kt`.

**Contracts** — The shared operation receives enabled alert IDs and revisions at refresh start, unions their canonical input keys with existing targets and evaluates only successful samples for that run. Use the existing operation mutex and transactional claims. Store the last checked revision and observation metadata so stale or out-of-order results cannot regress the displayed value. Expose `reconcile()` for startup and rule mutations and `dispatchPending()` for trigger recovery. Use a single unique alert periodic work name. Dispatch after the claim and on startup, and enqueue unique one-time delivery work for pending events so delivery recovery can continue after the last rule triggers. Keep a recoverable pending record and post by a stable event tag/ID with only-alert-once behavior. Mark blocked delivery as terminal for that event. Before posting or retrying, validate that the event still exists and handle the permission or channel changing during the attempt. Notification taps pass only the saved alert ID to the activity.

- [ ] Add failing cases for shared-key request deduplication, alert-only inputs without widgets or holdings, empty/failed refresh, superseded revision, replay after process death, channel and app permission block, and cancelling schedule when the last eligible rule leaves Enabled.
- [ ] Wire shared refresh evaluation, schedule reconciliation, event recovery, notification channel and permission declaration. Count a refresh as redundant only when the enabled revisions were checked successfully within the interval. Use a follow-up refresh for new revisions if work is already in flight.
- [ ] Run `./gradlew :app:testDebugUnitTest --tests '*MarketRefreshOperationTest' --tests '*PriceAlertDeliveryTest'` and require all cases to pass.

## PA04 — Build the alert editor and management UI

**Files** — Create `presentation/alert/PriceAlertsScreen.kt`, `PriceAlertEditor.kt`, `PriceAlertsViewModel.kt`, and `AlertTargetParser.kt`. Modify `presentation/PortfolioApp.kt`, `MainActivity.kt`, and both `app/src/main/res/{values,values-fa}/strings.xml`. Add `AlertTargetParserTest.kt` and `PriceAlertsViewModelTest.kt`.

**Contracts** — App entry points open the same screen using typed destinations for the list, a resolved market or formula target, and a persisted alert ID. The view model owns the editor draft, loads current context and persists via PA01. `parseAlertThreshold(input: String, locale: Locale, target: PriceAlertTarget): AlertThresholdResult` returns the canonical value or field error. Reuse shared design components and saved market/formula models. Read delivery eligibility on resume and launch the permission prompt from Compose after persistence. Use the system notification settings recovery action when permission or channel delivery is blocked. Handle a missing alert ID by opening the list with a message.

- [ ] Add failing parser and view-model tests for Persian `۱۲۳٫۵` → `123.5`, market zero and formula negative, ambiguous grouping, unknown market currency, edit and pause/resume, duplicate save, save after permission denial, and Set again preserving the original event.
- [ ] Implement the Settings, asset detail and notification navigation plus localized editor, confirmation and screen states. Keep an existing active rule visible when its source is removed.
- [ ] Run `./gradlew :app:testDebugUnitTest --tests '*AlertTargetParserTest' --tests '*PriceAlertsViewModelTest'` and require all cases to pass.

## PA05 — Connect Market Watch to the shared editor

**Files** — Modify `presentation/widget/AssetPriceWidget.kt`, `WidgetActions.kt`, `WidgetConfigurationScreen.kt`, `WidgetConfigurationViewModel.kt`, `WidgetConfigurationActivity.kt`, and PA04 navigation/resources. Add `MarketWatchAlertRouteTest.kt` under the widget JVM tests.

**Contract** — The launcher action passes app widget ID, saved configuration revision, item kind and stable item ID. Resolve it against Room before opening a target; validate widget kind, revision and item ID, and require an eligible saved row. Route invalid or superseded identifiers to the alerts list with the changed-item message. Use explicit activity intents with distinct identities per row and notification event.

- [ ] Add failing cases for two widgets with different formula definitions, market and formula rows sharing a numeric ID, a stale revision, a removed/reused widget ID, and an unsaved formula draft.
- [ ] Wire row taps via Glance activity actions and add the saved-item configuration affordance. Preserve chrome, quote text and scroll behavior. Use existing theme and row tokens.
- [ ] Run `./gradlew :app:testDebugUnitTest --tests '*MarketWatchAlertRouteTest' --tests '*AssetPriceWidgetPresentationTest' --tests '*WidgetConfigurationViewModelTest'` and require all cases to pass.

## PA06 — Complete implementation and host verification

- [ ] Prepare deterministic test fixtures for market and formula sequences, unavailable data, background refresh and persisted trigger state. Use debug/androidTest sources for any test-only provider or clock injection.
- [ ] Check the full spec against code and both string resource sets. Verify permission states, notification uniqueness, scheduling recovery and the migration schema. Cover any gaps with host tests and run `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`. Require exit code 0.
- [ ] Review the change set and update the task checklist. Record the build and fixtures for the final emulator pass.

## PA07 — Final emulator QA

Depends on PA01–PA06. This is the final task. Run emulator checks only once implementation and host verification are complete. If a defect requires a code fix, repeat the relevant host checks before rerunning this final task.

- [ ] On Android 13+ grant notifications from the first save, then cover deny, later recovery via Settings, and a disabled channel. Smoke-test on a supported pre-33 emulator without a runtime permission prompt.
- [ ] Install Market Watch. Create alerts from an asset row, formula row, and Configure. Verify that each opens the intended target and that a stale row or unsaved formula cannot select the wrong one.
- [ ] Use deterministic quote responses to cross and equal upper/lower targets with Folio backgrounded. Verify one notification per alert, its observed value and unit, and the tap destination from cold and warm starts. Re-run the same observation to verify deduplication. Use controlled WorkManager execution for deterministic periodic coverage and record any natural scheduling observation separately.
- [ ] Test edit, pause/resume, delete, Set again, widget removal, app-only monitoring, formula edits preserving old definitions, offline recovery, stale quotes, and a failed formula operand. Verify successful upgrade from v11 with retained widget and portfolio data.
- [ ] Check app screens and compact and expanded widget layouts in light and dark appearance, English and Persian RTL, with TalkBack and increased text size. Verify readable prices and actions, no clipping, and unchanged Refresh and Configure behavior. Record API levels, build, evidence and pass/fail for each scenario.

**Execution status (2026-12-04):** Partial on API 36. Instrumentation and UI evidence, plus remaining device gaps, are recorded in the SDD progress ledger. PA07 remains open: API <33, TalkBack, widget removal/app-only monitoring and several controlled scenarios still need coverage.
