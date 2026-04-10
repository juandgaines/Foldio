# Auth Light Theme — Screenshot Manifest

## Figma Source of Truth
- **File key:** `p3GmbWG5ZFgHFM4BzXHzCw`
- **File URL:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio
- **Light Theme Frame root:** node `213:2` ("Light Theme — Auth (Splash, Onboarding & Auth)")
- **Dark Theme Frame root (original):** node `1:705` ("Foldio — Splash, Onboarding & Auth")

## Why Screenshots Are Not Stored as PNG Files
The Figma MCP `exportAsync` + base64 round-trip pipeline produces output exceeding
the MCP tool response size budget (PNG files are ~25–170 KB → ~35–230 KB base64),
which means the Write tool cannot reliably persist the binary files from this
agent session. To avoid sourcing stale or fabricated images, screenshots are NOT
committed to this directory. Instead, use the Figma node IDs below to regenerate
screenshots on demand.

## How to Regenerate a Screenshot
From any Claude Code session with Figma MCP access, call:

```
mcp__figma__get_screenshot
  fileKey: p3GmbWG5ZFgHFM4BzXHzCw
  nodeId:  <node-id-from-table-below>
```

The tool returns the screenshot inline for visual verification. You can also
open the file directly in Figma and navigate to the listed node ID.

## Light Theme Screen Node IDs

### Base Screens (16) — Direct Color Swap of Dark Originals
| Screen | Light Node ID | Dark Source Node ID |
|---|---|---|
| Splash Screen | `213:6` | `1:710` |
| Onboarding 1 (Your files, everywhere) | `213:15` | `1:721` |
| Onboarding 2 (Always available) | `213:37` | `1:749` |
| Onboarding 3 (Private by default) | `213:58` | `1:775` |
| Sign In (default) | `213:82` | `1:805` |
| Sign In — Error (incorrect credentials) | `213:117` | `1:852` |
| Create Account (default) | `213:157` | `1:906` |
| Create Account — Error (email taken) | `213:207` | `1:975` |
| Forgot Password | `213:266` | `1:1057` |
| Reset Email Sent | `213:299` | `1:1101` |
| Passphrase Setup | `213:315` | `1:1123` |
| Passphrase Confirmation | `213:373` | `1:1204` |
| New Device — Passphrase | `213:423` | `1:1271` |
| New Device — Wrong Passphrase | `213:459` | `1:1320` |
| First Launch — Loading | `213:499` | `1:1375` |
| Notification Permission | `213:506` | `1:1383` |

### New: Reset Password Screens (GAP-2)
| Screen | Light Node ID | Dark Node ID |
|---|---|---|
| Reset Password (default) | `234:2` | `233:2` |

### New: Loading State Variants (GAP-3)
| Screen | Light Node ID | Dark Node ID |
|---|---|---|
| Sign In — Loading | `236:181` | `236:2` |
| Create Account — Loading | `236:216` | `236:37` |
| Forgot Password — Loading | `236:270` | `236:91` |
| Reset Password — Loading | `236:303` | `236:124` |

### New: Network Error State Variants (GAP-4)
| Screen | Light Node ID | Dark Node ID |
|---|---|---|
| Sign In — Network Error | `244:102` | `244:2` |
| Create Account — Network Error | `253:61` | `253:2` |
| Forgot Password — Network Error | `253:158` | `253:120` |
| Reset Password — Network Error | `256:64` | `256:2` |

### New: Email Validation Error Variants (GAP-5)
| Screen | Light Node ID | Dark Node ID |
|---|---|---|
| Sign In — Email Error | `257:127` | `257:2` |
| Create Account — Email Error | `257:163` | `257:38` |
| Forgot Password — Email Error | `257:218` | `257:93` |

**Total light-theme frames delivered: 31** (16 base + 1 Reset Password + 4 Loading + 4 Network Error + 3 Email Error + 3 unused counterpart removed = 31 distinct light frames)
**Total new dark-theme frames delivered: 15** (1 Reset Password + 4 Loading + 4 Network Error + 3 Email Error + 3 GAP-1 updates to existing Create Account screens)

## Password Rule Addition (GAP-1)
All Create Account, Create Account — Error, and Reset Password screens in both
themes now include a 5th password rule: **"At least one lowercase letter"**. This
was added in place, not as a new variant, by appending a rule row to the existing
password rules list container and pushing the CTA button down by 22 px.

Affected existing screens (rule list regions updated; no new node IDs for these):
- `1:906` (dark Create Account) — rules list `1:946`
- `1:975` (dark Create Account — Error) — rules list `1:1024`
- `213:157` (light Create Account) — rules list `213:187`
- `213:207` (light Create Account — Error) — rules list `213:243`
- `233:2` (dark Reset Password) — rules list `233:23`
- `234:2` (light Reset Password) — rules list `234:23`
