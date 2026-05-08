---
name: UPG-001 Design Audit (auth ZK upgrade)
description: 2026-05-07 audit of Figma 1:705 for UPG-001; 9 existing frames captured, 16 new screens/states are NOT drawn (EmailVerify, PasswordChange, PasswordChangeConfirm, Biometric enrolment + unlock gate + Settings toggle)
type: project
---

UPG-001 (auth ZK / Argon2id) Phase 2 audit done 2026-05-07. Output cache at
`docs/design-cache/auth-figma.md` supersedes all prior auth-*.md caches.

**Why:** UPG-001 adds 70 new ACs spanning ZK login, EmailVerify, PasswordChange,
PasswordChangeConfirm, biometric unlock. The 2026-05-07 Figma redesign covers
only the 9 existing auth screens (Splash, Onboarding 1-3, Sign In Default/Error,
Create Account Default/Error, Passphrase Confirmation overlay). 16 new
screens/states required by UPG-001 are NOT drawn.

**How to apply:**
- Phase 3 (R1 — shared-dev / android-dev / ios-dev) can proceed: KDF, DTOs,
  domain, repository, MasterKeyVault, MasterKeyStore — none need new Figma.
- Phase 3 (R2 — presentation-dev) is partially blocked: EmailVerify, PasswordChange,
  PasswordChangeConfirm, Biometric enrolment prompt, Biometric unlock gate,
  Settings biometric toggle have NO Figma frames. Implement against spec copy
  and DS components (`button` Kind=Primary State=Loading, `dialog` Kind=Info
  Layout=Horizontal, `inline-card` Kind=Error/Warning, `input-field`
  Default/Focused/Error). Document deviations in `docs/deviations/`.
- Phase 6 audit (designer) must re-fetch Figma when missing frames land.
- The audit could not enumerate Settings (`1597:9656`) sub-frames due to
  metadata-too-large blocker; one occurrence of "biometric" confirmed via
  text grep but precise frame ID unknown.
