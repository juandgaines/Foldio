# DS Components — Screenshots

These PNGs are container-frame captures of each Figma DS component, fetched from
the file `p3GmbWG5ZFgHFM4BzXHzCw`, page node `813:158` on **2026-05-07**.

Each container frame in Figma renders all variants/states of the component side
by side, so a single PNG per component covers every state declared in the file.

## Materializing the assets

The Figma MCP returns short-lived asset URLs. The orchestrator (or a developer)
should run the following script to download the PNGs into this directory. The
URLs are valid for ~7 days from the timestamp above; after that, the inventory's
deep links can be re-fetched via `mcp__figma__get_screenshot`.

A ready-to-run script lives at `/tmp/download_ds_screenshots.sh` in the
designer's working tree. URLs and target filenames are also embedded in
`docs/design-cache/ds-components-inventory.md` — search the inventory for the
component name to find its asset URL.

If the URLs have expired, re-fetch by calling:

```
mcp__figma__get_screenshot fileKey=p3GmbWG5ZFgHFM4BzXHzCw nodeId=<container-node-id>
```

The container node IDs are the Figma "frame" IDs in the inventory (e.g.
`817:198` for `button`, `819:220` for `input-field`, etc.).
