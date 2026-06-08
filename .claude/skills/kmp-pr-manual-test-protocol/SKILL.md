---
name: kmp-pr-manual-test-protocol
description: Author and embed a manual device-test protocol into PR bodies for strict-scope changes (crypto, Worker, upload/download, on-disk state, conflict resolution, OCC). Use whenever opening or updating a PR that touches any of those surfaces. The protocol gives the maintainer a reproducible checklist + observable signals so device verification doesn't get lost in chat.
---

# KMP PR Manual Test Protocol

A reusable convention for documenting user-driven device verification on PRs that the pipeline alone can't certify. Born from PR #198 (W5' Preview pivot + Conflict UI) which ran 6+ device-test sessions and surfaced 6 fix-loops; the convention is how we keep that work reproducible and how we never accidentally merge before it lands.

## When to load this skill

| Trigger | Load? |
|---|---|
| Opening a PR that touches **crypto** (encryption, master key, DEK, wrappedDek, AEAD) | ✅ MUST |
| Opening a PR that touches **Worker** (UploadWorker / DownloadWorker / any `CoroutineWorker` / iOS BGTask) | ✅ MUST |
| Opening a PR that touches **upload / download path** (chunk cipher, /uploads/*, /download-url, presigned URLs) | ✅ MUST |
| Opening a PR that touches **on-disk state** (Room migration, cache stores, temp stores, NoBackup dirs) | ✅ MUST |
| Opening a PR that touches **OCC / conflict resolution** (baseVersionId, /complete 409, conflict dialog, Keep Mine / Save as new / Discard) | ✅ MUST |
| Opening a PR that touches **SSE-driven state** (EditEnvelopeAligner, ITEM_VERSION_CREATED handling, pin lifecycle) | ✅ MUST |
| Pure UI / DS / refactor PR with no behavioural changes | ❌ — pipeline tests suffice |
| Docs-only PR | ❌ |
| Single-file typo / log-level tweak | ❌ |

**Rule of thumb:** if a code-reviewer + acceptance-verifier + designer audit + external CI could all be green AND the change could still destroy user data, brick uploads, or silently corrupt ciphertext on device, this skill applies. Per `feedback_pipeline_verdict_is_not_merge_authorization`: **clean pipeline ≠ merge authorization** for these surfaces.

## What this skill produces

A **Manual Verification** section in the PR body, placed below the existing summary / checklist and above acceptance-criteria references. The section is always structured the same way so a maintainer can find diagnostics fast across PRs:

1. **Apparatus** — install + APK confirmation commands (`adb -s <serial> install -r ...`, verify `dumpsys lastUpdateTime`).
2. **Continuous logcat tail** — one PID-filtered `grep -iE` command that captures every observable signal the test needs. Run it once per device, keep it streaming for the whole protocol.
3. **`snap()` state-snapshot helper** — bash function that dumps Room + filesystem + JobScheduler state in one shot. Run between every numbered step.
4. **Tiered test matrix** — Tier 1 (the change this PR ships), Tier 2 (regression suite for adjacent surfaces), Tier 3 (cross-cutting / conflict / OCC matrix). Each step has prerequisites stated explicitly, per-step adb commands inline, and a pass/fail signal in the cheat-sheet column.
5. **Cheat sheet** — log substring → what it proves table. So a maintainer skimming a logcat tail knows immediately whether they're seeing fix-loop 1p firing, fix-loop 1q dropping a stale version, etc.
6. **Known workarounds** — any bug present today that the test sequence must work around (e.g. Gap E in PR #198 required Settings → Offline Files un-pin → re-pin to refresh a stale persistent pin).

## Routing

Load only what you need:

| What you need | File |
|---|---|
| Whether this PR needs the protocol (criteria + override conditions) | `examples/strict-scope-criteria.md` |
| Copy-pasteable PR body template with the 6 sections above | `examples/pr-body-template.md` |
| Calibrated logcat grep regexes per surface — and the lesson from PR #198 about why over-expanding the alternations breaks matching | `examples/logcat-filters.md` |
| The `snap()` bash function template — Room + FS + JobScheduler all-in-one | `examples/snap-helper.md` |

## Hard rules (never break)

0. **Run this skill BEFORE `gh pr create` for any in-scope PR.** If the PR is already open, run it before declaring the PR ready for review — update the body via `gh pr edit <N> --body-file …`.
1. **Strict-scope means `feedback_pipeline_verdict_is_not_merge_authorization` applies.** Never `gh pr merge` until the user explicitly says they've walked the protocol and it passed. Pipeline verdict + green CI + clean external review do NOT authorize merge for these surfaces.
2. **Per-step adb commands inline, not bulk at the top.** The maintainer should never have to scroll up to find the right command for step 4.3. Repeat the command where it's needed; verbosity is fine.
3. **Calibrated logcat regex — focused, not exhaustive.** PR #198's mid-merge regression: I expanded the grep from ~15 alternations to ~40, and matching broke (over-greedy alternation collapsed to no matches on real log lines). Keep alternations focused on what THIS protocol checks; add new ones only when a step needs a signal the current regex misses. See `examples/logcat-filters.md` for the calibrated baseline + extension recipe.
4. **Workarounds for known-broken paths must be called out in the protocol.** If Gap X (e.g. save-back promotion, stale-pin refresh) is unshipped and the test sequence would fail without a manual workaround, document the workaround inline at the step that needs it. The maintainer testing your PR is not expected to know the entire bug backlog.
5. **State-snapshot between every step.** The `snap()` helper exists so the maintainer can prove the state moved correctly between steps without piecing together 6 separate adb commands. Reference it in the protocol; don't substitute one-off commands inline unless they probe something `snap()` doesn't already cover.
6. **Two-device tests label devices A and B explicitly.** Different sections / terminals; no shared serial. The user's session showed `adb install` defaults to emulator when both are present (memory: `feedback_adb_install_targets_emulator_by_default`) — the protocol must require explicit `-s <serial>` everywhere.
7. **SQLCipher queries:** if the protocol probes the DB via `sqlite3`, note that debug builds may allow direct querying but release builds + future SQLCipher migrations may not. Default approach: query the Room rows that are observably populated (downloads, pending_uploads, edit_envelope_cache, conflicts). If a query fails, fall back to `adb exec-out run-as <pkg> cat databases/foldio.db > /tmp/foldio.db` per `feedback_android_db_inspection`.
8. **Document expected-fail tests** when a known gap means a step cannot pass today. Mark `expected-fail until Phase <X> ships` in the step body so the maintainer doesn't burn a fix-loop on a known issue. Test 4.4 in PR #198 was a real example — assertion was wrong (it expected logs that can't fire under the Worker's `NetworkType.CONNECTED` constraint while offline).

## Common mistakes (learned the hard way)

| Mistake | Why it hurts | From |
|---|---|---|
| Over-expanding the logcat grep regex | Too many alternations collapse to no matches — the test runs blind | PR #198 mid-test regression |
| Embedding the manual-test block in chat instead of the PR body | The convention disappears when the conversation context cycles; only the PR body persists | This session |
| Assuming `dumpsys jobscheduler` shows the same thing across API levels | API 36+ surfaces `InvalidForegroundServiceTypeException` differently; output format drifted between Android 13 and 14 | `feedback_try_set_foreground_defensive_wrapper` |
| Asserting "Worker result RETRY" under continuous-offline | The Worker doesn't run offline if it's `NetworkType.CONNECTED`-constrained — there's nothing to retry. `RETRY` only fires when the Worker actually runs and hits a transient | PR #198 Test 4.4 |
| Skipping the `snap()` between steps and relying on log signals alone | Logs prove "an event happened"; state proves "the system is in the right shape after." Both are needed | PR #198 Test 4.5 path investigation |
| Missing the workaround callout for a known-broken path | The maintainer walks the protocol, hits the known bug, files a duplicate, wastes a fix-loop | PR #198 Gap E (pre-protocol-update) |
| Referencing fileIds / versionIds from a different test session | Different IDs across sessions break copy-paste reproducibility — use placeholders `<FILE_ID>` / `<V_PRE>` / `<V_NEW>` in the protocol, NOT real UUIDs from your test run | This session |

## Pipeline integration

This skill is invoked by **`kmp-feature-pipeline`** and **`kmp-improvement-pipeline`** at the PR-creation step — see their `examples/phase-dispatches.md` under "Phase 6 → PR creation" (feature) and the "PR creation" subsection of the relevant track (improvement). Both pipelines now reference this skill in their hard-rules block. The flow:

```
Phase 6 (REVIEW) green
       ↓
[NEW] Load kmp-pr-manual-test-protocol
       ↓
   - Apply strict-scope criteria → does this PR need manual testing?
       ↓ yes
   - Generate the 6-section Manual Verification block
       ↓
gh pr create --body-file <body-with-protocol>.md
       ↓
Phase 6c (EXTERNAL REVIEW) as usual
       ↓
Phase 7 (ACCEPTANCE) as usual
       ↓
[STRICT-SCOPE GATE] wait for user device-test confirmation
       ↓
gh pr merge --squash --delete-branch
```

Improvement pipeline's Hotfix variant **skips this skill** (P0 / security ships under time pressure; manual testing migrates to post-merge follow-up). Bugfix / DSM / Upgrade tracks run the skill normally when in-scope.

## Related skills + memories

- `kmp-feature-pipeline` — invokes this skill at PR creation
- `kmp-improvement-pipeline` — invokes this skill at PR creation (except Hotfix track)
- `git-commit-flow` — what makes a clean PR; this skill adds the manual-test layer on top
- `feedback_pipeline_verdict_is_not_merge_authorization` — the foundational memory that mandates this convention
- `feedback_pr_manual_test_protocol` — convention summary + pointer back to this skill
- `feedback_ktor_body_logging_binary_streams` — explains why request bodies aren't in logcat (don't try to assert against them)
- `feedback_adb_install_targets_emulator_by_default` — why `-s <serial>` everywhere
- `feedback_android_db_inspection` — Room DB query fallback when sqlite3 directly fails
