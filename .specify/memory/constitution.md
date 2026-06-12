# Foldio Constitution

Project-wide principles that govern how code and docs are written here. These
are non-negotiable defaults; deviations need a note in the PR or an ADR.

## I. Concise comments — document the *why*, not a narration

Comment to explain intent, trade-offs, and non-obvious decisions — not to
restate what the code already says. Default to **one or two lines**.

- **Do:** the reason a guard exists, an invariant, a gotcha, an issue/ADR ref.
- **Don't:** multi-paragraph essays, line-by-line narration, or repeating the
  function name in prose. If a comment is longer than the code it explains,
  cut it.
- KDoc on public API: a one-line summary + only the params/returns that aren't
  self-evident. Link issues/ADRs by number, don't transcribe them.
- Prefer self-explanatory names and small functions over comments that
  apologize for unclear code.

Good documentation is valued — just don't overdo it.

## II. Clean Architecture, dependencies inward only

Layer separation per the `kmp-architecture` skill. Outer layers depend on inner
layers, never the reverse. No `core → feature` and no lateral `feature → feature`
dependencies; share via `core/*`.

## III. Both platforms ship together

Every feature ships Android + iOS in the same unit of work — no "Android-only
v1, iOS later" deferrals, no hide-on-iOS gates. Verify `:composeApp:compileAndroidMain`
and `:composeApp:compileTestKotlinIosSimulatorArm64` before calling work done.

## IV. Strict-scope changes need device verification

Changes touching crypto, upload/download, Workers, temp-store, on-disk state,
biometric, or conflict/OCC are not merged on a green build alone — they need
explicit on-device confirmation. A PR Manual Verification section is required.

---
*Amend via PR. Keep this file short.*
