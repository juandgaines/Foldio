---
name: foldiodialog-stacked-order-delta
description: FoldioDialog STACKED layout renders Confirm-on-top but Figma DS (820:244) wants Cancel-on-top — affects all 3 stacked variants
metadata:
  type: project
---

`FoldioDialog` STACKED layout (`DialogActions`, `FoldioDialog.kt:267-273`) renders **Confirm-on-top / Cancel-on-bottom**, but Figma DS `820:244` stacked variants (`1551:8770` Destructive, `1551:8786` Warning, `1551:8802` Info) all show **Cancel-on-top / Confirm(primary)-on-bottom**. The restore-version dialog `1870:12669` (instance of `1551:8802`) surfaced this.

**Why:** discovered 2026-06-15 during Version History polish design pass (restore-confirm dialog). The DS node is source of truth and the code's STACKED order contradicts it. Pre-existing — every stacked dialog in the app is currently reversed vs Figma.

**How to apply:** when a STACKED FoldioDialog is added/audited, the fix is to swap the STACKED branch to render CancelButton first then ConfirmButton (one swap, fixes all variants) + refresh the DS golden. HORIZONTAL layout is fine (Cancel-left/Confirm-right matches Figma). Flag it in audits; don't per-screen-hack the order.
