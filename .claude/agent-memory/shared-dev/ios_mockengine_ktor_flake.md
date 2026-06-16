---
name: ios-mockengine-ktor-flake
description: iOS sim test flake — Ktor MockEngine happy-path calls intermittently return generic Failure with ~50-80ms timing across MANY unrelated test classes; environmental, not a code/test bug
metadata:
  type: feedback
---

On `iosSimulatorArm64Test`, Ktor-over-MockEngine network calls (`httpClient.get`/`patch`/`deleteEmpty`) intermittently return a generic `Result.Failure` (`Failure(UNKNOWN)`) instead of the queued success response. Tell-tale signs:
- The failing test takes ~50–80ms (vs ~0–1ms for passing MockEngine tests).
- The SAME assertion's "actual" value visibly CONTAINS the expected value yet still fails (e.g. `FilesApiServiceSearchTest`: "expected q=report in Parameters [q=[report], limit=[30]]").
- It hits MANY unrelated test classes at once (observed 20 classes / ~98 failures in one full-suite run: TokenInterceptorTest, FilesApiService*Test, SyncViewModelTest, VersionRepositoryImplTest, etc.).

**Why:** This is a Kotlin/Native iOS-simulator test-runtime flake (same family as the Clibsodium/SQLCipher-pod/DerivedData staleness notes), NOT a logic regression. A green full-suite baseline can go red purely from environment state.

**How to apply:**
- Before assuming your diff broke a sibling happy-path test, check whether unrelated classes are failing too and whether the failing tests show the ~50ms + "actual-contains-expected" signature. If so, it's environmental — do NOT rewrite the test logic or the prod impl to chase it.
- A single-class `--tests` run can show different failures than the full suite; and the iOS test BINARY can go stale (run shows OLD/removed test names) — force a fresh compile with `--rerun-tasks` (or rm `composeApp/build/bin/iosSimulatorArm64/debugTest`) and confirm the run lists your CURRENT test names before trusting results.
- Remediation is environmental (clean DerivedData / `--stop` daemon / simulator reset), owned by whoever runs the authoritative suite — see [[feedback_sqlcipher_pod_infoplist_deserialize_flake]] and [[feedback_ios_test_link_clibsodium]].

**git stash hazard:** stashing only your changed files and `stash pop`-ing them back silently reverted BOTH edited files to baseline once (working tree showed clean). After any stash round-trip, re-grep for your edits (e.g. new test names / removed impl block) before re-running.
