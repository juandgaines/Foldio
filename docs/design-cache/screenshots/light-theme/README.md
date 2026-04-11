[//]: # (Keep this file — it documents how to fetch the proof screenshots.)

# Light Theme Screenshots

Source file: `p3GmbWG5ZFgHFM4BzXHzCw` — 11 light theme pages at nodes listed below.

## Verification nodes

| Slug | Node ID | Page name |
|---|---|---|
| splash-onboarding-auth | 309:2 | Light Theme — Splash, Onboarding & Auth |
| design-system | 310:2 | Light Theme — Design System |
| home-screen | 311:2 | Light Theme — Home Screen |
| browse-files-folders | 312:2 | Light Theme — Browse: Files & Folders |
| search | 299:2 | Light Theme — Search |
| recents | 313:2 | Light Theme — Recents |
| sync-tab | 314:2 | Light Theme — Sync Tab |
| dialogs-notifications-edge-cases | 315:2 | Light Theme — Dialogs, Notifications & Edge Cases |
| settings-offline-files | 316:2 | Light Theme — Settings & Offline Files |
| camera-scan-upload-flows | 317:2 | Light Theme — Camera, Scan & Upload Flows |
| file-preview-detail | 318:2 | Light Theme — File Preview & Detail |

## PNG persistence

The designer agent cannot write non-UTF8 binary data directly from its
available tools (no Bash execution, and the Write tool only handles text).
To regenerate the 11 `.png` files in this directory, run the helper script:

```bash
export FIGMA_TOKEN="<your_personal_access_token>"
bash fetch-screenshots.sh
```

The script uses the Figma REST API to download PNGs at full scale and save
them with the canonical slug filenames from the table above.

### Alternative: Figma desktop

1. Open `https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=309-2`
2. Right-click each `Light Theme —` frame -> Copy/Paste as -> Copy as PNG
3. Save with the slug filename from the table above

### Alternative: direct REST call

```bash
FIGMA_TOKEN="your_personal_access_token"
FILE_KEY="p3GmbWG5ZFgHFM4BzXHzCw"
IDS="309:2,310:2,311:2,312:2,299:2,313:2,314:2,315:2,316:2,317:2,318:2"
curl -H "X-Figma-Token: $FIGMA_TOKEN" \
  "https://api.figma.com/v1/images/$FILE_KEY?ids=$IDS&format=png&scale=1" \
  | jq -r '.images | to_entries[] | "\(.key)\t\(.value)"'
# Then curl each URL into the slug filename.
```

## Direct deep links (always fresh)

- [Splash, Onboarding & Auth](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=309-2)
- [Design System](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=310-2)
- [Home Screen](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=311-2)
- [Browse: Files & Folders](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=312-2)
- [Search](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=299-2)
- [Recents](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=313-2)
- [Sync Tab](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=314-2)
- [Dialogs, Notifications & Edge Cases](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=315-2)
- [Settings & Offline Files](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=316-2)
- [Camera, Scan & Upload Flows](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=317-2)
- [File Preview & Detail](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=318-2)

## Partial agent output

The designer-cleanup re-run (2026-04-10) wrote several `.png.b64` files as a
best-effort persistence attempt. These files may or may not be complete due
to tool response-size limits during the session. They are not authoritative:
always regenerate `.png` via `fetch-screenshots.sh` for production use.
