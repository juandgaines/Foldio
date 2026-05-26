# Presentation-Dev Agent Memory

- [Wave 2 Review Patterns](wave2_review_patterns.md) — Recurring UI / ViewModel / DS-component review findings from the Wave 2 retrofit: onStart pattern, LaunchedEffect for nav side effects, pure update {} lambdas, no state-snapshot while-loops, strings everywhere, semantic colors, DS component hygiene
- [Screenshot chip-row golden churn](feedback_screenshot_chip_row_golden_churn.md) — Adding a chip/shared-row re-renders ALL of a screen's goldens; re-record them all. Plus: composeApp has no JVM unit-test task; iOS test link blocked by Clibsodium — compile is the bar.
- [K/Native backtick paren test names](feedback_knative_backtick_paren_test_names.md) — commonTest fun names must not contain `()` — Kotlin/Native iOS test compile rejects parens even though Android/JVM tolerates them.
- [Durable feed = pure projection](feedback_durable_feed_pure_projection.md) — When a feed is sourced from a durable observeX() snapshot (ADR-017): aggregator becomes a pure setActivity(list) projection, NO optimistic removal, Clear must DELETE the durable record, keep the snackbar path separate. Pill "done count" has no basis.
