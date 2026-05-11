# Wave 1 — Auth Spec Deviations

> **Note (2026-05-11):** Partially superseded by R2 ZK retrofit (see `docs/implementation-plan/replan-2026-05-07.md`). Obsolete entries removed:
>
> - **DEV-001** (`VALIDATION_ERROR` details not parsed) — the ZK endpoints don't surface this scenario the same way; the reset-password flow it described no longer exists.
> - **DEV-002** (`TOKEN_REUSE_DETECTED` not distinguished from generic 401) — refresh-token semantics changed under ZK; revisit only if reintroduced.
> - **DEV-004** (Forgot Password 24dp vs Figma 48dp padding) — flow replaced by in-app password-change + deep-link confirm. Moot.
>
> Remaining entries (DEV-003, DEV-005, DEV-006, DEV-007) are still valid tech debt.

Known gaps between Wave 1's auth implementation and `docs/acceptance-criteria/AC-001-auth-sessions.md`, along with the reasoning for deferring a full fix. Tracked here so later waves can pick them up.

---

## DEV-003 — `FoldioTextField` height ~8dp above Figma spec

**Affected deltas:** LOGIN-FIELD-1 (partial)
**Raised by:** designer-phase6 re-audit (2026-04-10)
**Severity:** Low (visual)

Material3's `TextField` composable enforces a ~56dp minimum content height via its internal content padding. Figma specifies 48dp. The rewritten `FoldioTextField` matches every other aspect (filled dark-charcoal background, 1dp border in 3 states, 12dp corner radius, external uppercase label, below-field error helper with 13dp icon). Only the outer height drifts.

**Proper fix:** replace the Material3 `TextField` base with `BasicTextField` + a custom `decorationBox` so we fully control the padding. The Compose Multiplatform 1.10.3 `BasicTextField(value, onValueChange, ...)` overload has a minor KMP quirk around the `TextFieldState` vs `value/onValueChange` API that blocked the original pass. Revisit when the rewrite is scoped as a separate DS task.

---

## DEV-005 — Offline indicator not using `FoldioInlineErrorBanner`

**Affected deltas:** LOGIN-OFFLINE-1 (nice-to-have)
**Raised by:** designer pixel delta (original), re-audit confirms unfixed
**Severity:** Nice-to-have (not a spec requirement)

The offline state on Login/Register currently renders a bare red `Text` above the CTA. A cleaner pass would promote this to the new `FoldioInlineErrorBanner` component for visual consistency with credential errors. Not a blocker — the current state is functional and communicates the constraint.

---

## DEV-006 — `passwordRules` derived at `RegisterState` field default

**Affected code:** `RegisterState.kt:28`
**Raised by:** code-reviewer-phase6 (WARN-001)
**Severity:** Soft warning (stylistic)

`passwordRules: List<PasswordRuleResult> = AuthValidator.evaluatePasswordRules("")` calls a domain function as the default value of a data class field. It's harmless in practice (`evaluatePasswordRules` is a pure function, no side effects, just allocates a 5-element list), but it's an unusual pattern — most data classes use `emptyList()` or a compile-time constant as the default and compute derived state in the ViewModel.

**Keep or refactor?** Keep for now. The alternative (explicit initialization in the ViewModel's `init` block) adds two lines without materially improving the code. Flag as tech debt to revisit if data-class defaults ever become a lint rule.

---

## DEV-007 — `FoldioPasswordRulesChecklist` imports auth domain types

**Affected code:** `core/designsystem/components/FoldioPasswordRulesChecklist.kt`
**Raised by:** code-reviewer-phase6 (NOTE-001)
**Severity:** Soft warning (layering)

The new DS component imports `PasswordRule` and `PasswordRuleResult` from `auth.domain`. This is a layer-direction violation in principle: design system should not depend on feature domain. In practice it's acceptable because (a) auth is the only consumer of this component today, (b) password rules are a generic "list of labeled boolean results" concept that will probably be factored into a shared `RuleResult<Label>` type in DS when a second consumer appears.

**Keep or refactor?** Keep. If a second feature ever needs a rules-checklist pattern (e.g., a file-share permissions grid), promote `PasswordRuleResult` → `DsRuleResult<Label>` into `core/designsystem/model/` and have auth map its domain type at the call site.

---

## Related deferrals (from spec-analyzer GAPs)

- **GAP-002 — AC-001-055 (Offline logout behavior):** Product decision required (optimistic local clear vs. conservative wait-for-server). Current implementation always clears locally even if the server logout call fails (`AuthRepositoryImpl.logout()`), which matches the "user intent wins" interpretation and is the safer default.
- **GAP-003 — DUR-002 (Crash-safety of token write):** Engineering decision on atomicity requirement not yet made.
