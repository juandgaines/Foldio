# Files Browsing — Screenshot Directory

**Last refresh:** 2026-05-14 (Phase C — full 58-state enumeration resolved; all 58 state PNGs captured)

This directory should hold one PNG per state referenced in `../files-browsing.md`. Screenshots not persisted by the agent: no shell access per `feedback_no_shell_curl_blocker`. PNGs `01-…` through `08-…` from the 2026-05-07/13 dispatches may exist on disk; the 2026-05-14 URLs below are the current canonical references and must be re-downloaded by the orchestrator (or a Bash-equipped session) when Phase E presentation-dev kicks off.

## Phase C re-fetch (2026-05-14) — short-lived URLs (~10 min from generation)

Materialize all 58 state PNGs via:

```bash
mkdir -p docs/design-cache/files-browsing-screenshots
cd docs/design-cache/files-browsing-screenshots

# Confirmed state captures from 2026-05-13 (carried over; URLs expired but listed for traceability)
curl -o 01-list-view.png         "https://www.figma.com/api/mcp/asset/1be1eb26-ae87-454a-b206-1bb57ed6c642"
curl -o 02-grid-view.png         "https://www.figma.com/api/mcp/asset/295ff63c-5b75-4b5d-a82b-8eee602ba354"
curl -o 03-context-menu.png      "https://www.figma.com/api/mcp/asset/e7b5f0af-4d0a-42a5-8fd9-c6452a4fe3fb"
curl -o 04-multi-select.png      "https://www.figma.com/api/mcp/asset/c2cf0bcc-c198-49ae-b242-fa4d636c21c4"
curl -o 05-empty-state.png       "https://www.figma.com/api/mcp/asset/00b71616-dce0-495b-82b3-2fb08e258654"
curl -o 07-rename-dialog.png     "https://www.figma.com/api/mcp/asset/98a66897-3ae8-431a-a782-4ab75f1db554"
curl -o 08-breadcrumb-dropdown.png "https://www.figma.com/api/mcp/asset/845f14f3-94da-4f70-b09d-4176cc118bc7"

# 2026-05-14 newly-captured state screenshots (50 net-new PNGs for previously-TBD nodes)
curl -o 06-error-state.png                "https://www.figma.com/api/mcp/asset/717e4035-7dac-4ffd-b601-17b3753781ed"
curl -o 09-list-landscape.png             "https://www.figma.com/api/mcp/asset/65d8ba4e-6294-418b-95b6-e83174c1999f"
curl -o 10-tablet-two-pane-list.png       "https://www.figma.com/api/mcp/asset/02e712f3-5ba7-4dde-a328-27581152015b"
curl -o 11-tablet-two-pane-grid.png       "https://www.figma.com/api/mcp/asset/c075561a-a254-4a18-8810-19df27d7e120"
curl -o 12-folder-context-menu.png        "https://www.figma.com/api/mcp/asset/73a41f0c-3073-443d-8442-b6cebcbd1ab0"
curl -o 13-rename-error.png               "https://www.figma.com/api/mcp/asset/44b6a3d3-fc94-4772-ac3c-e5bdb1167d10"
curl -o 14-rename-saving.png              "https://www.figma.com/api/mcp/asset/2af96c7d-f921-474d-81d1-bb5cfe3a186b"
curl -o 15-sort-filter.png                "https://www.figma.com/api/mcp/asset/a5c2ed03-29db-4631-9311-3a5aabeb5e5b"
curl -o 16-pagination-loading.png         "https://www.figma.com/api/mcp/asset/e59a7883-20f7-4ca9-b811-0d6a824d0cf9"
curl -o 17-pull-refresh-refreshing.png    "https://www.figma.com/api/mcp/asset/b012b510-6e7a-4162-82fd-5827a532423e"
curl -o 18-pagination-idle.png            "https://www.figma.com/api/mcp/asset/88a949b6-f183-497e-824a-cb9128094a0f"
curl -o 19-pagination-end.png             "https://www.figma.com/api/mcp/asset/aa707d55-c7a6-4758-a0c4-f5c4a6ff5a29"
curl -o 20-pull-refresh-pulling.png       "https://www.figma.com/api/mcp/asset/7be5becd-dd29-4a80-8fc8-04ea3eae9057"
curl -o 21-grid-selection-mode.png        "https://www.figma.com/api/mcp/asset/3909ec53-1c21-4d7f-ae1b-3d89253a46bf"
curl -o 22-name-collision-dialog.png      "https://www.figma.com/api/mcp/asset/634fcd49-b5e4-4afb-8e8a-9b603ce98587"
curl -o 23-partial-error-row.png          "https://www.figma.com/api/mcp/asset/1929f449-c3e8-480c-bdc9-459adcf9390b"
curl -o 24-sort-applied.png               "https://www.figma.com/api/mcp/asset/ff330782-f84a-4ecc-bcea-e33ea29dfd19"
curl -o 25-skeleton-list.png              "https://www.figma.com/api/mcp/asset/f6588980-cc19-4a04-a491-14c22c5daff2"
curl -o 26-skeleton-grid.png              "https://www.figma.com/api/mcp/asset/c092143b-3595-4ceb-bc7d-94924bcad9f7"
curl -o 27-download-states.png            "https://www.figma.com/api/mcp/asset/2690ad45-c88f-4f4f-9a7d-170c43be9137"
curl -o 28-folder-sync-badges.png         "https://www.figma.com/api/mcp/asset/65863a85-fc2e-4b3a-81f8-6f20c0990b0e"
curl -o 29-flow-select.png                "https://www.figma.com/api/mcp/asset/951b2d68-45a9-46e4-939e-88e645f237dc"
curl -o 30-flow-delete-confirm.png        "https://www.figma.com/api/mcp/asset/5e331a6a-edd0-42c3-851f-59531a43d193"
curl -o 31-flow-undo-snackbar.png         "https://www.figma.com/api/mcp/asset/b71628ac-d196-40e9-95e5-12ee386a082d"
curl -o 32-flow-upload-starting.png       "https://www.figma.com/api/mcp/asset/f58ac19c-3132-4a38-9fb2-bfbb755a2990"
curl -o 33-flow-collision-dialog.png      "https://www.figma.com/api/mcp/asset/aa2247b2-154b-49b4-ad16-e96bb70d7ef2"
curl -o 34-flow-kept-both-snackbar.png    "https://www.figma.com/api/mcp/asset/5263efdc-5d49-487e-aaf7-7c864bff5046"
curl -o 35-drag-pickup.png                "https://www.figma.com/api/mcp/asset/a886d5d0-7bb5-48f1-90de-5992609ff816"
curl -o 36-drag-valid-target.png          "https://www.figma.com/api/mcp/asset/c6734ddb-5b7b-4ccb-a4cc-11c04a48f54e"
curl -o 37-drag-invalid-target.png        "https://www.figma.com/api/mcp/asset/c7f23a63-914e-4062-a705-e77b23eaeaf3"
curl -o 38-drag-dropped-snackbar.png      "https://www.figma.com/api/mcp/asset/d02a1c45-cadc-425d-890a-b4565a3701f8"
curl -o 39-multi-file-delete-confirm.png  "https://www.figma.com/api/mcp/asset/c0f8717e-2f7a-4134-ba43-810daead8aa9"
curl -o 40-bulk-partial-outcome.png       "https://www.figma.com/api/mcp/asset/69c95b60-211c-401c-8c0e-66ff5ebe394b"
curl -o 41-copy-context-menu.png          "https://www.figma.com/api/mcp/asset/d0bfaccc-d4fa-4d03-9dd6-ab95b5e59f33"
curl -o 42-copy-clipboard-destination.png "https://www.figma.com/api/mcp/asset/ca699c0d-b2d7-4022-b772-a8f5c7c12151"
curl -o 43-copy-pasted-snackbar.png       "https://www.figma.com/api/mcp/asset/212af468-e7aa-453d-ba54-3d7a4c570e9a"
curl -o 44-move-selection-move-tapped.png "https://www.figma.com/api/mcp/asset/51bb9a92-62f3-430a-84c8-9110dcff40c8"
curl -o 45-move-picker-dialog.png         "https://www.figma.com/api/mcp/asset/17a4cbc3-671e-448f-9d83-0fe6ba79a931"
curl -o 46-move-outcome-snackbar.png      "https://www.figma.com/api/mcp/asset/d872037c-95d8-4453-996c-9537003c8e2c"
curl -o 47-download-context-menu.png      "https://www.figma.com/api/mcp/asset/7c98f84b-0b51-4e49-838a-3082c30105e2"
curl -o 48-download-in-flight.png         "https://www.figma.com/api/mcp/asset/89d5920b-6bda-437f-b59c-8f30e8f3a4f6"
curl -o 49-download-complete-snackbar.png "https://www.figma.com/api/mcp/asset/d55e72d9-b13c-4490-9474-97e69b7c9082"
curl -o 50-download-failed-retry.png      "https://www.figma.com/api/mcp/asset/48fceb99-5098-4baa-87e0-fbcb8069f0d6"
curl -o T1-tablet-multi-select.png        "https://www.figma.com/api/mcp/asset/210b2e95-2355-4e0b-adb8-e72d2d5ce016"
curl -o T2-tablet-delete-confirm.png      "https://www.figma.com/api/mcp/asset/504d2b6a-49d5-4471-aa45-5d4bcc01978c"
curl -o T3-tablet-move-dialog.png         "https://www.figma.com/api/mcp/asset/adfe96bd-6d65-4687-89e7-62d9b7aaf72a"
curl -o T4-tablet-move-outcome.png        "https://www.figma.com/api/mcp/asset/a385e14f-ff33-420c-adff-0cc10ee9078e"
curl -o L1-landscape-sort-filter.png      "https://www.figma.com/api/mcp/asset/2432b12d-370e-40fc-8c7e-cf7443bfca3a"
curl -o L2-landscape-sort-applied.png     "https://www.figma.com/api/mcp/asset/a4e37050-ed36-4461-8f29-409fe9a38c3b"
curl -o L3-landscape-download-in-flight.png "https://www.figma.com/api/mcp/asset/d63b57a7-e545-49e3-9350-203484cf1106"
curl -o L4-landscape-download-complete.png  "https://www.figma.com/api/mcp/asset/f85afca4-2840-401c-af4c-96a232687e7d"

# DS atom proofs from 2026-05-13 (informs PR 1-7 ordering — URLs likely expired, re-fetch via MCP)
curl -o ds-file-list-item-v2.png    "https://www.figma.com/api/mcp/asset/87091dac-c86f-40f3-9a3f-3bb8f24c2475"
curl -o ds-sync-badge.png           "https://www.figma.com/api/mcp/asset/fcfaa3e9-3752-44fc-a422-c03ec228da3c"
curl -o ds-sort-filter-sheet.png    "https://www.figma.com/api/mcp/asset/ab219af3-2846-496e-8863-1f5db3afbcd6"
curl -o ds-name-collision-dialog.png "https://www.figma.com/api/mcp/asset/081de65d-80e8-4dc2-8785-73d9cb9b8d58"
curl -o ds-pagination-footer.png    "https://www.figma.com/api/mcp/asset/4ad85b7a-a449-47aa-b511-f7b6e16a64f0"
curl -o ds-skeleton.png             "https://www.figma.com/api/mcp/asset/8621a4fd-0db5-4fab-a83b-d16ff511cf23"
curl -o ds-item-actions-sheet.png   "https://www.figma.com/api/mcp/asset/3da03710-82ac-47e2-a40e-c24c1ad9d801"
curl -o ds-snackbar.png             "https://www.figma.com/api/mcp/asset/3c10d517-9671-4e4a-9e5b-a3c06e6ebccc"
curl -o ds-pull-to-refresh.png      "https://www.figma.com/api/mcp/asset/ccd9c005-6d30-4909-a87f-e4e0361fd92f"
curl -o ds-sort-filter-summary.png  "https://www.figma.com/api/mcp/asset/c4144e3c-4cb3-4f45-bc3a-27edda4bb48c"
```

## URL expiry

Figma MCP asset URLs are short-lived (~10 min). After expiry, re-run `mcp__figma__get_screenshot` per the node IDs in `../files-browsing.md` state matrix.

## State enumeration — RESOLVED

All 58 state node IDs from `/tmp/files-state-ids.md` are now wired into `../files-browsing.md`. No remaining TBD markers as of 2026-05-14.
