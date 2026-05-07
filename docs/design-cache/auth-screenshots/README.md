# Auth — Screenshots

Designer-captured PNGs for the 2026-05-07 auth design cache. Inline
references in `../auth.md` use this directory.

## Status

The Designer agent that wrote the cache had no shell tool, so it could not
download the short-lived asset URLs returned by `mcp__figma__get_screenshot`.
The URLs and node IDs are recorded in the **Provenance** table at the bottom
of `../auth.md`. To populate this directory:

```bash
# from repo root
cd docs/design-cache/auth-screenshots/
# either curl each URL listed in auth.md (URLs expire ~7 days from 2026-05-07)
# or re-fetch via Figma MCP using the node IDs in auth.md, e.g.:
#   mcp__figma__get_screenshot nodeId=1:710 fileKey=p3GmbWG5ZFgHFM4BzXHzCw
```

Expected files (one per screen):

- `01-splash.png` — node `1:710`
- `02-onboarding-1.png` — node `1:721`
- `03-onboarding-2.png` — node `1:749`
- `04-onboarding-3.png` — node `1:775`
- `05-signin-default.png` — node `1:805`
- `06-signin-error.png` — node `1:852`
- `07-create-account-default.png` — node `1:906`
- `08-create-account-error.png` — node `1935:13064`
- `09-passphrase-confirmation.png` — node `530:2`
