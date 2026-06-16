---
name: plain-interface-over-expect-actual-for-platform-services
description: For platform-backed services that need a commonTest fake, use a plain interface + Koin-bound platform classes, NOT expect/actual — the established Foldio pattern (DiskSpaceProbe/NetworkObserver/CacheManager).
metadata:
  type: feedback
---

When a commonMain service needs platform-specific behavior AND must be fakeable in tests, model it as a **plain `interface`** with platform `actual`-style classes bound via `single<Interface> { AndroidImpl(...) }` / `single<Interface> { IosImpl(...) }` in the platform Koin modules — do NOT use `expect`/`actual`.

**Why:** `expect`/`actual` declarations cannot be substituted with a fake in `commonTest` (the runner is iOS-only here; you'd need a per-target fake). A plain interface is fakeable in common tests, and it matches the established Foldio convention: `DiskSpaceProbe`, `NetworkObserver`, `CacheManager` all do this. Confirmed by team-lead on 2026-06-16 (Unit 2 / #162, `DeviceStorageProvider`, commit b5796630) — the spec/plan said "expect/actual DeviceStorageProvider" but the lead agreed that wording was loose and accepted the plain interface as correct.

**How to apply:** Default to a plain interface for any platform-backed, test-faked service (storage probes, network observers, cache managers, secure-storage gateways). Reserve `expect`/`actual` for things that genuinely can't go behind an interface (top-level funcs, platform type aliases, constructors). If a spec says "expect/actual" for something that needs a common-test fake, push back with this reasoning before writing it. Related: [[koin_singleof_default_params_trap]] for how to bind these.
