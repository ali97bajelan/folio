# Market Watch Formula Items

Date 2026-11-29 · Proposed

[Implementation plan](../plans/2026-11-29-market-watch-formulas.md)

## User outcome

A Market Watch widget can contain asset prices, custom formulas, or a mix of both. Each formula has a name and calculates one value from the selected markets’ latest usable prices. For example, a formula named **Implied USDT rate** with `BTC-IRT / BTC-USDT` shows `105,000` when its inputs are `10,500,000,000 IRT` and `100,000 USDT`.

## Create and edit

1. Open the widget’s **Configure** screen from the launcher widget or the app’s widget management screen. The ordered **Items** list shows assets and formulas, with **Add asset** and **Add formula** actions.
2. In the formula editor, enter a name and build the expression with **Insert market**, operator, and parenthesis controls. **Insert market** opens Folio’s market picker. Show the pair and provider on each market token and allow insertion and deletion at the caret. This keeps the hyphen in `BTC-IRT` inside a single operand and lets users select markets outside the portfolio or the widget’s visible asset rows.
3. Show a **Preview** below the expression, using cached prices as the draft changes. Show each distinct input’s quote and native currency so users can check the operands. **Refresh preview** fetches the draft’s distinct inputs on demand and updates the preview when they return. A late response from an earlier draft cannot update the current preview.
4. **Add formula** or **Done** applies the editor changes to the item list. The outer **Save** applies the widget configuration. Back or Cancel in the editor discards its edits. Back or Cancel from configuration discards the widget draft. Preserve unfinished drafts across activity recreation.
5. From the list, users can edit, remove, or reorder a formula like an asset row. Editing keeps the row in its current position. Each widget has its own list and requires at least one item. Add English and Persian labels and accessibility descriptions, keep the expression readable left to right in Persian, and make actions usable without drag gestures.

## Evaluation and display

- Support binary `+`, `-`, `*`, and `/`, with parentheses. Multiplication and division take precedence over addition and subtraction. Operators of the same precedence evaluate left to right. A price token can appear more than once. Users can enter decimal constants directly, such as `@1 / @2 * 41.47`; constants use the same decimal arithmetic and do not require a price lookup. Operands are markets selected from the picker. Formula items cannot reference other formulas. Require a nonblank name of up to 40 characters and allow up to 64 expression tokens and 16 distinct markets per formula. Explain a limit when the user reaches it.
- Use each market’s native quote directly with decimal arithmetic. Format the result as a localized derived number with up to eight significant digits and scientific notation for nonzero magnitudes below `0.000001` or at least `1,000,000,000` after rounding. Display zero and negative results normally. The preview explains that the calculation uses the quoted currencies. Formula rows show their name and result in the same scrollable list as assets. They use a neutral formula icon and keep room for a short status line.
- Save publishes from the quote cache immediately and queues the existing refresh. Manual, periodic, and app price refreshes include formula inputs, deduplicated across all widgets and portfolio markets. Each formula uses the latest usable quote per input. Its effective timestamp is the oldest contributing quote time, falling back to that quote’s last successful refresh time when needed. Use the existing six-hour freshness threshold. If any usable input is stale, or a failed refresh left a cached input in use, keep the result and show its status.
- Formula inputs keep their cache entries while any asset row or formula in any widget refers to them. Removing a visible asset row leaves formulas that use that market intact. An in-flight refresh cannot publish a result for a superseded widget configuration.

| State | Editor | Widget row |
| --- | --- | --- |
| Empty, malformed, unbalanced, or incomplete expression | Explain the first error near the expression and disable Add or Done. | Show **Invalid formula** if a saved formula cannot be read. |
| A price is unavailable | Name the missing market and provider. Permit saving a structurally valid formula and retry via **Refresh preview**. | Show **Waiting for prices** before an attempt, then **Price unavailable** if a required price is still missing after an attempt. |
| A divisor evaluates to zero | Show **Cannot divide by zero** and permit saving a structurally valid formula. | Show **Cannot divide by zero** and reevaluate on the next refresh. |
| All inputs are usable | Show the result and its age. Flag stale inputs or cached inputs whose latest refresh failed. | Show the result. Prefer **Refresh failed** over **Stale** when both apply. |

For a valid expression with a missing input, report the missing input before attempting the arithmetic. A saved formula recovers automatically when its next usable prices produce a result. Other rows keep rendering when one formula is unavailable.

## Proposed defaults

The proposal uses a picker-driven editor so each token retains its exact pair and provider. It allows formula-only widgets and saving structurally valid formulas with unavailable results. It uses the existing shared quote cache so formulas and asset rows reflect the same price data.
