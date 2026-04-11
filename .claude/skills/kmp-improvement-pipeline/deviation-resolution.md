# Deviation resolution

How to close a `DEV-NNN` entry during an improvement run, and how the post-merge record keeps the traceability chain intact.

**Why this file exists:** `docs/deviations/wave-1-auth-deviations.md` is the single source of truth for known gaps between shipped code and spec. Hard rule 9 says improvement work must **shrink** that file, not grow it. But shrinking it correctly is a protocol, not a free-form edit — the record has to survive future readers asking "who closed this and when?"

## The resolution contract

Every `DEV-NNN` closure passes through three checkpoints:

1. **Phase 1 declares intent** — the improvement's Phase 1 artifact (`UPG-<NNN>-<slug>.md` or `BUG-<NNN>-<slug>.md`) has a `resolves:` frontmatter line listing the deviation IDs it closes.
2. **Phase 7 verifies evidence** — the acceptance report cites the file:line where the previously-deferred AC is now satisfied, and explicitly references the deviation ID.
3. **Post-merge, the team lead edits the deviations doc** — the resolved entry moves from the "Active" section to a new "Resolved" section at the bottom. The entry is **never deleted**; it becomes a historical record.

Skipping any step breaks the chain. If Phase 1 doesn't declare `resolves:`, Phase 7 won't know to verify it. If Phase 7 doesn't cite evidence, the post-merge edit has no source to reference. If the post-merge edit is skipped, future readers see the deviation as still active and may re-do the work.

## Step 1 — Phase 1 declares resolution intent

The `spec-analyzer` (Bugfix or Upgrade track) or `designer` (DSM track, rare) writes the frontmatter:

```markdown
---
id: UPG-003
slug: validation-error-parsing
severity: Medium
resolves: DEV-001, DEV-002
related_deviations: DEV-003
reported_by: wave-2 planning
reported_at: 2026-04-11
---
```

`resolves:` is a comma-separated list of deviation IDs the improvement intends to close. `related_deviations:` is a separate list of adjacent entries that might be affected but are NOT being closed by this run.

**What happens if Phase 1 doesn't declare `resolves:`?** The improvement still runs, but Phase 7 won't verify deviation resolution — so when the deviation appears unresolved in the doc post-merge, nobody knows the work was done. Always declare when closing.

## Step 2 — Phase 3 writes the fix

The dev agent implementing the fix MUST also update any tests that were previously marked as failing due to the deferral. Rule 11 (existing tests are locked) has an explicit exception for deviation resolution: **if a test was failing or `@Ignore`'d because of a documented `DEV-NNN`, the improvement may update it as part of the closure**, and the change must be in the same commit as the code change.

Example: if DEV-001 was the reason a `RegisterViewModelTest.login with server validation error shows field-level errors` was `@Ignore("blocked by DEV-001")`, the dev agent un-ignores it in the same commit that adds `ApiErrorDto` parsing.

## Step 3 — Phase 7 verifies resolution

The `acceptance-verifier` adds a dedicated "Deviation Resolution" section to its report when the Phase 1 artifact had a `resolves:` line:

```markdown
## Deviation Resolution

### DEV-001 — Server VALIDATION_ERROR details not parsed
**Status:** RESOLVED
**Previously deferred ACs:** AC-001-010, AC-001-039
**Resolution summary:** `ApiErrorDto(code, message, details)` now parsed in `HttpClientExt.kt:87`. `RegisterViewModel.kt:148` branches on `VALIDATION_ERROR` code and maps `details` to per-field errors on `FoldioTextField.helperText`. `ResetPasswordViewModel.kt:92` distinguishes `INVALID_RESET_TOKEN` from `VALIDATION_ERROR`.

**Previously-failing ACs now PASS:**
| AC | Before | After | Evidence |
|---|---|---|---|
| AC-001-010 | FAIL (generic snackbar) | PASS (per-field errors rendered) | `RegisterViewModel.kt:148-165` + `RegisterViewModelTest.kt:234` |
| AC-001-039 | FAIL (token error not distinguished) | PASS (INVALID_RESET_TOKEN branch renders specific message) | `ResetPasswordViewModel.kt:92-108` + `ResetPasswordViewModelTest.kt:156` |

**Remaining deferred ACs:** none — DEV-001 is fully closed.
```

If the acceptance-verifier finds that the fix does NOT actually resolve the deviation (e.g., Phase 1 said `resolves: DEV-001` but the code only addresses half of it), the report marks status as **PARTIALLY RESOLVED** and lists which sub-items are still open. This blocks the merge — Phase 7 cannot close an improvement that falsely claims to resolve a deviation.

## Step 4 — Post-merge, the team lead edits `docs/deviations/`

After the improvement's PR merges to `main`, the team lead edits `docs/deviations/wave-1-auth-deviations.md`:

1. **Move the resolved entry to the bottom** of the file under a new top-level section:
   ```markdown
   ---

   # Resolved deviations (historical)

   Kept for traceability. Do not delete — future readers may need to understand how the codebase evolved.
   ```

2. **Append a resolution block to the entry itself**, keeping the original content intact:
   ```markdown
   ## DEV-001 — Server `VALIDATION_ERROR` details not parsed

   **Affected ACs:** AC-001-010, AC-001-039
   **Raised by:** Wave 1 acceptance verification (FAIL 4)
   **Severity:** Low (in practice)

   <... original content unchanged ...>

   ---

   ### ✅ RESOLVED

   - **Resolved by:** UPG-003 (`feature/auth-upgrade-validation-error-parsing`)
   - **Merged:** 2026-MM-DD in commit `<sha>`
   - **Resolution summary:** `ApiErrorDto(code, message, details)` now parsed in `HttpClientExt.kt`. `DataError.Remote` converted from enum to sealed class. `RegisterViewModel` and `ResetPasswordViewModel` branch on error code. Test coverage: `RegisterViewModelTest`, `ResetPasswordViewModelTest`.
   - **Evidence:** `docs/reviews/upg-003-validation-error-parsing-acceptance.md` § Deviation Resolution
   - **Affected ACs now PASS:** AC-001-010, AC-001-039
   ```

3. **Update `docs/deviations/README.md`** to remove the resolved entry from the "Active Deviations" table and append a "Recently Resolved" row for discoverability.

**Never delete the entry.** The resolution block preserves the proper-fix plan that the original deferral documented, which is valuable context even after closure — it shows future readers why the simpler fix wasn't chosen at the time.

## Worked example: DEV-001

DEV-001 (`docs/deviations/wave-1-auth-deviations.md` lines 63-88) is the canonical worked example. It's Medium-impact, blocks AC-001-010 and AC-001-039, and has a concrete proper-fix plan already documented (parse `ApiErrorDto`, convert `DataError.Remote` to sealed class, branch ViewModels on error code).

### Expected pipeline run for resolving DEV-001

1. **Phase 0** — team lead creates `feature/auth-upgrade-validation-error-parsing`, announces: "Running **Upgrade** track for UPG-003 — resolves DEV-001. Compression: Phase 2 skipped (backend-only, no UI surface change)."
2. **Phase 1** — `spec-analyzer` produces `docs/improvements/UPG-003-validation-error-parsing.md` with `resolves: DEV-001` frontmatter, plus:
   - **New ACs:** `UPG-003-001` (parse `ApiErrorDto`), `UPG-003-002` (branch on error code in RegisterVM), `UPG-003-003` (branch in ResetPasswordVM)
   - **Regression risk list:** every existing auth AC (because `DataError.Remote` enum → sealed class is a data-layer refactor that ripples into every Result consumer)
   - **Agent scope:** `shared-dev` (data layer) + `presentation-dev` (ViewModels + test un-ignoring)
3. **Phase 2** — skipped (backend upgrade, no UI surface)
4. **Phase 3** — `TeamCreate` + `shared-dev-code` + `presentation-dev-code` dispatched in parallel. `shared-dev` changes `DataError.Remote` to sealed class, adds `ApiErrorDto`, updates `HttpClientExt.responseToResult`. `presentation-dev` updates `RegisterViewModel` and `ResetPasswordViewModel` branches and un-ignores the previously-blocked tests.
5. **Phase 4** — build green.
6. **Phase 5** — both test agents verify new ACs + run existing suite. Un-ignored tests now pass.
7. **Phase 6** — `code-reviewer` solo (no designer peer — backend-only). Checks the sealed class migration for completeness, the error-code branching for correctness, the test un-ignoring for rule-11 compliance (allowed because DEV-001 is cited).
8. **Phase 7** — `acceptance-verifier` produces report with Deviation Resolution section citing DEV-001 → RESOLVED, AC-001-010 and AC-001-039 now PASS.
9. **Post-merge** — team lead edits `docs/deviations/wave-1-auth-deviations.md` per Step 4 above. DEV-001 moves to the Resolved section with the resolution block appended. `docs/deviations/README.md` is updated.

The Wave-2 plan can now reference AC-001-010 and AC-001-039 as live acceptance criteria again, and the `DataError.Remote` sealed class unlocks future work (DEV-002 `TOKEN_REUSE_DETECTED` branching, which depended on the same parsing infrastructure).

## What if the fix only partially resolves a deviation?

If an improvement addresses some but not all of a `DEV-NNN`'s scope, the resolution is **partial**. Two valid outcomes:

- **Split the deviation.** The team lead edits the original `DEV-NNN` to narrow its scope to the remaining work, and updates the `resolves:` metadata accordingly. The closed portion is documented in the improvement's acceptance report, but the deviation stays Active with a reduced scope.
- **Reject the partial resolution.** If the deviation is an atomic concern that doesn't split cleanly, the improvement should address the whole thing or none of it. Escalate to the user — usually the right move is to expand the improvement's scope in Phase 3 rather than leave a half-closed deviation.

**Never mark a deviation RESOLVED if only half the problem is fixed.** The traceability chain depends on RESOLVED meaning the concern is fully addressed.
