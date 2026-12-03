# Folio Price Alerts

3 December 2026 · Proposed MVP

[Implementation plan](../plans/2026-12-03-price-alerts.md) · [Task checklist](../tasks/2026-12-03-price-alerts.md)

## User outcome

A user can ask Folio to notify them when a market price or saved Market Watch formula reaches a target. They can set an alert from a portfolio asset, directly from a Market Watch row, or from the Price alerts screen. A notification tells them what Folio observed and opens the corresponding alert.

The release covers market-priced portfolio assets, saved Market Watch asset rows, and saved Market Watch formulas with at least one market input. Manual-price assets and constant-only formulas are ineligible because they have no changing market feed. Recurring alerts, percentage changes, cloud sync, and trade execution are future scope.

## Entry points and editor

| Entry point | Interaction |
| --- | --- |
| Portfolio asset detail | Show **Set price alert** for eligible assets. Open the editor with the market preselected. |
| Market Watch launcher widget | Tap a saved asset or formula row to open its alert page in Folio. Show existing alerts for the same market or formula definition and **Set price alert**. Keep Refresh and Configure accessible in compact and expanded layouts. Use the row as the touch target so the quote retains its space. |
| Market Watch configuration | Offer **Price alerts** on saved items. A new or changed draft must be saved before it can create an alert for that version. This action opens the same Folio flow as the launcher. |
| Settings → Price alerts | Show enabled, paused, and triggered rules. **New alert** selects from eligible portfolio assets and items in saved Market Watch configurations. The list continues to show alerts whose original widget or asset was removed. |

The editor shows the target name, market provider or formula expression, latest available value and age, and the threshold unit. The user selects **At or above** or **At or below**, enters a target, and taps **Save alert**. The first release requires explicit direction and value. Show an inline error for invalid input and preserve unsaved edits across rotation or a permission dialog. Back discards the draft. Saving an identical open rule surfaces the existing rule. From the list, users can edit, pause, resume, delete with confirmation, or **Set again** from a triggered rule. Set again opens a new draft and preserves the earlier trigger record.

Use the provider-normalized market currency, displaying IRT as toman. Display formula results in the same units as the existing widget, without adding a currency or implicitly converting inputs. Market targets must be positive. Formula targets accept negative values and zero. Accept plain decimal input, including English, Persian and Arabic-Indic digits and the locale decimal separator. Reject ambiguous grouping, exponents, and malformed values. Store and compare decimal values directly. Use enough precision in summaries and trigger details to explain close comparisons. If a market adapter cannot resolve a reliable native currency before a quote arrives, require the first usable quote before saving that market alert. Formula alerts can be saved while inputs are unavailable.

Use FolioTheme, existing Folio components and tokens, Material 3 roles, and semantic warning colors. Use FolioWidgetTheme and the existing Glance row geometry. Localize English and Persian strings, keep formulas and market symbols readable in RTL, and provide TalkBack labels that identify the row's action. Use text for status alongside any color.

## Trigger rules

| Situation | Expected behavior |
| --- | --- |
| First eligible observation meets the target | Trigger once, including equality and gaps past the target. If the editor shows a fresh value already meeting the condition, explain that the next successful check can trigger immediately. |
| First observation misses the target | Continue monitoring until the inclusive comparison passes. |
| Failed, missing, stale, future-dated or wrong-currency quote | Skip that observation and keep the rule eligible for future checks. Show the data issue and last successful check where available. Asset prices must be positive. |
| Formula observation | Reuse the saved expression and existing evaluator. Require every distinct operand to succeed in the same shared refresh and pass the freshness checks. Use the oldest contributing quote time. Skip invalid evaluations, including division by zero. |
| Data returns after a gap | Evaluate the next eligible observation. Folio observes snapshots and can miss a target that was reached and reversed between checks. |
| Retry, concurrent refresh or rule edit | Atomically claim at most one event per alert. Recheck the version and enabled state before claiming. A refresh started before an edit, pause/resume, or new rule cannot trigger that revision. |
| Triggered | Retain the observed value, target, unit, quote time, and trigger time. Stop monitoring that rule. |

A runtime observation uses a successful result from the current refresh, with source quote time when available and successful fetch time as fallback. Reject data older than the existing six-hour cutoff. Cached values are useful for editor context and can be marked stale.

## Ownership and delivery

Alerts are local to the device. Market targets use a canonical provider and symbol plus the saved native currency. A formula alert stores a snapshot of its expression and ordered canonical inputs, with a saved name for display. Two formulas with the same normalized parsed expression and ordered input keys refer to the same target even if their display names differ. Reordering or cosmetic renaming does not change it. Editing the expression or operands creates a new target for future alerts. Existing rules keep monitoring the saved definition until the user deletes or replaces them. Explain this in the formula editor for alerts and in triggered details. Removing a widget or an asset leaves its alerts in Settings. A stale launcher shortcut resolves the widget, row ID, and revision against current saved state. If the selection changed, show **This Market Watch item changed** and link to **Price alerts**.

Use on-device checks through the existing shared market refresh operation. Schedule one unique, network-constrained alert job with a 15-minute WorkManager repeat interval while there are enabled alerts, even with no widgets installed. Reconcile after rule changes and app startup, and enqueue an immediate shared refresh on save, edit, or resume. Skip redundant alert-job refreshes when a successful shared refresh has already checked all enabled revisions in the last 15 minutes. App and widget refreshes can also evaluate alerts. Explain in the editor that Android and connectivity can delay checks and that a force-stopped app must be reopened. [Android WorkManager scheduling](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work)

Save first, then offer to enable Android notifications at the point of intent when needed. Use one **Price alerts** notification channel. When permission or the channel is blocked, continue monitoring and save any trigger with **Notification blocked** in the list. Offer **Enable notifications** or **Open notification settings** as appropriate. Re-enabling affects future triggers. The alert detail remains the source of truth for earlier triggers. A notification names the asset or formula, reports direction, value and threshold, and links to the specific alert. Use private lock-screen visibility with a generic public title. Use a standard Android notification at default importance. [Android notification permission](https://developer.android.com/develop/ui/compose/notifications/notification-permission) · [Creating Android notifications](https://developer.android.com/develop/ui/compose/notifications/create-notification)

## Approaches considered

- **Proposed for MVP — on-device monitoring with independent rules.** Fits Folio's account-free architecture, reuses existing sources, and makes widget removal safe. Delivery follows Android's background scheduling and network availability.
- **Server-side monitoring with push.** Could observe markets while a phone is offline, with notification delivery when the device reconnects. Requires operating a quote service, device registration, and provider coverage for saved formulas.
- **Live linkage to widget formulas.** Keeps an alert aligned with any later formula edit, but silently changes what a saved threshold measures. A saved definition preserves what the user confirmed.

## Acceptance and release

- A Market Watch market row and a formula row each lead to the preselected editor and can trigger an Android notification from a deterministic quote sequence while Folio is backgrounded.
- An app-created market alert still triggers with no widget installed. A formula alert continues using its original inputs after widget removal or a formula edit.
- Equality, overshoot, stale and failed data, duplicate observations, edits in flight, blocked notifications, and quote-unit handling match the rules above.
- English and Persian, light and dark appearance, TalkBack, and compact and expanded Market Watch layouts are covered in the **final emulator QA task**, after host checks and all implementation tasks.
