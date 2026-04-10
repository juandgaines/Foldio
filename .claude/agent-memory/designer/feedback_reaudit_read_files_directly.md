---
name: Re-audit must re-read files, not grep for substrings
description: During pixel re-audits, always Read the specific lines that implement a contested finding — grep for one field name can miss co-located sibling updates
type: feedback
---

Rule: When re-auditing whether a specific delta was fixed, always `Read` the exact implementation section — do not rely on `Grep` for one keyword to decide if a multi-field update is present.

**Why:** On 2026-04-10 during the Wave 1 auth re-audit, I flagged LOGIN-ERR-2 as a partial fix ("LoginViewModel sets inlineError but never passwordError"). Team-lead corrected me: `LoginViewModel.kt:148-156` actually sets BOTH fields in the same `copy()` call with an explicit `LOGIN-ERR-2` comment on the line above. I had grepped for `inlineError` and only scanned the matches, never reading the surrounding `copy(...)` block — so I missed the sibling `passwordError = ...` line six lines down. This produced a false-positive "remaining unfixed" entry in the report.

**How to apply:** Before flagging any delta as "partial", "remaining unfixed", or "missing", `Read` the file at the specific line range where the fix should live. Grep is fine for *finding* candidates but not for *concluding* a fix is absent. Specifically:
- If a finding says "the VM does not set X", Read the VM's action/result branches directly, not just grep for X.
- If the relevant code could be co-located with a related field in the same `copy()` / struct-update block, reading a 15-20 line window is the only reliable check.
- When devs leave delta-ID comments in code (e.g. `// LOGIN-ERR-2`), those are load-bearing — grep for the delta ID first, then read the block around the match.
