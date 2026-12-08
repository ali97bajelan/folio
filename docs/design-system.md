# Folio design system

This is the implementation guide for new Folio screens, feature flows, and home-screen widgets. Shared definitions live in [FolioTokens.kt](../app/src/main/java/com/example/folio/presentation/design/FolioTokens.kt), [FolioTheme.kt](../app/src/main/java/com/example/folio/presentation/design/FolioTheme.kt), [FolioComponents.kt](../app/src/main/java/com/example/folio/presentation/design/FolioComponents.kt), and [FolioWidgetTheme.kt](../app/src/main/java/com/example/folio/presentation/widget/FolioWidgetTheme.kt). Use those definitions as the source of truth; this guide records the current values and how production code uses them.

The guide distinguishes:

- **Established default** — provided by a shared Folio component or token and suitable for new work.
- **Observed exception** — existing screen-specific behavior or literal; do not copy it as a system rule.
- **Open decision** — the implementation does not establish one app-wide answer.

## Foundations

### Appearance and precedence

[AppTheme.kt](../app/src/main/java/com/example/folio/presentation/AppTheme.kt) defines `AppTheme.DARK`, `AppTheme.LIGHT`, and `AppTheme.SYSTEM`. `ThemePreferences` persists the selected value under `theme` in `app_preferences`; a missing or unknown preference resolves to `SYSTEM`.

| Selection | Compose appearance | Live Glance widget appearance |
| --- | --- | --- |
| `AppTheme.DARK` | `FolioDarkColorScheme` and `FolioDarkSemanticColors` | Dark Folio providers are fixed for both launcher day and night modes |
| `AppTheme.LIGHT` | `FolioLightColorScheme` and `FolioLightSemanticColors` | Light Folio providers are fixed for both launcher day and night modes |
| `AppTheme.SYSTEM` | Uses `isSystemInDarkTheme()` | Day/night `ColorProviders` resolve from system appearance |

`FolioTheme` is the Compose root and `FolioWidgetTheme` is the Glance root. The Android XML theme and picker preview resources use Android's `values` and `values-night` qualifiers. Those XML resources follow system night mode; the app's explicit appearance choice is passed to Compose and to live widgets. See [Theme.Folio resources](../app/src/main/res/values/themes.xml), [night Theme.Folio resources](../app/src/main/res/values-night/themes.xml), and the widget appearance section below.

### Color roles

For ordinary UI, use the relevant `MaterialTheme.colorScheme` role. For domain status, use `LocalFolioSemanticColors.current`. Do not place palette literals in a screen. The exact Compose schemes are `FolioLightColorScheme` and `FolioDarkColorScheme` in [FolioTokens.kt](../app/src/main/java/com/example/folio/presentation/design/FolioTokens.kt).

| Material role | Light | Dark |
| --- | --- | --- |
| `background` | `#F7F8FA` | `#051424` |
| `onBackground` | `#171C25` | `#D4E4FA` |
| `surface` | `#FFFFFF` | `#051424` |
| `onSurface` | `#171C25` | `#D4E4FA` |
| `surfaceVariant` | `#F0F2F5` | `#122131` |
| `onSurfaceVariant` | `#555D67` | `#D8C3AD` |
| `primary` | `#855300` | `#FFC174` |
| `onPrimary` | `#FFFFFF` | `#472A00` |
| `primaryContainer` | `#FFDDB8` | `#F59E0B` |
| `onPrimaryContainer` | `#2A1700` | `#613B00` |
| `secondary` | `#006B4F` | `#4EDEA3` |
| `onSecondary` | `#FFFFFF` | `#003824` |
| `secondaryContainer` | `#B5F1D5` | `#00A572` |
| `onSecondaryContainer` | `#002113` | `#00311F` |
| `tertiary` | `#4B4F9B` | `#C7C8FF` |
| `onTertiary` | `#FFFFFF` | `#1000A9` |
| `tertiaryContainer` | `#DEDEFF` | `#34365F` |
| `onTertiaryContainer` | `#17174F` | `#E1E1FF` |
| `error` | `#B3261E` | `#FFB4AB` |
| `onError` | `#FFFFFF` | `#690005` |
| `errorContainer` | `#F9DEDC` | `#93000A` |
| `onErrorContainer` | `#410E0B` | `#FFDAD6` |
| `outline` | `#79716A` | `#A08E7A` |
| `outlineVariant` | `#E3DAD0` | `#273647` |
| `inverseSurface` | `#30323A` | `#D4E4FA` |
| `inverseOnSurface` | `#F1F0F4` | `#233143` |
| `inversePrimary` | `#FFC174` | `#855300` |
| `scrim` | `#000000` | `#000000` |

Semantic roles are defined by `FolioLightSemanticColors` and `FolioDarkSemanticColors` in the same file. Use gain/loss for financial direction, warning for stale or attention state, the matching container for a status background, border for domain dividers, and the ordered allocation series for chart/legend identity.

| Semantic role | Light | Dark |
| --- | --- | --- |
| `gain` | `#006B4F` | `#4EDEA3` |
| `loss` | `#B3261E` | `#FFB4AB` |
| `warning` | `#855300` | `#FFC174` |
| `gainContainer` | `#D8F3E8` | `#123F38` |
| `lossContainer` | `#F9E1E4` | `#4B2634` |
| `warningContainer` | `#FFEAC2` | `#44371F` |
| `disabled` | `#79716A` | `#A08E7A` |
| `border` | `#E3DAD0` | `#273647` |

The semantic `lossContainer` (`#F9E1E4` in light mode) is intentionally a different value from Material `errorContainer` (`#F9DEDC`). Keep the roles distinct. `allocationSeries` has the same eight colors in both modes and in this order:

1. `#4EDEA3`
2. `#FFC174`
3. `#C7C8FF`
4. `#D8C3AD`
5. `#5BC0EB`
6. `#E28F63`
7. `#5FADB7`
8. `#9B8CFF`

The domain roles are also exposed to Glance through `LocalFolioWidgetSemanticColors`. Use the Material scheme for general surfaces, text, and controls, and the semantic local for gain, loss, warning, containers, disabled custom content, borders, and allocation colors. Keep a signed value or status label with color-coded values so color is not the only signal.

### Typography

`FolioTypography` is `Typography()` with Material 3 defaults; Folio does not currently install a custom font family or redefine individual Compose type roles. Use `MaterialTheme.typography` roles such as `headlineMedium`, `titleLarge`, `titleMedium`, `bodyMedium`, and `labelSmall` according to hierarchy. Shared components show the actual usage in [FolioComponents.kt](../app/src/main/java/com/example/folio/presentation/design/FolioComponents.kt).

Glance has its own explicit `FolioWidgetTokens.Type` sizes. They are `caption` 9sp, `small` 10sp, `body` 11sp, `bodyLarge` 12sp, `title` 13sp, `titleLarge` 14sp, `heading` 15sp, `priceCompact` 16sp, `badge` 17sp, `compactTotalLong` (same as `badge`, 17sp), `price` 19sp, `totalCompact` 22sp, `totalMedium` 28sp, and `totalLarge` 32sp.

### Spacing, sizes, shapes, and elevation

Use the named Compose tokens in `FolioTokens.kt`; `FolioSpacing.all` is the ordered general spacing scale. The `segmented*` entries are specialized selector metrics: group inset 3dp, item gap 2dp, and label inset 2dp.

| Token | Value |
| --- | --- |
| `FolioSpacing.extraSmall` | 4dp |
| `FolioSpacing.small` | 8dp |
| `FolioSpacing.medium` | 12dp |
| `FolioSpacing.large` | 16dp |
| `FolioSpacing.extraLarge` | 24dp |
| `FolioSpacing.extraExtraLarge` | 32dp |
| `FolioSpacing.segmentedGroupInset` | 3dp |
| `FolioSpacing.segmentedItemGap` | 2dp |
| `FolioSpacing.segmentedLabelInset` | 2dp |
| `FolioControlSize.segmentedVisualHeight` | 32dp |
| `FolioMarketLookupTokens.resultRowHeight` | 64dp |
| `FolioMarketLookupTokens.maxTickerWidth` | 96dp |
| `FolioMarketLookupTokens.metadataGap` | 2dp |
| `FolioChartTokens.allocationRingDiameter` | 132dp |
| `FolioChartTokens.allocationRingStrokeWidth` | 18dp |
| `FolioChartTokens.allocationLegendMarkerSize` | 9dp |
| `FolioChartTokens.allocationValueMaxWidth` | 88dp |
| `FolioWindowTokens.Navigation.railMinWidth` | 600dp |
| `FolioWindowTokens.Navigation.railMinHeight` | 480dp |
| `FolioWindowTokens.Content.standardMaxWidth` | 840dp |
| `FolioWindowTokens.Content.formMaxWidth` | 600dp |
| `FolioIconSize.small` | 16dp |
| `FolioIconSize.medium` | 20dp |
| `FolioIconSize.large` | 24dp |
| `FolioMinimumTouchTarget` | 48dp |
| `FolioShapeTokens.small` | 8dp corners |
| `FolioShapeTokens.medium` | 12dp corners |
| `FolioShapeTokens.large` | 16dp corners |
| `FolioShapeTokens.pill` | 50% rounded corners (`RoundedCornerShape(50)`) |
| `FolioElevation.level0` | 0dp |
| `FolioElevation.level1` | 1dp |
| `FolioElevation.level2` | 3dp |
| `FolioMotion.SHORT_MILLIS` | 150ms |
| `FolioMotion.MEDIUM_MILLIS` | 250ms |

`FolioMarketLookupTokens` groups market picker row sizing, `FolioChartTokens` groups allocation chart geometry, and `FolioWindowTokens` groups app-window navigation thresholds and page-width limits. Use these named values for their component roles instead of inline dimensions.

`FolioShapes` maps Material shape roles to these corner tokens: `extraSmall` uses `small`; `small` and `medium` use `medium`; `large` and `extraLarge` use `large`. `FolioCard` uses the large token and the elevation levels for default, pressed/focused, and hovered/dragged states.

Use `FolioMotion.SHORT_MILLIS` (150ms) for small state changes and `FolioMotion.MEDIUM_MILLIS` (250ms) for larger content-size changes. [FolioSegmentedSelector](../app/src/main/java/com/example/folio/presentation/design/FolioComponents.kt) animates selected text/container colors with the short token; the add-location sheet in [PortfolioApp.kt](../app/src/main/java/com/example/folio/presentation/PortfolioApp.kt) animates content resizing with the medium token. Prefer these tokens over local duration literals. Keep Material components' built-in entrance, exit, gesture, and ripple motion instead of layering custom timing over them.

### Icons and touch targets

Use `FolioIconSize` for Compose icon dimensions. `FolioIcons` provides the shared `Dashboard`, `AccountBalanceWallet`, and `ReceiptLong` vectors; use Material icons where there is no Folio-specific glyph. See [FolioIcons.kt](../app/src/main/java/com/example/folio/presentation/icons/FolioIcons.kt).

Use `FolioIconAction` for labeled icon buttons and pass a localized `contentDescription`. Decorative icons should use a null description when their adjacent text already communicates the meaning. Shared buttons, chips, selectors, and `FolioListRow` apply a 48dp minimum height; `FolioIconAction` applies the minimum to both dimensions. Widget action wrappers use a 48dp clickable area around a 32dp visible button. These are component guarantees, not proof that every legacy clickable control has a 48dp target.

## Components

The shared component implementations are in [FolioComponents.kt](../app/src/main/java/com/example/folio/presentation/design/FolioComponents.kt). Use a matching Folio component before styling an equivalent Material control locally. Variants and slots below describe the current function signatures and behavior.

| Component | Use and meaningful variants/slots | States and production reference |
| --- | --- | --- |
| `FolioPage` | Standard scrollable page. Slots: optional subtitle, heading visibility, wrapping `actions`, action alignment, content, and a fixed `footer`. Tune `contentTopSpacing` only for a real layout need. | Content scrolls while footer stays outside the scroll area. Used for alert list/detail and the alert editor's pinned actions in [PriceAlertsScreen.kt](../app/src/main/java/com/example/folio/presentation/alert/PriceAlertsScreen.kt) and [PriceAlertEditor.kt](../app/src/main/java/com/example/folio/presentation/alert/PriceAlertEditor.kt). |
| `FolioTopBar` | Contextual child-page title, required `onBack` and localized `backDescription`, optional action slot, and optional `windowInsets` override. | One-line ellipsized title and back icon action. Uses Material's top/horizontal safe insets by default; the shell excludes logical start when its rail already owns that edge. Used by `PortfolioApp`. |
| `FolioPrimaryButton` | Main action; optional leading icon, `enabled`, and shape. | Enabled/disabled. Used for adding and saving price alerts and widget configuration actions. |
| `FolioSecondaryButton` | Alternate, cancel, or non-destructive action; optional leading icon, `enabled`, and shape. | Enabled/disabled outlined Material button. Used for alert pause/resume, edit, and cancel. |
| `FolioDestructiveButton` | Destructive confirmation action. | Uses Material error/on-error colors and supports `enabled`. Used for alert deletion. |
| `FolioButtonRow` | Full-width row for related actions; space children by `FolioSpacing.small`. | It does not assign equal widths automatically. Give each child `Modifier.weight(1f)` when the actions should be equal, as in `PriceAlertEditor`. |
| `FolioIconAction` | Icon-only action with required `contentDescription`, optional `enabled` and `tint`. | Uses the 48dp target and 24dp icon. Used by contextual bars and widget configuration lists. |
| `FolioCard` | Standard surface-variant card with a `ColumnScope` content slot and optional `contentPadding`. | Material card elevation responds to pressed, focused, hovered, and dragged states. Used for dashboard panels and alert cards. |
| `FolioListRow` | Aligned row with optional `leading` and `trailing` slots, optional `onClick`, and configurable vertical padding. | 48dp minimum height; clickable only when `onClick` is supplied. Used by alert cards, market instrument results, and widget item lists. |
| `FolioFinancialValue` | Display an already formatted financial or identifier string. Configure `color`, typography `style`, `fontWeight`, `maxLines`, and `isolateDirection`. | Ellipsizes at the line limit and applies left-to-right isolation by default. Used in alert detail and market search results. |
| `FolioField` | Standard outlined text input. Supports label, supporting text, placeholder, error state, `singleLine`, enabled/read-only states, `KeyboardOptions`, leading/trailing icons, suffix, and `VisualTransformation`. | Converts Unicode decimal digits to English digits on input and callback. Used in alert editing, asset forms, and market search. |
| `FolioSegmentedSelector` | Default for persistent mutually exclusive choices. Supports an optional label, full-width weighted segments (`optionWeight`), compact inline layout (`expandToWidth = false`), localized `optionLabel`, and custom `optionContent`. | Full-width mode uses a `surfaceVariant` pill track and selected `primary` fill. Compact mode removes the track and uses a 32dp-minimum `primaryContainer` selected tile; both modes preserve 48dp radio-button touch targets. Used for asset form category, pricing mode, subtype, and status, settings, portfolio currency/history in [PortfolioApp.kt](../app/src/main/java/com/example/folio/presentation/PortfolioApp.kt); alert condition in [PriceAlertEditor.kt](../app/src/main/java/com/example/folio/presentation/alert/PriceAlertEditor.kt); and widget choices in [WidgetConfigurationScreen.kt](../app/src/main/java/com/example/folio/presentation/widget/WidgetConfigurationScreen.kt). |
| `FolioChoiceChips` | FilterChip group with a label, custom `optionLabel`, centered wrapping, or `equalWidth` row layout. Keep it for action suggestions and chip-style collections; it is not the default for persistent mutually exclusive choices. | Supports optional selected highlighting and the shared minimum height. Used for nonpersistent percentage suggestions in [PriceAlertEditor.kt](../app/src/main/java/com/example/folio/presentation/alert/PriceAlertEditor.kt); use `FolioSegmentedSelector` when the choice represents a saved option. |
| `FolioSelector` | Single selection from a dropdown. Supports a composable option label and optional `labelAbove`. | Read-only exposed dropdown field; options have a 48dp minimum height. Used for alert targets and asset form choices. |
| `FolioDialog` | Confirm/dismiss dialog with required title, message, button labels, and callbacks. Set `destructive` for destructive confirmation; `supportingError` and `working` are optional. | Working state shows progress and disables the buttons. Used to confirm alert deletion; the error and working variants are supported by the component but are not set in that production call. |
| `FolioStateMessage` | Inline loading, error, empty, informational, or success feedback; optional title and action label/callback. | `FolioMessageKind.Loading` adds progress; `Success` uses `MaterialTheme.colorScheme.secondary` for message text; all messages are polite live regions. Alert saved/deleted notices use `Success`; search and widget prompts use `Info`. |

### When to use Material directly

Use a Folio wrapper whenever it expresses the same repeated purpose and behavior. Use native Material 3 components directly for a distinct control with no Folio equivalent, while still taking colors, typography, shapes, spacing, and touch sizes from Folio. The root `Scaffold`, `NavigationBar`, `SnackbarHost`, `HorizontalDivider`, `ModalBottomSheet`, and custom `Canvas` charts are examples with no shared Folio wrapper.

If a direct Material pattern starts repeating with the same Folio-specific styling or state behavior, extend or add a named shared component and document it here. Do not wrap a one-off primitive solely to rename it.

## Screens and flows

### Page structure and navigation

`PortfolioApp` owns `FolioTheme`, the root Material `Scaffold`, route state, the contextual top bar, and an adaptive `NavigationSuiteScaffold`. It uses `FOLIO_NAVIGATION_DESTINATIONS` as the shared destination model; the T2 window policy selects a bottom bar or start rail on the top-level routes `dashboard`, `assets`, `transactions`, and `settings`, while child routes use `NavigationSuiteType.None`. `selectedFolioNavigationRoute` keeps selection route-driven, and `FolioNavigationTest` covers top-level selection and child-route behavior. The existing `NavHost`/`NavController` route pattern remains in place; use `PriceAlertDestination` as the typed route example. See [PortfolioApp.kt](../app/src/main/java/com/example/folio/presentation/PortfolioApp.kt).

Use `FolioTopBar` on child routes. Its back callback should follow the destination's cancellation or discard behavior before popping. The current `BackHandler` explicitly cancels price-alert editor state before popping those editor routes; do not assume every destination has that custom handler.

`PortfolioApp.Page` and `PanelCard` are private adapters to `FolioPage` and `FolioCard`, so the older portfolio routes still use the shared page/card primitives. New feature code should call the Folio components directly instead of adding another local alias.

### Scrolling, insets, lists, and cards

`FolioPage` centers its vertically scrolling content and optional fixed footer within `contentMaxWidth`; the default standard-page maximum is 840dp, and form pages pass the 600dp form maximum. Both limits include the page's 16dp horizontal gutters. The footer stays outside the single scroll container and shares its width cap. The widget configuration screen also caps its main options and pinned action row at 600dp. The root contextual `Scaffold` applies its `paddingValues` to `NavHost` and consumes them there. For forms that need keyboard space, keep a single `imePadding()` owner outside the scroll container; `FormPage` is the established pattern.

Use `FolioCard` for repeated card surfaces and `FolioListRow` for aligned row content and row actions. For bounded content and form/detail pages, the `FolioPage` column is the established shell. There is no shared lazy-list wrapper; `MarketInstrumentPicker` uses `LazyColumn` for search results. For a large or unbounded collection, use a lazy container appropriate to the screen and keep each row on the shared components rather than copying the current small-list loops.

`FolioWindowLayoutPolicy` in [FolioWindowLayoutPolicy.kt](../app/src/main/java/com/example/folio/presentation/window/FolioWindowLayoutPolicy.kt) resolves the usable region after safe insets and separating or fully occluding folds, then selects bottom navigation below 600dp width or 480dp height and a start rail otherwise. When a fold selects one safe region, `PortfolioApp` sizes and positions the shell inside that region and consumes those safe bounds. Otherwise, `NavigationSuiteScaffold` owns the navigation bar or rail insets; the inner `Scaffold` excludes the edge owned by that suite component and applies and consumes the remaining content padding. The custom branded top bar applies safe top and side insets; a rail owns logical start, so the content pane keeps only logical end. The inner `Scaffold` also hosts the snackbar. Suite items use Folio's tertiary role when selected and `onSurfaceVariant` when unselected. `FolioWindowTokens` defines the 600dp rail width, 480dp rail height, 840dp standard-page maximum, and 600dp form maximum; `FolioPage` applies those limits to centered page content and fixed footers.

### Forms and validation

`MainActivity` and `WidgetConfigurationActivity` enable edge-to-edge and declare `adjustResize`. `FolioTheme` updates transparent system-bar icon styles from the selected Folio appearance, including when it overrides system dark mode, and disables navigation-bar contrast enforcement on API 29 and later. Asset, transaction, price-update, tag, location, loan-calculator, price-alert, and widget-configuration text entry each has one IME owner. The asset form applies IME padding before scrolling; `FormPage`, the loan-calculator page, and the price-alert page apply it around the page so scrollable fields and pinned actions resize together. The widget configuration root owns IME padding for its scrollable editor and pinned actions. The add-location `ModalBottomSheet` keeps Material's own inset contract and receives no extra IME padding.

Build common inputs with `FolioField` and `FolioSelector`. Use `FolioSegmentedSelector` for persistent, mutually exclusive options such as settings, currency, range, asset category/pricing/subtype, and widget preferences; use `FolioChoiceChips` for action suggestions such as alert percentage shortcuts. The asset form's subtype group scrolls horizontally and uses compact segments; its category group uses `optionContent` for the marker and label. [AssetForm in PortfolioApp.kt](../app/src/main/java/com/example/folio/presentation/PortfolioApp.kt) shows these variants. Put validation text in `supportingText` with `isError = true` when it belongs to a field; use `FolioStateMessage(kind = Error)` for page-level feedback. Disable the primary action until required or invalid inputs are resolved, as `PriceAlertEditor` does for its target and threshold.

Use a `FolioPage` footer with `FolioButtonRow` for actions that must stay visible while a longer form scrolls. Use explicit weights on buttons when equal widths are intended. `AssetForm`, `TransactionForm`, and `FormPage` in `PortfolioApp.kt` show the current shared field and selector adapters; `PriceAlertEditor` shows inline validation and a fixed footer.

### Primary, secondary, and destructive actions

Give a screen one clear primary action when the flow has a commit step. Use secondary actions for cancel, edit, pause, or navigation. Use `FolioDestructiveButton` only for the destructive confirmation. Confirm destructive actions with `FolioDialog(destructive = true)` before performing them, as `PriceAlertDetailScreen` does for deletion.

### Dialogs, sheets, and feedback

Use `FolioDialog` for confirmation and short, blocking decisions. Provide explicit localized confirm and dismiss labels. Set `working = true` while the operation is active and use `supportingError` for an error that belongs inside that dialog.

Use Material 3 `ModalBottomSheet` directly under `FolioTheme`; Folio has one production sheet, so a shared wrapper would only rename a one-off. The add-location sheet in [PortfolioApp.kt](../app/src/main/java/com/example/folio/presentation/PortfolioApp.kt) is the reference: it uses `FolioShapeTokens.large`, skips partial expansion, keeps Material's default drag handle and open/close motion, and closes from cancel, successful save, existing-location selection, swipe, or back dismissal. Its content scrolls above a 560dp maximum and uses `FolioSpacing`; content-size changes use `FolioMotion.MEDIUM_MILLIS`. Follow these defaults for a new sheet. Extract a Folio sheet component only if another flow repeats the same styling or state behavior.

Use `FolioStateMessage` for inline loading, empty, error, informational, and success feedback. Use `Success` after an operation completes, with explicit confirmation copy; it colors the message with `MaterialTheme.colorScheme.secondary`. `Info` remains for context or attention notices. `PortfolioApp` also owns a `SnackbarHostState` for global asynchronous errors with a retry action. Keep field errors near their field, page feedback near page content, and global retry feedback in the snackbar host.

| State | Current Folio pattern |
| --- | --- |
| Loading | `FolioStateMessage(kind = Loading)` with progress; widgets show their own loading/update text |
| Empty | `FolioStateMessage(kind = Empty)` with explanatory text and, where useful, a next action |
| Error | `FolioStateMessage(kind = Error)` or field `supportingText`; use a retry action when retry is available |
| Disabled | `enabled` on shared controls; explain missing prerequisites next to the action or field |
| Success | `FolioStateMessage(kind = Success)` uses `MaterialTheme.colorScheme.secondary` for message text. Use explicit confirmation copy; [PriceAlertsScreen.kt](../app/src/main/java/com/example/folio/presentation/alert/PriceAlertsScreen.kt) applies it to saved and deleted alerts. |

## Content and financial data

### Labels and feedback copy

User-facing labels and messages are Android string resources, read with `stringResource` in Compose or `Context.getString` in Glance. Keep new copy in `values/strings.xml` and `values-fa/strings.xml`; use plural resources for counts and format arguments for values. Existing controls use action labels such as Save, Cancel, Delete, Pause, and Resume, and dialogs have distinct confirm and dismiss labels. No separate app-wide voice or tone guide is encoded. See [English strings](../app/src/main/res/values/strings.xml), [Persian strings](../app/src/main/res/values-fa/strings.xml), and the alert flows in [PriceAlertsScreen.kt](../app/src/main/java/com/example/folio/presentation/alert/PriceAlertsScreen.kt).

### Financial formatting and signs

**Established default:** use the shared number primitives in [FinancialFormatters.kt](../app/src/main/java/com/example/folio/util/FinancialFormatters.kt) for displayed financial values. Resolve the locale from `LocalConfiguration.current` in Compose or from the localized Glance context, then pass it to the formatter. [AppLanguage.kt](../app/src/main/java/com/example/folio/presentation/AppLanguage.kt) applies the saved app language; [widgetLocalizedContext](../app/src/main/java/com/example/folio/presentation/widget/WidgetLayout.kt) applies it for live widgets. The formatter preserves that language's separators and grouping while forcing Latin digits through `withEnglishDigits()`.

- `financialNumberFormat` creates a grouped number formatter with 0–2 fraction digits and `RoundingMode.HALF_UP` by default. Pass explicit minimum/maximum fraction digits, `groupingUsed`, and rounding when the value's meaning requires another policy.
- `formatFinancialNumber` applies the same number rules when a formatted string is enough.
- `financialPercentFormat` is for ratio values: `0.125` renders as a localized 12.5%. For values already expressed in percentage points (such as `12.5`), format them with the number helper and append the percent sign; do not multiply by 100 again.
- Choose precision and compact units by value meaning, not by screen: keep the currency/unit visible, preserve provider precision, and use `RoundingMode.DOWN` only for the deliberate truncation policies below. Use `HALF_UP` for ordinary rounded display. Input parsing remains separate from display formatting.

| Domain | Current display policy and implementation |
| --- | --- |
| Portfolio amounts | The private `number` and `formattedNumber` wrappers in [PortfolioApp.kt](../app/src/main/java/com/example/folio/presentation/PortfolioApp.kt) call `formatFinancialNumber` with the active app locale. A null `number` displays localized `unavailable`. The wrappers keep units and percent signs in their existing layout-specific positions. |
| IRT portfolio totals | `compact` uses `B IRT` at 1 billion or above with up to 2 decimals and `M IRT` at 1 million or above with up to 1 decimal. Compact division deliberately truncates with `RoundingMode.DOWN`; smaller values show whole IRT. |
| USD portfolio totals | `compactUsd` uses `k`, `M`, or `B` at 1 thousand, 1 million, or 1 billion and rounds to 2 decimals with `HALF_UP`; `wholeUsd` rounds to 0 decimals with `HALF_UP`. These are dashboard display styles, not universal currency precision. |
| Portfolio and allocation percentages | `calculatePortfolioChange` in `PortfolioApp.kt` computes percentage points to 1 decimal with `HALF_UP`. `portfolioChangeBadgeText` includes `+` or `-` for nonzero changes and no sign for zero. Chart percentages are percentage points and render at most 1 decimal. |
| Loan calculator | [LoanCalculatorScreen.kt](../app/src/main/java/com/example/folio/presentation/LoanCalculatorScreen.kt) uses the active locale and Latin digits. Amounts group thousands and show whole units; rate inputs/outputs use `financialPercentFormat` with up to 2 decimals. Parsing, grouping transformation, and validation live in [LoanCalculator.kt](../app/src/main/java/com/example/folio/presentation/LoanCalculator.kt). |
| Price alerts | [AlertTargetParser.kt](../app/src/main/java/com/example/folio/presentation/alert/AlertTargetParser.kt) parses locale decimal separators without grouping or exponent notation. `formatAlertValue` uses the shared number primitive without grouping and shows meaningful fractional digits without adding rounded digits. [PriceAlertEditor.kt](../app/src/main/java/com/example/folio/presentation/alert/PriceAlertEditor.kt) formats ratio deltas with `financialPercentFormat` to at most 2 decimals and adds `+` to positive values. [PriceAlertNotifications.kt](../app/src/main/java/com/example/folio/data/alert/PriceAlertNotifications.kt) shows full decimal precision without grouping. |
| Formula values | `formatMarketFormulaValue` in [MarketFormulaPresentation.kt](../app/src/main/java/com/example/folio/presentation/widget/MarketFormulaPresentation.kt) uses the display locale, at most 8 significant digits, and `HALF_UP`; it switches to scientific notation below 0.000001 or at/above 1,000,000,000. Its significant-digit and notation rules are domain-specific. |
| Live market widget | `formatAssetPriceAmount` in [AssetPriceWidgetPresentation.kt](../app/src/main/java/com/example/folio/presentation/widget/AssetPriceWidgetPresentation.kt) preserves the provider's native currency and does not convert it. IRT keeps source scale; other currencies show at least 2 and at most 16 fractional digits. It truncates extra digits with `RoundingMode.DOWN`. Currency and separators follow the widget's localized context. `formatAssetPriceChange` in [AssetPriceWidget.kt](../app/src/main/java/com/example/folio/presentation/widget/AssetPriceWidget.kt) shows percentage points at exactly 2 decimals and prefixes a positive value with `+`. |
| Portfolio widget | `formatPortfolioWidgetTotal` and `formatPortfolioWidgetPercentage` in [WidgetLayout.kt](../app/src/main/java/com/example/folio/presentation/widget/WidgetLayout.kt) use the widget locale. Totals keep hidden (`••••`) and unavailable states distinct; IRT uses the same compact thresholds/truncation as the dashboard and USD shows up to 2 decimals. Allocation percentages show exactly 1 decimal. The total presentation also supplies the same text as its spoken description. |

`FolioFinancialValue` applies `isolateFinancialText` by default so financial notation keeps its order inside Persian RTL text. Set `isolateDirection = false` only when the value has already been isolated by its formatter. `FolioField` converts typed decimal digits to English digits; locale-specific separators remain the responsibility of the relevant parser. The [financial direction helper](../app/src/main/java/com/example/folio/presentation/design/FinancialTextDirection.kt), [English digit helpers](../app/src/main/java/com/example/folio/util/EnglishDigits.kt), and [financial formatting helpers](../app/src/main/java/com/example/folio/util/FinancialFormatters.kt) are shared support code.

### Gain, loss, charts, missing, and stale data

Use the sign plus `LocalFolioSemanticColors.current.gain` or `.loss` for financial direction. Use `.warning` for stale or attention state. Keep the number, label, or status text visible alongside that color.

`AllocationCakeChart` takes its ordered colors from `allocationSeries`, wraps only when there are more slices than colors, and repeats the same color in the legend. Its ring diameter and stroke width use `FolioChartTokens`. `PortfolioAllocationRow` uses the same ordered series in Glance. Keep allocation color identity stable within one chart and use the matching legend label. The chart and shared series are in [PortfolioApp.kt](../app/src/main/java/com/example/folio/presentation/PortfolioApp.kt) and [FolioTokens.kt](../app/src/main/java/com/example/folio/presentation/design/FolioTokens.kt).

Unavailable values use the localized `unavailable` resource in portfolio screens and widgets. The portfolio widget has a distinct masked-total state (`••••`). Market-watch rows expose refresh failure, unsupported quote, stale freshness, and cached quote age; stale/error status uses the warning role and the row accessibility description contains the instrument, state, price, and change. Alert flows explain waiting for a quote or a stale/source condition inline. See [AssetPriceWidget.kt](../app/src/main/java/com/example/folio/presentation/widget/AssetPriceWidget.kt), [WidgetLayout.kt](../app/src/main/java/com/example/folio/presentation/widget/WidgetLayout.kt), and [PriceAlertEditor.kt](../app/src/main/java/com/example/folio/presentation/alert/PriceAlertEditor.kt).

## Accessibility and adaptation

- Use `FolioIconAction`'s required description for icon-only actions. Give custom actionable rows a useful combined description when separate children do not communicate the whole action; `PriceAlertsScreen` and widget rows show this pattern.
- `FolioStateMessage` sets `LiveRegionMode.Polite`. Use it for dynamic state announcements rather than plain text that changes silently.
- Shared touch controls use `FolioMinimumTouchTarget` (48dp). Check any direct Material or custom clickable control that bypasses those components.
- Keep text in `sp` through Material typography roles and `FolioWidgetTokens.Type`. Preserve line limits and ellipsis only where the content remains understandable; test longer localized labels and financial values.
- Use `FolioFinancialValue`/`isolateFinancialText` for financial values in RTL layouts. The chart has a screen-specific semantics summary, previous/next accessibility actions, focus support, and arrow/Home/End key handling in `PortfolioApp.chartNavigation`.
- Use `KeyboardOptions` for the intended input type. No shared keyboard-focus traversal pattern is defined beyond the chart's explicit focus support.
- `FolioPage` wraps page actions with `FlowRow`, and several widget layouts branch on actual `LocalSize`. `FolioWindowLayoutPolicy` resolves usable window and fold geometry; `PortfolioApp` uses its result to select a bottom bar or start rail on top-level routes, hides the suite on child routes, and bounds the shell to a selected fold region. Edge-to-edge, system-bar, snackbar, and per-surface IME ownership are implemented. T7 preview cases are authored, but Gradle and preview rendering are blocked by unresolved dependencies/stale class output; runtime fold, system-bar contrast, and IME animation/focus behavior remain unverified.

The Compose color and token tests do not prove contrast for every foreground/background pair. Visually check text and controls in both appearance modes, confirm TalkBack labels and state announcements, and check touch bounds, large font scale, RTL, small widths, and keyboard overlap on device. For wide layouts, agree on the navigation and pane behavior before selecting a breakpoint.

## Widgets and Android resources

### Glance theme and tokens

Wrap every Glance surface with `FolioWidgetTheme`. Use `GlanceTheme.colors` for general Material roles and `LocalFolioWidgetSemanticColors.current` for domain roles. Both `PortfolioWidgetLayout` and `AssetPriceWidgetLayout` apply the stored `ThemePreferences` choice. Live widgets use `SizeMode.Exact` and read `LocalSize`; they render the chosen appearance and live data state at the launcher's current size. See [PortfolioWidget.kt](../app/src/main/java/com/example/folio/presentation/widget/PortfolioWidget.kt), [AssetPriceWidget.kt](../app/src/main/java/com/example/folio/presentation/widget/AssetPriceWidget.kt), and [WidgetLayout.kt](../app/src/main/java/com/example/folio/presentation/widget/WidgetLayout.kt) for provider and rendering behavior.

Widget-only styles are declared in `FolioWidgetTokens` in [FolioTokens.kt](../app/src/main/java/com/example/folio/presentation/design/FolioTokens.kt). These named values are exact; shared-spacing aliases resolve to the Compose token listed in parentheses.

| Group | Token | Value |
| --- | --- | --- |
| Spacing | `Spacing.contentHorizontal` | 8dp (`FolioSpacing.small`) |
| Spacing | `Spacing.compactContentVertical` | 4dp (`FolioSpacing.extraSmall`) |
| Spacing | `Spacing.tiny` | 2dp |
| Spacing | `Spacing.headerCompactTop` | 4dp |
| Spacing | `Spacing.headerExpandedTop` | 8dp |
| Spacing | `Spacing.headerBottom` | 10dp |
| Spacing | `Spacing.headerDividerGap` | 10dp |
| Spacing | `Spacing.marketRowBadgeGap` | 10dp |
| Spacing | `Spacing.stateHorizontal` | 6dp |
| Spacing | `Spacing.stateVertical` | 2dp |
| Spacing | `Spacing.changeChipCompactHorizontal` | 6dp |
| Spacing | `Spacing.changeChipExpandedHorizontal` | 8dp |
| Spacing | `Spacing.changeChipVertical` | 3dp |
| Spacing | `Spacing.allocationLabelGap` | 4dp |
| Spacing | `Spacing.allocationValueGap` | 4dp |
| Size | `Size.actionTarget` | 48dp (`FolioMinimumTouchTarget`) |
| Size | `Size.dashboardIcon` | 40dp |
| Size | `Size.actionButton` | 32dp |
| Size | `Size.actionIcon` | 18dp |
| Size | `Size.divider` | 1dp |
| Size | `Size.badgeCompact` | 30dp |
| Size | `Size.badgeExpanded` | 36dp |
| Size | `Size.allocationBarCompact` | 32dp |
| Size | `Size.allocationBarExpanded` | 72dp |
| Size | `Size.allocationBarHeight` | 5dp |
| Size | `Size.allocationRowCompact` | 14dp |
| Size | `Size.allocationRowExpanded` | 20dp |
| Size | `Size.allocationValueCompact` | 44dp |
| Size | `Size.allocationValueExpanded` | 58dp |
| Shape | `Shape.widgetCard` | 28dp |
| Shape | `Shape.marketWatchRow` | 18dp |
| Shape | `Shape.actionButton` | 12dp |
| Shape | `Shape.badgeCompact` | 10dp |
| Shape | `Shape.badgeExpanded` | 12dp |
| Shape | `Shape.stateChip` | 6dp |
| Shape | `Shape.changeChip` | 7dp |
| Shape | `Shape.allocationBar` | 3dp |

Use the exact `FolioWidgetTokens` group in the path: for example, `FolioWidgetTokens.Size.actionTarget`, `FolioWidgetTokens.Spacing.headerBottom`, and `FolioWidgetTokens.Shape.widgetCard`.

### Compact and expanded behavior

The breakpoints describe widget content behavior, so they remain next to each widget layout rather than being promoted to shared visual tokens.

| Widget | Current responsive behavior |
| --- | --- |
| `AssetPriceWidget` | Compact when width is below 320dp or height below 220dp. Header title is full at width 320dp or more, compact at 240dp or more, and omitted below 240dp. Row height and visible-row calculations use the actual widget height. |
| `PortfolioWidget` | Expanded when width is at least 280dp and height at least 244dp. The total label appears at width 224dp and height 186dp or above. Compact mode reduces the rows shown and type sizes. |

Both breakpoints are implemented in `AssetPriceWidgetLayout` and `PortfolioWidgetLayout`, respectively. Check both compact and expanded sizes for widget changes that touch shared layout, text, or actions. The provider minimum/maximum sizes and cell targets are in [widget_dimensions.xml](../app/src/main/res/values/widget_dimensions.xml); provider metadata is in [asset_price_widget_info.xml](../app/src/main/res/xml/asset_price_widget_info.xml) and [portfolio_widget_info.xml](../app/src/main/res/xml/portfolio_widget_info.xml).

### Picker previews and XML themes

The light palette resource file is [values/colors.xml](../app/src/main/res/values/colors.xml); the night palette is [values-night/colors.xml](../app/src/main/res/values-night/colors.xml). Keep their shared names and values aligned with `FolioLightColorScheme`, `FolioDarkColorScheme`, and the semantic colors when a shared role used by XML changes.

The XML roles are `folio_system_background`, `folio_system_foreground`, `folio_primary`, `folio_primary_variant`, `folio_on_primary`, `folio_primary_container`, `folio_on_primary_container`, `folio_secondary`, `folio_on_secondary`, `folio_secondary_container`, `folio_on_secondary_container`, `folio_tertiary_container`, `folio_on_tertiary_container`, `folio_surface`, `folio_surface_variant`, `folio_on_surface`, `folio_on_surface_variant`, `folio_border`, `folio_gain`, `folio_gain_container`, `folio_loss`, `folio_loss_container`, `folio_warning`, `folio_warning_container`, `folio_disabled`, and `folio_allocation_1` through `folio_allocation_8`. `Theme.Folio` uses these resources for the Android Material Components theme and system bars.

The widget providers point `android:previewLayout` and `android:previewImage` at static resources: [widget_asset_price_preview.xml](../app/src/main/res/layout/widget_asset_price_preview.xml), [widget_portfolio_preview.xml](../app/src/main/res/layout/widget_portfolio_preview.xml), [widget_asset_price_preview drawable](../app/src/main/res/drawable/widget_asset_price_preview.xml), and [widget_portfolio_preview drawable](../app/src/main/res/drawable/widget_portfolio_preview.xml). Both XML layouts use `@dimen/widget_content_horizontal` and `@dimen/widget_compact_content_vertical`, aligned with `FolioWidgetTokens.Spacing.contentHorizontal` and `compactContentVertical`. Keep their palette and icon tints on qualified XML color resources, including `@color/folio_on_surface_variant` for the market preview's configure icon; live `MarketWatchActionButton` uses `GlanceTheme.colors.onSurfaceVariant`. Preview-only row dimensions and sample content describe the static picker illustration; do not use them as live widget tokens. Fixed brand artwork in the vector previews may retain its artwork colors.

A picker image/layout is a static sample. It does not run the widget's loading, stale, failed, hidden-value, or saved appearance logic. Verify live widget rendering separately in a launcher or device preview, including the app's selected appearance and the compact/expanded layouts.

## Building a new feature

- [ ] Pick the closest production flow to extend: dashboard pages in `PortfolioApp.kt`, alert list/editor in `PriceAlertsScreen.kt` and `PriceAlertEditor.kt`, or widget setup in `WidgetConfigurationScreen.kt`.
- [ ] Build under `FolioTheme`; use `FolioPage`, `FolioTopBar`, `FolioCard`, and the matching action/input/state components before writing a local equivalent.
- [ ] Use `MaterialTheme` roles, `LocalFolioSemanticColors`, and the named spacing, icon, shape, elevation, and touch tokens. Do not add palette literals to UI code.
- [ ] Cover loading, empty, error, disabled, success, and destructive-confirmation paths that the feature can reach. Use localized strings and keep labels/actions explicit.
- [ ] Format numeric values with [FinancialFormatters.kt](../app/src/main/java/com/example/folio/util/FinancialFormatters.kt), passing the screen/widget locale; choose precision, grouping, units, and signs for the value's meaning. Keep input parsing and missing/stale states in their domain flows.
- [ ] Add semantics and descriptions for icon-only or custom clickable controls; verify field errors, announcements, keyboard behavior, RTL, and larger fonts.
- [ ] Check light and dark appearance. For screen layouts, check a narrow width and the largest supported text scale; for widgets, check compact and expanded live sizes and the static picker preview separately.
- [ ] If a role or reusable pattern is genuinely missing, add a named shared token/component and document its purpose in `FolioTokens.kt`, `FolioComponents.kt`, or this guide as appropriate. Keep Kotlin, widget, XML light, and XML night roles aligned.
- [ ] Use available previews and tests as supporting checks. Current coverage includes four loan-calculator previews, `FolioTokensTest`, `FolioNavigationTest`, `FinancialTextDirectionTest`, and widget presentation tests. Those tests are unit coverage; no Compose UI-test fixture is present today.

## Observed exceptions and open decisions

This section records any remaining exceptions and open decisions.

- **In progress — wide-screen and insets behavior:** T2 adds the window/fold resolver and boundary cases; test execution remains pending because dependency resolution is unavailable. T3 integrates explicit bar/rail selection and child-route visibility while retaining the existing navigation host. T4 applies the standard and form width limits through the shared page primitive and aligns fixed actions. T5–T6 add edge-to-edge activity setup, shell/system-bar ownership, IME owners, and synthetic inset previews. T7 added the requested preview cases and attempted the host checks, but remains open: Gradle could not fetch WindowManager through the configured proxy, the shell preview could not compile NavigationSuite references, and the form preview used stale FolioWindowTokens output. T8 records those limits here and in the task checklist. No device runtime verification was performed.

### Audit evidence

The guide was checked against [FolioTokensTest.kt](../app/src/test/java/com/example/folio/presentation/design/FolioTokensTest.kt), [FolioNavigationTest.kt](../app/src/test/java/com/example/folio/presentation/FolioNavigationTest.kt), [FinancialTextDirectionTest.kt](../app/src/test/java/com/example/folio/presentation/design/FinancialTextDirectionTest.kt), [AssetPriceWidgetPresentationTest.kt](../app/src/test/java/com/example/folio/presentation/widget/AssetPriceWidgetPresentationTest.kt), and [PortfolioWidgetPresentationTest.kt](../app/src/test/java/com/example/folio/presentation/widget/PortfolioWidgetPresentationTest.kt). Compose previews in [PortfolioApp.kt](../app/src/main/java/com/example/folio/presentation/PortfolioApp.kt) cover compact 360×800 light/dark, medium 700×900 rail light/dark, wide 1024×768 rail light/dark and Persian RTL, compact-height 800×400 bottom navigation light/dark, child routes, simulated cutout/system-bar with snackbar, and a selected fold region. [FolioComponents.kt](../app/src/main/java/com/example/folio/presentation/design/FolioComponents.kt) has 1024×768 form-width light/dark and Persian, 360×800 Persian and synthetic IME hidden/visible light/dark, plus 700×900 synthetic IME hidden/visible light/dark previews with a fixed footer. T7 attempted Gradle sync/build and representative shell/form renders: sync succeeded, but build dependency resolution still failed through the configured local proxy; shell compilation reported unresolved NavigationSuite symbols, and form rendering raised a stale `FolioWindowTokens$Content` class error. Therefore no requested preview was visually verified and no tests ran. [LoanCalculatorScreen.kt](../app/src/main/java/com/example/folio/presentation/LoanCalculatorScreen.kt) also has English light/dark and Persian light/dark previews; its external inflation section is in the loading state in preview. Live folding callbacks, platform system-bar contrast, and actual IME animation and focus behavior remain runtime verification gaps.
