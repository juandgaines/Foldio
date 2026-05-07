# Auth Trees

**Status (2026-05-07):** not captured.

The first-batch designer dispatch on the 2026-05-07 redesign captured Auth **screenshots only** (10 PNGs in `../auth-screenshots/`) before tree-JSON capture became part of the standard workflow. The provenance table at the bottom of `../auth.md` lists every Figma node ID for the 9 documented screens, so trees can be backfilled in a follow-up dispatch with a single `mcp__figma__get_metadata` call per node.

**To backfill:** dispatch the designer agent with the node IDs listed in `../auth.md` § "Provenance — screenshot URLs". One `.json` per screen, saved here.

**Why we haven't done it yet:** the auth feature has already been implemented and audited (Wave 1 shipped); tree JSONs are inputs for the `kmp-visual-comparison` workflow that diffs Figma trees against android-cli layout JSON for screens **about to be implemented**. Auth doesn't need them retroactively.

If you want them captured anyway for archival completeness, ask. It's a small dispatch.
