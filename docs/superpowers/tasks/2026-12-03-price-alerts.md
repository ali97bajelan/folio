# Folio Price Alerts Tasks

3 December 2026 · Proposed

[Specification](../specs/2026-12-03-price-alerts-design.md) · [Implementation plan and verification steps](../plans/2026-12-03-price-alerts.md)

| ID | Task | Depends on | Exit criteria |
| --- | --- | --- | --- |
| PA01 | Room rules, target snapshots and trigger events | — | Additive migration preserves existing data. Duplicate rules and trigger claims are handled atomically. |
| PA02 | Decimal threshold evaluator | PA01 | Inclusive comparisons and current-refresh freshness, unit and formula checks pass JVM fixtures. |
| PA03 | Shared refresh, scheduler and notifications | PA01, PA02 | Alerts can run without widgets. Retry, edits in flight, blocked delivery, cancellation and quote deduplication are covered. |
| PA04 | App creation and management | PA01–PA03 | Asset detail, Settings and notification taps reach the correct destination. Localized editor saves valid rules and shows source, data and delivery state. |
| PA05 | Market Watch entry points | PA01, PA04 | Saved asset and formula rows open the prefilled editor flow. Stale identifiers and unsaved configurations are handled safely. |
| PA06 | Host verification and QA fixture preparation | PA01–PA05 | JVM tests, lint and debug assembly pass. Migration and deterministic QA fixtures are ready. |
| PA07 | Final emulator QA | PA01–PA06 | Record results for background delivery, lifecycle, migration, permission and launcher flows, plus accessibility and appearance. |

## Progress

- [x] PA01 — Persistence and migration
- [x] PA02 — Quote and formula evaluation
- [x] PA03 — Background checks and notifications
- [x] PA04 — App editor and alert management
- [x] PA05 — Market Watch entry points
- [x] PA06 — Host verification
- [ ] PA07 — Emulator QA after all implementation and host verification (partial API 36 run recorded in the SDD ledger; API <33 and remaining scenarios still need coverage)
