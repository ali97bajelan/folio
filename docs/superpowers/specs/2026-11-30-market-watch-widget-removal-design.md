# Market-watch widget removal design

## Intent and goals

Removing a market-watch widget from the launcher must preserve its saved item list. Every market and formula item from that removed widget becomes inactive, remains visible in configuration, and can be activated when the user adds a market-watch widget again. A new widget ID should be initialized from the most recently removed market-watch configuration.

## Non-goals and constraints

- Do not change the portfolio widget removal behavior.
- Do not change the configuration UI; it already displays item rows and supports activation.
- Keep configuration and ordered item data in Room. Launcher removal and later widget addition can occur after process death, and the new widget receives a different ID.
- When cloning formulas to a new widget ID, create new formula rows so formula IDs remain owned by the new configuration.
- Retained configurations must not be treated as installed widgets or contribute active quote requests.

## Approaches

1. **Retain the removed Room configuration with a removal timestamp (chosen).** Deactivate its market and formula rows, keep the configuration and rows, and use the latest retained configuration to initialize a newly added widget. This reuses Folio’s existing per-widget model and keeps selections visible.
2. **Copy selections into a separate shared preset.** This separates reusable state from installed widgets but adds a second storage path and synchronization rules.

The first approach was chosen because it preserves the removed configuration as requested and fits the current per-widget persistence model.

## Implementation calls

- Add a nullable removal timestamp to widget configurations with a Room migration.
- Handle both launcher deletion callbacks and startup reconciliation: retain removed market-watch configurations with every item inactive; continue deleting removed portfolio configurations and configurations whose widget ID now belongs to a different widget kind.
- Exclude retained configurations from installed-widget reconciliation and quote refresh work.
- When configuration opens for a new market-watch widget ID with no saved configuration, load the most recently removed configuration as an inactive draft. Saving creates an independent configuration under the new ID.
