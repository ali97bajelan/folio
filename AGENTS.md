# Folio agent instructions

## Checkout

- Always develop on the current checkout unless the user instructs otherwise.

## Use the Folio design system

- Read [the Folio design system](docs/design-system.md) before creating or changing a screen, component, widget, or widget picker preview.
- For Compose, build under `FolioTheme`. Look for an existing component in `app/src/main/java/com/example/folio/presentation/design/FolioComponents.kt` before creating one. Use `MaterialTheme` for color, typography, and shapes, and `LocalFolioSemanticColors` for domain roles such as gain, loss, and warning.
- Use the shared spacing, icon, shape, elevation, motion, and touch-target tokens in `app/src/main/java/com/example/folio/presentation/design/FolioTokens.kt`. Extend an existing shared component or add a named token when a design need is missing. Document any new shared role in `docs/design-system.md`.
- For Glance widgets, use `FolioWidgetTheme`, `LocalFolioWidgetSemanticColors`, and `FolioWidgetTokens`. Keep `app/src/main/res/values/colors.xml` and `app/src/main/res/values-night/colors.xml` in sync when shared color roles used by XML or picker previews change.
- Check the affected UI in light and dark appearance. For widgets, also check compact and expanded layouts when the change affects both.

## Generate a commit message after file changes

- After every task that changes repository files, review the resulting changes and include a ready-to-copy commit message in the final handoff. Cover the task's changes, including related edits across multiple files, and leave unrelated working-tree changes out of the message.
- Use Conventional Commits with `type(scope): summary`. Omit the scope when no single area fits. Choose a type that matches the work, such as `feat`, `fix`, `refactor`, `docs`, `test`, `build`, or `chore`.
- Write a short subject in the imperative mood and omit the trailing period. Add a body when the reason for the change or its impact needs explanation.
- Example: `fix(widget): align market watch colors with Folio tokens`
- Stage or commit changes only when the user asks.
