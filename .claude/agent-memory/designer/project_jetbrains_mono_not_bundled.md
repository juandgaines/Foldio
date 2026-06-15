---
name: jetbrains-mono-not-bundled
description: Figma uses JetBrains Mono for code/path/caption text but no mono FontFamily is wired into FoldioTypography yet — reuse Inter labelMedium
metadata:
  type: project
---

Figma specs JetBrains Mono for code/path/caption captions (e.g. "ALL VERSIONS" header `1842:12434` = JetBrains Mono Regular 11px #8E8E9A). The project has **no JetBrains Mono FontFamily bundled** — `FoldioTypography.kt:11` says "Custom font families will be bundled as compose resources in a follow-up." There is no mono text style to bind to.

**Why:** recurring gap. Hit again 2026-06-15 (Version History "All versions" header). Same gap noted for JetBrains Mono in the W5'/file-versioning design passes.

**How to apply:** for mono-spec'd captions, reuse the existing `FoldioListSectionHeader` atom (Inter `labelMedium`, uppercases, `onSurfaceVariant`, 16dp padding) and record a MINOR deviation. Do NOT invent a one-off mono typography token per header. The real fix is a separate DS task: bundle JetBrains Mono + a `monoCaption` style, then retrofit all mono captions. File that follow-up rather than blocking the feature.
