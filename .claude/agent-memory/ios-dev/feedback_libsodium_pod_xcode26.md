---
name: libsodium pod is unusable on Xcode 26 — vendor swift-sodium XCFramework
description: The trunk `libsodium` pod (1.0.12) breaks under Xcode 26 clang; route around via Clibsodium.xcframework from swift-sodium 0.11.0
type: feedback
---

The trunk-published `libsodium` CocoaPods spec is pinned at 1.0.12 (2017) and fails clang's stricter alignment check under Xcode 26.2 with: `error: size of array element of type 'blake2b_state' (361 bytes) isn't a multiple of its alignment (64 bytes)` in `blake2b-ref.c`. Pinning the version doesn't help — there's no newer pod release.

**Why:** Going forward, any iOS work that needs Argon2id, AES-GCM, or other libsodium primitives must NOT add `pod("libsodium")` back. The fix lives at `iosApp/Frameworks/Clibsodium/` — a vendored XCFramework copied from swift-sodium 0.11.0 (libsodium 1.0.20). It's wired in `composeApp/build.gradle.kts` via `pod("Clibsodium") { source = path(...) }` and added to `iosApp/Podfile`.

**How to apply:**
- New libsodium symbols are imported under `cocoapods.Clibsodium.*` (see `PasswordKdf.ios.kt`).
- `const char *` in libsodium headers is bound by cinterop as `String?`, not `CValuesRef<ByteVar>?` — pass `password` directly; you cannot zero the temp buffer.
- AES-GCM blob layout is `nonce(12) ‖ ct(N) ‖ tag(16)`, byte-compatible with JCA / CryptoKit IETF mode.
- If swift-sodium ever stops publishing the XCFramework, the source it builds is `https://github.com/jedisct1/libsodium` 1.0.20 — bake an XCFramework via `dist-build/apple-xcframework.sh`.
- The XCFramework only ships with iOS slices (other platforms stripped to keep the repo light); regenerate Info.plist if you re-vendor.
