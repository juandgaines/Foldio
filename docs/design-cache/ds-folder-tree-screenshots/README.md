# Folder-tree screenshots — Phase B1 (2026-05-13)

These short-lived Figma MCP URLs were captured during the Phase B1 designer
dispatch. The designer has no shell access; URLs need to be `curl`'d locally
within ~10 minutes of generation before they expire.

| File | Figma node | URL |
|---|---|---|
| `01-master-root.png` | `2305:14223` (FolderTreeDrawer · Mode=ByLevel · State=Root) | https://www.figma.com/api/mcp/asset/0cee7078-5cd2-460e-bd10-5cb132a15d78 |
| `02-master-nested.png` | `2305:14248` (State=Nested) | https://www.figma.com/api/mcp/asset/11ded527-25f5-4a50-824e-6713e5e643dd |
| `03-master-loading.png` | `2313:14260` (State=Loading) | https://www.figma.com/api/mcp/asset/b840f57f-87c8-4ce1-ac6c-1b85c9e3c0f0 |
| `04-master-invalid.png` | `2315:14262` (State=Invalid) | https://www.figma.com/api/mcp/asset/23ef97ac-76fa-4a1e-8f69-39ea1af14439 |
| `05-picker-read-default.png` | `2019:13250` (FolderPicker · Mode=Read · State=Default) | https://www.figma.com/api/mcp/asset/b62ae190-ee40-46b5-88ed-f85325b01768 |
| `06-picker-move-default.png` | `2019:13264` (Mode=Move · State=Default) | https://www.figma.com/api/mcp/asset/284f2e1b-b033-4e1f-b4c3-ed1b85024968 |
| `07-picker-read-empty.png` | `2019:13277` (Mode=Read · State=Empty) | https://www.figma.com/api/mcp/asset/9899faf0-db71-4f19-a5d6-1a10b878228e |
| `08-picker-move-invalid.png` | `2019:13294` (Mode=Move · State=Invalid) | https://www.figma.com/api/mcp/asset/35de76a3-6ea5-43f3-af8b-bc3edd8f3812 |
| `09-picker-read-loading.png` | `2019:13337` (Mode=Read · State=Loading) | https://www.figma.com/api/mcp/asset/ec9e0030-9ad9-46ab-8f2b-c9e5cbc8f99d |

To download:

```bash
cd docs/design-cache/ds-folder-tree-screenshots
curl -o 01-master-root.png "https://www.figma.com/api/mcp/asset/0cee7078-5cd2-460e-bd10-5cb132a15d78"
curl -o 02-master-nested.png "https://www.figma.com/api/mcp/asset/11ded527-25f5-4a50-824e-6713e5e643dd"
curl -o 03-master-loading.png "https://www.figma.com/api/mcp/asset/b840f57f-87c8-4ce1-ac6c-1b85c9e3c0f0"
curl -o 04-master-invalid.png "https://www.figma.com/api/mcp/asset/23ef97ac-76fa-4a1e-8f69-39ea1af14439"
curl -o 05-picker-read-default.png "https://www.figma.com/api/mcp/asset/b62ae190-ee40-46b5-88ed-f85325b01768"
curl -o 06-picker-move-default.png "https://www.figma.com/api/mcp/asset/284f2e1b-b033-4e1f-b4c3-ed1b85024968"
curl -o 07-picker-read-empty.png "https://www.figma.com/api/mcp/asset/9899faf0-db71-4f19-a5d6-1a10b878228e"
curl -o 08-picker-move-invalid.png "https://www.figma.com/api/mcp/asset/35de76a3-6ea5-43f3-af8b-bc3edd8f3812"
curl -o 09-picker-read-loading.png "https://www.figma.com/api/mcp/asset/ec9e0030-9ad9-46ab-8f2b-c9e5cbc8f99d"
```

**Caveat per `feedback_no_shell_curl_blocker`:** the designer agent cannot land
PNG bytes on disk. If a human/CI hasn't run the curl block within ~10 minutes
of this file being written, re-run `mcp__figma__get_screenshot` to refresh.
