# Improvement runs

Index of improvement-pipeline Phase 1 artifacts. Each entry is a triage / audit / delta report produced at the start of an improvement run via the `kmp-improvement-pipeline` skill.

**Three kinds of improvements:**
- **BUG-NNN** — bugfix triage reports (Bugfix / Hotfix tracks)
- **DSM-NNN** — design-system migration code-delta inventories (DS Migration track)
- **UPG-NNN** — feature upgrade delta + regression risk lists (Upgrade track)

The numbering is monotonically increasing per kind. Check this index before starting a new run to pick the next available number.

## Active improvements

| ID | Kind | Title | Track | Status | Phase 1 doc |
|---|---|---|---|---|---|
| BUG-W45-home | BUG | Home dashboard fix-loop-1 — QuickActionsRow unverified, top-bar inset, offline banner color (3 bugs) | Bugfix (standard) | Phase 1 complete | `docs/improvements/BUG-W45-home-visual-fixes.md` |
| BUG-002 | BUG | SSE reconnect loops forever with stale 403 — token never refreshed | Bugfix (standard) | Phase 1 complete | `docs/improvements/BUG-002-sse-401-403-no-token-refresh.md` |
| DSM-002 | DSM | Auth light-mode migration (rewire AuthTheme + 5 auth screens + onboarding illustrations off auth-palette constants) | DS Migration | Phase 0 | _(pending Phase 1)_ |

## Recently closed

| ID | Kind | Title | Closed | Notes |
|---|---|---|---|---|
| DSM-001 | DSM | Light-theme code application (non-auth scope: WCAG overrides + DS tokens) | 2026-04-11 | Acceptance PASS 6/6, but scope was incomplete — auth flow was excluded as SPECIAL_CASE and reopened as DSM-002 after runtime test on Android revealed auth renders dark in light mode. Pipeline lesson: static analysis missed that the Figma light-theme cache includes a light-mode auth page (`309:2`). |
| BUG-001 | BUG | Root session gate uses koinInject inside composable instead of hoisted MainViewModel | 2026-04-11 | Closed pre-DSM work |

## Conventions

- **Filename format:** `<KIND>-<NNN>-<kebab-slug>.md` (e.g., `BUG-001-login-crash-empty-email.md`, `DSM-001-light-theme-code-application.md`, `UPG-001-auth-2fa-addition.md`)
- **Frontmatter is required** — see `.claude/skills/kmp-improvement-pipeline/triage-protocol.md` (for BUG) and `.claude/skills/kmp-improvement-pipeline/examples/phase-dispatches.md` § Upgrade Phase 1 (for UPG). DSM deltas follow a lighter format, also documented in the phase dispatches file.
- **`resolves:` frontmatter field** — when an improvement closes one or more `DEV-NNN` deviations, list them here. The deviation-resolution workflow in `.claude/skills/kmp-improvement-pipeline/deviation-resolution.md` uses this field to trace closure.
- **Never delete a closed entry.** Closed improvements move from "Active" to "Recently closed" above; the file on disk stays. Historical traceability matters more than table brevity.

## Not tracked here

- **Trivial fixes** (typos, version bumps, log-level tweaks) — these don't run the pipeline and don't get an entry.
- **Net-new features** — those run through `kmp-feature-pipeline` and produce entries in `docs/acceptance-criteria/` instead.
- **Deviations themselves** — those live in `docs/deviations/`. Improvements REFERENCE deviation IDs in their `resolves:` frontmatter; they don't duplicate the deviation content.

## Related files

- `.claude/skills/kmp-improvement-pipeline/SKILL.md` — the pipeline that produces these documents
- `docs/deviations/README.md` — the deferral index that improvements draw down
- `docs/acceptance-criteria/` — existing feature AC baselines that Upgrade track must preserve
- `docs/reviews/` — where code review and acceptance reports for improvement runs land
