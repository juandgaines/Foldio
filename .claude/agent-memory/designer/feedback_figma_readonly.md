---
name: Figma File is Read-Only
description: The Foldio Figma file (p3GmbWG5ZFgHFM4BzXHzCw) is read-only for the designer agent; cannot create/clone/modify frames
type: feedback
---

The Figma file at fileKey `p3GmbWG5ZFgHFM4BzXHzCw` returns "Can't call X in read-only mode" for all write operations (createPage, clone, insert). The authenticated user (juandavidgaines@gmail.com) has read access but not edit access.

**Why:** Likely the file is owned by the PL Coding team and the user's seat does not have editor permissions on this specific file, or the file has viewer-only sharing settings.

**How to apply:** When tasked with creating/updating Figma screens, document all specs in design cache markdown files instead of modifying Figma directly. Provide exact measurements, colors, typography, and layout specs so devs can implement without Figma access. Note gaps that need a file owner with edit access to resolve.
