# Folio wide-window navigation and insets specification

[Design system](../../design-system.md) · [Implementation plan](../plans/2026-12-08-wide-window-insets.md) · [Task checklist](../plans/2026-12-08-wide-window-insets-tasks.md)

## Scope

Adapt the main Compose app shell to the current window on phones, tablets, foldables, and in split screen. Keep a single visible destination, the existing Navigation Compose graph, and Folio's top bars and page components. Two-pane product layouts and Glance widget layouts are outside this phase. Audit the separate widget configuration activity for edge-to-edge and keyboard safety because it also hosts Compose text entry.

## Window policy

Use one shared policy fed by live app-window bounds in dp and the current folding feature, when available. Resolve the usable region against system bars, cutouts, and any separating or fully occluding fold. Ignore transient IME insets when choosing the navigation layout. For a separating feature, keep controls and destination content together in the largest safe contiguous region. Break equal-area ties toward logical start for a vertical split and toward the top for a horizontal split. A nonseparating, nonoccluding crease leaves the full safe region available.

| Usable region | Top-level navigation |
| --- | --- |
| Width below 600 dp or height below 480 dp | Bottom bar |
| Width from 600 dp up to 840 dp, height at least 480 dp | Start rail |
| Width at least 840 dp, height at least 480 dp | Start rail |

These are proposed Folio thresholds evaluated against usable bounds. Wide layouts keep one scroll owner per destination and center a bounded content column within the available pane. Start with a proposed 840 dp maximum for standard pages and 600 dp for form content, measured including page gutters. Place these values in named Folio layout tokens and align fixed footers with the same content width. Compact pages retain their current full available width and spacing.

## Navigation and state

- Show the same four localized labels, icons, order, and selected semantics on the bar and rail. Preserve existing route callbacks and placement at logical start in RTL.
- Show primary navigation only on Dashboard, Assets, History, and More. Child destinations keep the contextual title and existing back action, including price-alert draft cancellation.
- A resize, rotation, fold, or unfold preserves the active route, selection, back stack, current scroll position, and in-progress editor and sheet state. Preserve the existing alert notification and widget entry routes.
- Use FolioTheme, existing components, shared spacing and touch targets, and the same navigation color roles in light and dark.

## Insets and keyboard

- The shell defines ownership for every edge. Apply and consume Scaffold padding where it positions route content. The custom branded top bar accounts for top safe drawing and side cutouts. Material bars, rails, and modal sheets use their own inset contracts. Any safe bounds already used to physically place the shell within a fold region count as consumed.
- Keep critical content away from system bars and cutouts while allowing surfaces to draw edge to edge. Use logical start/end padding. Place snackbars, footer actions, and the final scrollable content where they remain visible and reachable.
- Use a single IME owner for each keyboard-bearing route or overlay. For forms using a fixed footer, resize the outer content container so the footer stays above the keyboard and fields can scroll into view. Preserve keyboard-free bottom spacing and keep navigation presentation stable as the IME opens and closes.
- Keep status and navigation icons legible in both Folio appearances, including when the app appearance overrides the system theme.

## Acceptance evidence

Use JVM tests for window boundaries, synthetic fold geometry, and route visibility. Build and lint the app, then render the shell and representative forms in Android Studio preview or compatible host-side screenshot tooling. Cover light and dark, compact and wide, compact-height landscape, RTL, and simulated cutout, hinge, and IME padding. Record which properties each check covers. Real folding callbacks, platform system-bar contrast, and actual IME animation and focus behavior remain runtime evidence gaps when verification is host-only. No emulator check is required.
