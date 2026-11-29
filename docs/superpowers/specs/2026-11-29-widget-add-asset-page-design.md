# Widget Configuration Asset Page Design

## Intent
Move asset selection for the asset price widget from the main configuration form to a dedicated page, following the existing formula editor page. This keeps the item list focused while giving asset search and manual provider entry room to work.

## Current behavior
PriceOptions currently shows the item list, formula action, asset type selector, market picker, and add-selected-asset action in one card. The formula editor already opens as a page within the same configuration Activity, with its draft held by WidgetConfigurationViewModel. The market picker is reusable and its outer draft fields are already persisted through SavedStateHandle.

## Proposed behavior
- The main configuration page shows the configured item list and actions to add a formula or asset.
- Tapping Add asset opens a dedicated page containing the existing asset type selector, provider search, manual identifier field, validation feedback, duplicate warning, and selected-asset summary.
- A validated, non-duplicate selection remains a draft until the user taps Add. Add inserts the market item and returns to the configuration page.
- Cancel or system back returns to configuration without adding the draft.
- The current page and asset draft survive Activity recreation using the existing ViewModel state restoration pattern.
- The asset page has explicit Add and Cancel actions, matching the formula page's Done and Cancel actions.

## Scope
Keep existing provider search, validation, duplicate detection, item ordering, and widget save behavior. Do not change the formula editor or market picker behavior.

## Approaches
1. Use a configuration page state in the existing Activity (chosen). Reuse the formula editor's conditional page pattern and the current market picker. This keeps navigation and draft ownership in the existing ViewModel and matches the requested flow.
2. Create a separate Activity or navigation destination. This adds routing and state transfer for the same configuration draft without a need for a separate lifecycle boundary.
3. Keep the fields inline and collapse them. This avoids page state but does not meet the request for an asset form page.

The selected approach is the existing Activity page pattern, with an explicit Add action as requested.