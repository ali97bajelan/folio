# Folio wide-window navigation and insets implementation plan

[Specification](../specs/2026-12-08-wide-window-insets-design.md) · [Task checklist](2026-12-08-wide-window-insets-tasks.md)

## 1. Capture the baseline

Trace the current shell in [PortfolioApp.kt](../../../app/src/main/java/com/example/folio/presentation/PortfolioApp.kt) and page and bar primitives in [FolioComponents.kt](../../../app/src/main/java/com/example/folio/presentation/design/FolioComponents.kt). Inventory the branded top bar, child top bar, navigation bar, snackbar, lists, asset and transaction editors, price alert editor, add-location sheet, and widget configuration form. Record current inset ownership and any state held with plain remember. Extend the existing FolioNavigationTest coverage around top-level route classification. Confirm the baseline with the local Gradle checks.

## 2. Add a shared window policy

Read app-window dimensions and fold information at the activity shell using compatible stable AndroidX APIs. Convert window metrics and folding feature bounds to a common window coordinate system before intersecting them with system safe bounds. Resolve regions and select a navigation presentation in pure Kotlin using named thresholds. Keep the platform collection, policy, and layout distinct so boundary and hinge cases can be tested locally. Use live updates and a full-window fallback until fold information is available.

## 3. Adapt the shell and pages

Use a compatible Material 3 NavigationSuiteScaffold with an explicit bar or rail selection and route-driven visibility. Keep the existing Scaffold for contextual chrome, snackbar hosting, and content padding inside the suite. Map route items once and preserve the existing NavController, NavHost, and callbacks. Keep the host in one composition position across layout changes and retain existing saveable state and ViewModels. Make any additional state saveable at its natural owner if the audit identifies a gap.

Use the selected fold region where applicable. Add named content width tokens and apply width constraints through FolioPage or the existing adapters, keeping one scroll owner and the footer outside the scroll container. Keep theme roles, spacing, RTL placement, and selected semantics consistent with compact navigation. Select dependencies against the existing Gradle catalog and verify build compatibility before integrating. The current Navigation Compose graph can drive the shell without a Navigation 3 migration.

## 4. Establish inset ownership

Audit MainActivity and WidgetConfigurationActivity for edge-to-edge setup, keyboard resize, and system bar appearance. Declare adjustResize for activities hosting text entry where missing. Document which layer owns each edge, including the case where a hinge region already excludes that edge. Handle top and side safety at the custom branded top bar, configure the Material navigation components and inner Scaffold to account only for their own edges, and apply and consume inner padding at route content. Check snackbar and bottom actions when navigation is hidden or appears at the side.

Give each keyboard-sensitive form or modal one IME owner outside its scrollable content. Check price alerts explicitly because their footer is pinned. Keep scrolling and focus behavior local to the destination and preserve the add-location sheet's modal inset contract. Audit any separate widget configuration overrides as part of this step.

## 5. Verify and document

Run `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug`. Render previews under FolioTheme with injectable window and inset inputs. Review compact and rail layouts in light and dark, with samples for a child route, fixed footer, synthetic cutout and IME, and Persian RTL. Reuse an existing compatible screenshot harness if available or use Android Studio's Compose preview renderer. Use host-side screenshots to assess layout; record any remaining runtime-only coverage explicitly.

Update the design system navigation and insets sections after implementation. Describe the thresholds, route rules, width tokens, edge ownership, and verification limits. Leave the issue open until the implementation meets the specification and the host-side checks pass.
