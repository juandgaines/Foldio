# Shared-Dev Agent Memory

- [Wave 2 Review Patterns](wave2_review_patterns.md) — Recurring data-layer review findings from the Wave 2 retrofit: Ktor/Room main-safety, CancellationException rethrow, paging error typing, Room indices, remote_keys hygiene, Result extensions, feature error boundaries
- [iOS MockEngine/Ktor flake](ios_mockengine_ktor_flake.md) — iOS sim test flake: Ktor MockEngine happy-paths intermittently return generic Failure (~50-80ms, actual-contains-expected) across 20 unrelated classes; environmental, not a code bug. Also: git stash round-trip silently reverted edits; iOS test binary goes stale → use --rerun-tasks.
- [Plain interface over expect/actual for platform services](feedback_plain_interface_over_expect_actual_for_platform_services.md) — Platform-backed + test-faked services → plain interface + Koin-bound platform classes, not expect/actual (DiskSpaceProbe convention). Lead-confirmed for DeviceStorageProvider.
