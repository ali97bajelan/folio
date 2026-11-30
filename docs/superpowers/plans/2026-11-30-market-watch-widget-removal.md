# Market-watch Widget Removal Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Preserve every item in a removed market-watch widget as inactive and visible, then seed a newly added market-watch widget from the most recently removed configuration.

**Architecture:** Add a nullable `retained_at` timestamp to `widget_configuration`. Removal deactivates all market and formula rows and retains the price-widget configuration; installed-widget queries exclude retained rows. Before loading a configuration draft, reconcile launcher IDs against their current widget kinds. The configuration activity then uses the most recently retained configuration as the draft source for a new widget ID, resetting cloned formula IDs.

**Tech Stack:** Kotlin, Room, Glance AppWidget lifecycle, Compose configuration activity.

**Spec:** [2026-11-30-market-watch-widget-removal-design.md](../specs/2026-11-30-market-watch-widget-removal-design.md)

## Global Constraints

- Preserve portfolio widget deletion behavior.
- Do not change the configuration UI or visual design.
- Keep retained configuration rows in Room and exclude them from installed widget refresh/reconciliation.
- All market and formula items from a removed market-watch configuration must be inactive.
- Clone formula items with `formulaId = 0L` for a new widget ID.
- Do not add or run tests unless the user asks to test or verify implementation.

## Review Focus

- A missing widget ID with a saved market-watch row: retain the row and deactivate every market and formula item.
- A retained row whose ID returns under the same widget kind: clear its retained marker while keeping all items inactive.
- A retained row whose ID is now installed as a different widget kind: delete the conflicting row.
- A fresh widget ID with a retained source: show the prior item list inactive and preserve ordering.
- Cloned formulas: reset their IDs so Room inserts rows owned by the new widget.
- A retained configuration during periodic refresh: do not request quotes for its inactive items.

---

### Task 1: Persist retained widget configurations

**Files:**
- Modify: `app/src/main/java/com/example/folio/data/widget/WidgetStorage.kt`
- Modify: `app/src/main/java/com/example/folio/data/widget/WidgetRepository.kt`
- Modify: `app/src/main/java/com/example/folio/data/local/PortfolioDatabase.kt`
- Modify: `app/src/main/java/com/example/folio/FolioApplication.kt`
- Create: `app/schemas/com.example.folio.data.local.PortfolioDatabase/10.json`

**Interfaces:**
- Produce `WidgetRepository.retainDeletedWidgets(appWidgetIds: Set<Int>)`.
- Produce `WidgetRepository.latestReusableAssetPriceConfiguration(): WidgetConfiguration?`.
- Produce `WidgetRepository.retainedConfigurations(): List<WidgetConfiguration>` and `WidgetRepository.restoreRetainedWidgets(appWidgetIds: Set<Int>)` for reconciliation.
- Make `WidgetRepository.configurations()` return only non-retained configurations; keep an all-configurations DAO query for ID-remapping safety.

- [x] Add nullable `retainedAt: Long?` mapped to `retained_at` on `WidgetConfigurationEntity`.
- [x] Add `MIGRATION_9_10` that adds nullable `retained_at INTEGER`; register it in `FolioApplication` and set the Room version to 10.
- [x] Add DAO operations to retain deleted market-watch rows (timestamp the parent, increment revision, and set all child `is_active` values to false), delete portfolio rows by ID, list retained configurations, load the latest retained configuration by `retained_at DESC`, and clear retention for IDs that return under the same widget kind without activating their items.
- [x] Add an installed-configurations query that excludes rows with non-null `retained_at`; have `WidgetRepository.configurations()` use it while ID remapping still sees every row.
- [x] Export schema 10 from schema 9 with the new nullable column.
- [x] Review the entity, migration, and exported schema for matching column name, type, and nullability.

### Task 2: Preserve removed market-watch configurations

**Files:**
- Modify: `app/src/main/java/com/example/folio/presentation/widget/WidgetRefreshScheduler.kt`

**Interfaces:**
- Consume `WidgetRepository.retainDeletedWidgets(Set<Int>)`, `retainedConfigurations()`, and `restoreRetainedWidgets(Set<Int>)` from Task 1.
- Keep `WidgetRepository.remove(Set<Int>)` for configurations that must be discarded.

- [x] Route the lifecycle worker's `DELETE` action through `retainDeletedWidgets`.
- [x] In reconciliation, retain active price-widget rows whose IDs are no longer installed; hard-delete portfolio rows with missing IDs and any rows whose IDs are installed under a different widget kind; clear retention without activating items if a retained ID returns under the price-widget kind.
- [x] Keep retained rows out of installed-ID comparison, scheduled refresh targets, and periodic-work decisions.
- [x] Reconcile launcher IDs and widget kinds before loading a configuration draft, so queued removals and cross-kind ID reuse cannot select stale state or reject placement.
- [x] During backup ID remapping, move retained preset rows that collide with restored IDs to unused storage-only IDs; continue rejecting collisions with non-retained configurations.

### Task 3: Restore inactive items for a newly added widget

**Files:**
- Modify: `app/src/main/java/com/example/folio/presentation/widget/WidgetConfigurationActivity.kt`
- Modify: `app/src/main/java/com/example/folio/presentation/widget/WidgetConfigurationViewModel.kt`

**Interfaces:**
- Consume `WidgetRepository.latestReusableAssetPriceConfiguration(): WidgetConfiguration?`.
- Keep `initialize(appWidgetId: Int, kind: WidgetKind, existing: WidgetConfiguration?)` as the configuration draft entry point.

- [x] In the activity, use the saved configuration for the requested ID first; if absent for an `ASSET_PRICE` widget, load the latest retained configuration.
- [x] Let initialization seed the draft from a same-kind source with a different widget ID, while always saving under the requested ID.
- [x] When the source ID differs, copy each formula with `formulaId = 0L`; preserve item order, content, and inactive status.
- [x] Confirm that saving the new widget clears retention only for the new ID and leaves the retained source available for another placement.

### Task 4: Review the implementation

**Files:**
- Review all files modified in Tasks 1–3.

- [x] Run Android Studio inspections on the modified Kotlin files and address reported errors (no errors reported).
- [x] Inspect the final diff for unrelated changes and confirm that no configuration-screen visuals or portfolio removal behavior changed.
- [x] Do not run or add tests unless the user requests verification.
