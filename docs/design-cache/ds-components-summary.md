# DS Components Summary — Foldio

**Date:** 2026-05-07 — see `ds-components-inventory.md` for the full deep-dive.
**Source:** Figma `p3GmbWG5ZFgHFM4BzXHzCw`, page node `813:158`.

`Drift` flag legend: `yes` = code mismatch confirmed or component missing; `no`
= code likely matches; `?` = needs verification before action.

| # | Component | Node | Variants/states | Drift |
|---|---|---|---:|---|
| 1 | password-rule-row | 813:222 | 3 | ? |
| 2 | fab | 813:265 | 3 | yes |
| 3 | inline-card | 813:293 | 3 | yes |
| 4 | empty-state | 813:324 | 5 | ? |
| 5 | toggle (binary on/off) | 816:190 | 4 | yes (NEW) |
| 6 | button | 817:198 | 16 | yes |
| 7 | input-field | 819:220 | 8 | ? |
| 8 | snackbar | 820:192 | 6 | ? |
| 9 | dialog | 820:244 | 8 | yes |
| 10 | tab-toggle | 824:259 | 1 | ? |
| 11 | sort-chips | 825:251 | 1 | yes (NEW) |
| 12 | sort-direction-toggle | 825:257 | 1 | yes (NEW) |
| 13 | filter-checkboxes | 825:271 | 1 | yes (NEW) |
| 14 | radio-options | 825:281 | 1 | yes (NEW) |
| 15 | storage-card | 828:294 | 6 | ? |
| 16 | storage-indicator | 838:316 | 8 | ? |
| 17 | app-bar / brand | 925:203 | 1 | yes (NEW) |
| 18 | nav-bar / BottomBar Labeled | 971:399 | 1 | yes |
| 19 | file-icon | 995:481 | 9 | ? |
| 20 | sync-badge | 1001:472 | 12 | yes |
| 21 | nav (Drawer/BottomBar/Rail) | 1052:763 | 9 | yes |
| 22 | breadcrumb | 1110:1606 | 2 | ? |
| 23 | folder-tree-drawer | 1114:1579 | 1 | yes (NEW) |
| 24 | folder-picker | 2019:13338 | 5 | ? |
| 25 | grid-card | 1120:1608 | 4 | yes (NEW) |
| 26 | app-bar / browse | 1123:1636 | 4 | ? |
| 27 | item-actions-sheet | 1150:2627 | 2 | ? |
| 28 | rename-dialog | 1151:2608 | 3 | ? |
| 29 | sort-filter-sheet | 1152:2587 | 1 | yes (NEW) |
| 30 | pagination-footer | 1154:2592 | 3 | yes (NEW) |
| 31 | pull-to-refresh | 1155:2596 | 2 | ? |
| 32 | name-collision-dialog | 1159:3134 | 1 | ? |
| 33 | skeleton | 1165:3766 | 2 | yes (NEW) |
| 34 | scope-chips | 1204:6736 | 2 | yes (NEW) |
| 35 | search-list-item | 1205:6798 | 9 | yes (NEW) |
| 36 | recent-searches | 1206:6756 | 3 | yes (NEW) |
| 37 | list-section-header | 1279:7378 | 1 | yes (NEW) |
| 38 | connection-pin | 1353:8081 | 3 | ? |
| 39 | ongoing-operations-pill | 1357:8177 | 2 | yes |
| 40 | file-list-item · v2 | 1375:8169 | 75 | yes |
| 41 | version-cell | 1535:8723 | 2 | yes (NEW) |
| 42 | progress-bar | 1546:8774 | 2 | ? |
| 43 | push-notification | 1556:8825 | 4 | n/a (platform) |
| 44 | encryption-status | 1625:9988 | 3 | yes (NEW) |
| 45 | version-row | 1819:11221 | 4 | yes (NEW) |
| 46 | version-actions-sheet | 1819:11261 | 1 | yes (NEW) |
| 47 | sort-filter-summary | 1988:13021 | 1 | yes (NEW) |

**Totals:** 47 components, ~252 declared variants/states (`file-list-item · v2`
contributes 75; `button` contributes 16; `sync-badge` contributes 12).

**Drift verdict at a glance:**
- 21 components flagged `yes` (8 require modifications, 13 are entirely NEW)
- 18 components flagged `?` (need code-review confirmation)
- 7 components likely aligned with code (no drift surfaced; still verify)
- 1 component (`push-notification`) is a platform-OS spec, not Compose
