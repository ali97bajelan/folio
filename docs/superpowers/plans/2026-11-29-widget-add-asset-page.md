# Widget Configuration Asset Page Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Move asset selection into a dedicated widget configuration page with explicit Add and Cancel actions.

**Architecture:** Reuse the configuration Activity and formula editor page pattern. Persist an asset-page flag and the existing picker draft fields in WidgetConfigurationViewModel, then render either the item list or asset form from WidgetConfigurationScreen.

**Tech Stack:** Kotlin, Jetpack Compose Material 3, ViewModel, SavedStateHandle.

**Spec:** `docs/superpowers/specs/2026-11-29-widget-add-asset-page-design.md`

## Global Constraints

- Keep existing provider search, validation, duplicate detection, item ordering, and widget save behavior.
- Do not change the formula editor or market picker behavior.
- A validated, non-duplicate selection remains a draft until the user taps Add.
- Cancel or system back returns to configuration without adding the draft.
- The current page and asset draft survive Activity recreation using the existing ViewModel state restoration pattern.

## Review Focus

- Back or Cancel on the asset page discards its draft and returns to configuration.
- A duplicate market is never added, including after Activity recreation.
- Search selection and manual identifier validation continue to produce an addable selection.
- Save remains unavailable while either editor page is open.

---

### Task 1: Add persisted asset-editor state

**Files:**
- Modify: `app/src/main/java/com/example/folio/presentation/widget/WidgetConfigurationViewModel.kt`

**Interfaces:**
- Add `assetEditorOpen: Boolean` and derived `canAddMarket: Boolean` to `WidgetConfigurationUiState`.
- Add `openAssetEditor()` and `cancelAssetEditor()` to `WidgetConfigurationViewModel`.
- Persist `assetEditorOpen` through `SavedStateHandle` alongside the existing picker draft fields.

- [x] Add asset-page state, Add eligibility, and `canSave` gating to the UI state.
- [x] Implement `openAssetEditor()` to start a clean selection draft while preserving the selected asset type.
- [x] Implement `cancelAssetEditor()` to close the page and clear the uncommitted selection fields.
- [x] Make `addPendingMarket()` close the page only after adding a unique validated market; keep it open when the selection is invalid or duplicate.
- [x] Persist and restore the asset-page flag so Activity recreation returns to the same page and draft.

### Task 2: Split configuration and asset form pages

**Files:**
- Modify: `app/src/main/java/com/example/folio/presentation/widget/WidgetConfigurationScreen.kt`

**Interfaces:**
- Add `onOpenAssetEditor: () -> Unit` and `onCancelAssetEditor: () -> Unit` screen callbacks.
- Use `state.assetEditorOpen` and `state.canAddMarket` to render the asset form and its footer actions.

- [x] Show the item list and Add formula/Add asset actions on the main asset-price configuration page.
- [x] Move the existing asset type selector, picker, selected-market summary, and duplicate message into a dedicated asset form page.
- [x] Give the asset page a title, back action, primary Add action, and Cancel action; Add is enabled only for a validated non-duplicate selection.
- [x] Keep the formula editor's existing page and Done/Cancel actions unchanged.

### Task 3: Wire Activity navigation and back handling

**Files:**
- Modify: `app/src/main/java/com/example/folio/presentation/widget/WidgetConfigurationActivity.kt`

**Interfaces:**
- Wire screen callbacks to `openAssetEditor()` and `cancelAssetEditor()`.

- [x] Handle system back in order: cancel formula editing, cancel asset editing, otherwise cancel configuration.
- [x] Wire the asset-page open/cancel callbacks to the ViewModel.

No automated tests or builds are planned for this task.