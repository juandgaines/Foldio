# Sync UI corrections — screenshots (NOT YET CAPTURED)

These PNGs could not be captured by the designer agent because the Figma MCP tools were
unregistered for the authoring session (`get_screenshot` returned `No such tool available` —
un-authed remote OAuth). **Do not treat the missing files as a design decision** — they are a
fetch blocker.

Re-auth Figma (`/mcp`) and capture each node, saving here with the listed filename:

| Filename | Figma node | What it is |
|---|---|---|
| `error-item-1448-8504.png` | `1448:8504` | Error/failure feed item (no retry button; whole row taps to retry) |
| `conflict-item-1448-8484.png` | `1448:8484` | Conflict feed item (adds × quick "use server / discard local") |
| `upload-pill-2790-14909.png` | `2790:14909` | Persistent upload pill (replaces the progress pill) |
| `cancel-dialog-2795-14975.png` | `2795:14975` | Cancel-upload confirmation dialog |
| `retry-dialog-2781-14540.png` | `2781:14540` | Retry-upload confirmation dialog |
| `empty-1519-8671.png` | `1519:8671` | Sync empty state |
| `offline-2816-14998.png` | `2816:14998` | Sync offline state |

```
mcp__figma__get_screenshot(nodeId="1448:8504", fileKey="p3GmbWG5ZFgHFM4BzXHzCw")
curl -o docs/design-cache/screenshots/sync-ui/error-item-1448-8504.png "<asset-url>"
# ...repeat for each node
```

See `docs/design-cache/sync-ui-corrections.md` for the full design cache and implementer notes.
