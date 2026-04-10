# Design Cache: Design System

## Figma Source
- **File:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=5-2
- **Frame IDs:**
  - Design System page: `5:2` (root of all design system definitions)
  - Color System: `5:15` (section "01 -- COLOR SYSTEM")
  - Typography: `5:269` (section "02 -- TYPOGRAPHY")
  - Shape Language & Spacing: `5:437` (section "03 -- SHAPE LANGUAGE & SPACING")
- **App Screen Pages:**
  - Splash, Onboarding & Auth: `1:705` (login, register, onboarding, password reset, passphrase, permissions)
  - Home Screen: `7:2`
  - Files Browser: `8:2`
  - Search: `9:2`
  - Recents: `10:2`
  - Sync Tab: `11:2`
  - Dialogs & Edge Cases: `12:2`
  - Settings & Offline: `14:2`
  - Camera & Upload: `16:2`
  - File Preview & Detail: `17:2`
- **Direct links:**
  - Design System: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=5-2
  - Colors: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=5-15
  - Typography: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=5-269
  - Shape & Spacing: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=5-437

## Generated: 2026-04-09
## Cache Status: VERIFIED -- Figma designs fetched, tokens extracted, deviations documented

---

## Design Proof (Screenshots)

Screenshots captured from Figma via `get_screenshot` MCP tool on 2026-04-09.

| Screen | State | Figma Node | Description |
|---|---|---|---|
| Design System Page | Full overview | `5:2` | Complete design system: colors, typography, shapes, spacing |
| Color System | All palettes | `5:15` | Semantic colors, dark surfaces, light surfaces |
| Typography | All styles | `5:269` | Inter headings/body + JetBrains Mono metadata |
| Shape & Spacing | All shapes | `5:437` | Corner radii, spacing grid (4dp base) |
| Home Screen | All states | `7:2` | Phone portrait (synced, active, offline), landscape, tablet |
| Files Browser | All states | `8:2` | List/grid view, context menu, multi-select, empty, error |
| Search | All states | `9:2` | Default, typing, no results, search everywhere, tablet |
| Recents | All states | `10:2` | Populated, empty, tablet portrait/landscape |
| Sync Tab | All states | `11:2` | Idle, active, waiting, conflicts+failed, all sections, tablet |
| Dialogs | All types | `12:2` | Delete, storage full, new folder, passphrase, notifications |
| Settings | All states | `14:2` | Main, change password, offline files, sign out, delete account |
| Camera & Upload | All flows | `16:2` | Permission, take photo, scan, upload progress, folder picker |
| File Preview | All types | `17:2` | Image, video, PDF, unsupported, detail sheet, loading |

> To re-capture: use `get_screenshot(nodeId="<node>", fileKey="p3GmbWG5ZFgHFM4BzXHzCw")`
> Verify designs at: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=5-2

---

## Design Tokens (Figma-Verified)

### Color Tokens

The Figma design system uses a CUSTOM palette that differs significantly from the Material 3 Slate/Blue palette currently in code. The Figma palette is darker-toned, uses Inter + JetBrains Mono fonts, and has unique semantic names.

#### Semantic Colors (Shared across Light/Dark)

| Figma Name | Hex | Usage | Implementation Status |
|---|---|---|---|
| Vivid Sky Blue | `#4F8EF7` | Primary CTA, Upload, Sync | DEVIATION: Code uses `#2563EB` (light) / `#60A5FA` (dark) |
| Vivid Green | `#23C55E` | Success, Synced | NOT IMPLEMENTED (no success color in code) |
| Warm Amber | `#F5A623` | Conflict, Warning | NOT IMPLEMENTED (no warning color in code) |
| Clear Red | `#F24D4D` | Error, Failed, Destructive | DEVIATION: Code uses `#DC2626` (light) / `#F87171` (dark) |
| Raycast Purple | `#9B6FEB` | Encryption, App Icon | DEVIATION: Code uses `#7C3AED` (light) / `#A78BFA` (dark) |
| Neutral Gray | `#6B7280` | Offline, Unavailable | NOT IMPLEMENTED (no offline status color in code) |

#### Dark Theme -- Surfaces & Text

| Figma Name | Hex | Usage | Implementation Status |
|---|---|---|---|
| Near Black | `#0F0F11` | App Background | DEVIATION: Code uses `#0F172A` |
| Dark Charcoal | `#1A1A1F` | Cards, Sheets, Nav | DEVIATION: Code uses `#1E293B` |
| Elevated Charcoal | `#222228` | Dialogs, Overlays | NOT MAPPED (no surfaceContainerHigh in code) |
| Near White | `#F2F2F7` | Text Primary (dark) | DEVIATION: Code uses `#F1F5F9` |
| Muted Gray | `#8E8E9A` | Text Secondary (dark) | DEVIATION: Code uses `#94A3B8` |
| Subtle Dark | `#2A2A32` | Dividers, Borders | DEVIATION: Code uses `#334155` (outlineVariant) / `#475569` (outline) |

#### Light Theme -- Surfaces & Text

| Figma Name | Hex | Usage | Implementation Status |
|---|---|---|---|
| Off White | `#F8F8FA` | App Background | DEVIATION: Code uses `#FAFAFA` |
| White | `#FFFFFF` | Cards, Sheets, Nav | MATCH |
| Light Elevated | `#F0F0F5` | Dialogs, Overlays | NOT MAPPED |
| Near Black | `#0F0F11` | Text Primary (light) | DEVIATION: Code uses `#0F172A` |
| Muted Dark | `#6B6B7A` | Text Secondary (light) | DEVIATION: Code uses `#475569` |
| Subtle Light | `#E4E4EA` | Dividers, Borders | DEVIATION: Code uses `#E2E8F0` (outlineVariant) / `#CBD5E1` (outline) |

### Typography Tokens (Figma-Verified)

The Figma type system uses **Inter** (UI headings/body) and **JetBrains Mono** (file paths, metadata, code). The implementation uses platform default (no custom font family specified).

#### Inter -- UI Headings & Body

| Figma Role | Weight | Size | Tracking | Closest M3 Token | Implementation Status |
|---|---|---|---|---|---|
| Display / Onboarding | ExtraBold (800) | 32dp | -0.5 | `headlineLarge` (32sp SemiBold) | DEVIATION: weight 800 vs 600, tracking differs |
| App Wordmark | ExtraBold (800) | 26dp | -0.5 | `headlineMedium` (28sp SemiBold) | DEVIATION: size 26 vs 28, weight 800 vs 600 |
| Screen Title | ExtraBold (800) | 24dp | 0 | `headlineSmall` (24sp SemiBold) | DEVIATION: weight 800 vs 600 |
| Section Heading | Bold (700) | 20dp | 0 | `titleLarge` (22sp SemiBold) | DEVIATION: size 20 vs 22, weight 700 vs 600 |
| Dialog Title | Bold (700) | 17dp | 0 | `titleMedium` (16sp Medium) | DEVIATION: size 17 vs 16, weight 700 vs 500 |
| List Item / Button Label | SemiBold (600) | 15dp | 0 | `labelLarge` (14sp Medium) | DEVIATION: size 15 vs 14, weight 600 vs 500 |
| Body / Subtitle | Medium (500) | 15dp | 0 | `bodyLarge` (16sp Normal) | DEVIATION: size 15 vs 16, weight 500 vs 400 |
| Secondary Body | Medium (500) | 14dp | 0 | `bodyMedium` (14sp Normal) | DEVIATION: weight 500 vs 400 |
| Dialog Body / Caption | Regular (400) | 13dp | 0 | `bodySmall` (12sp Normal) | DEVIATION: size 13 vs 12 |
| Form Label | Medium (500) | 12dp | +0.04em, uppercase | `labelMedium` (12sp Medium) | PARTIAL: size matches, tracking differs, uppercase not enforced |
| Nav Label | Medium (500) | 10dp | 0 | `labelSmall` (11sp Medium) | DEVIATION: size 10 vs 11 |

#### JetBrains Mono -- File Paths, Metadata & Code

| Figma Role | Weight | Size | Closest M3 Token | Implementation Status |
|---|---|---|---|---|
| Filename | Medium (500) | 15dp | N/A | NOT IMPLEMENTED: No mono font in code |
| File Path / Breadcrumb | Regular (400) | 12dp | N/A | NOT IMPLEMENTED: No mono font in code |
| Metadata / Size / Date | Regular (400) | 12dp | N/A | NOT IMPLEMENTED: No mono font in code |

### Spacing Tokens (Figma-Verified)

The Figma spacing grid uses a **4dp base** with these specific values: 4, 8, 12, 16, 24, 32, 48, 64.

| Figma Value | FoldioSpacing Token | Status |
|---|---|---|
| 4dp | `xs` (4dp) | MATCH |
| 8dp | `sm` (8dp) | MATCH |
| 12dp | (no token) | MISSING: Figma has 12dp, code skips from 8 to 16 |
| 16dp | `md` (16dp) | MATCH |
| 24dp | `lg` (24dp) | MATCH |
| 32dp | `xl` (32dp) | MATCH |
| 48dp | (no token) | MISSING: Figma has 48dp |
| 64dp | (no token) | MISSING: Figma has 64dp |

### Shape Tokens (Figma-Verified)

| Element | Figma Radius | Implementation Status |
|---|---|---|
| Cards / Dialogs | 24dp | NOT SPECIFIED in code (uses M3 defaults) |
| Buttons / Inputs | 12dp | DEVIATION: Code uses M3 default (20dp fully rounded for Button) |
| Chips / Badges | Pill (fully rounded) | MATCH with M3 default |
| FAB | 16dp | NOT IMPLEMENTED |
| Grid Cards | 16dp | NOT IMPLEMENTED |
| Thumbnails | 8dp | NOT IMPLEMENTED |

---

## Screens

### Design System Overview (Page 5:2)
- **Figma frame:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=5-2
- **Layout:** Single page with all design tokens, organized in sections
- **Sections:**
  - 01 -- Color System (node `5:15`)
  - 02 -- Typography (node `5:269`)
  - 03 -- Shape Language & Spacing (node `5:437`)
  - Followed by app component patterns and screen designs

---

## Component Specs (Figma-Verified)

### Buttons (from Figma)
- **Shape:** 12dp corner radius (NOT M3 default 20dp fully rounded)
- **Primary button color:** `#4F8EF7` (Vivid Sky Blue) on dark bg
- **Button label:** Inter SemiBold 14px, white
- **Height:** ~48dp (consistent with code)
- **Width:** Varies per context (not always fullMaxWidth -- dialogs use inline buttons)
- **Destructive button color:** `#F24D4D` (Clear Red) -- visible in dialogs (node 12:2)
  - Red background `#F24D4D` with white text, 12dp radius
- **Secondary/Ghost buttons:** Seen in dialogs as "Cancel" with outline or text-only style
- **States observed in screens:**
  - Default filled blue button ("Allow", "Save", "Upload", "Confirm")
  - Destructive filled red button ("Delete", "Sign out", "Delete account")
  - Outlined/text button ("Cancel", "Not now", "Retake")
  - Disabled state (not explicitly shown but implied by M3)

### Text Fields (from Figma screens)
- **Style observed:** Dark-themed fields with subtle borders (`#2A2A32` border)
- **Background:** Slightly elevated from page bg (`#1A1A1F` or similar)
- **Label position:** Above field as uppercase form label (Inter 500, 12dp, +0.04em tracking)
- **Text color:** Near White `#F2F2F7`
- **Placeholder color:** Muted Gray `#8E8E9A`
- **Corner radius:** 12dp (from shape language -- buttons/inputs)
- **Password fields:** Seen in "Change Password" screen with visibility toggle
- **Search field:** Rounded filled style with blue accent border when active
- **Error state:** Red border + red helper text below (visible in password validation)
- **Implementation deviation:** Code uses `OutlinedTextField` with M3 defaults (4dp radius), Figma shows 12dp radius custom-styled fields

### Scaffold / Screen Layout (from Figma screens)
- **Top bar:** "Foldio" wordmark with user avatar (right), no standard M3 TopAppBar
- **Navigation:** Bottom nav with 5 items (Home, Files, Recents, Sync, Settings)
  - Icons: Material Symbols Outlined
  - Active: `#4F8EF7` (Vivid Sky Blue) with label
  - Inactive: `#8E8E9A` (Muted Gray) without label
- **Status bar area:** Handled, content below status bar
- **Tablet:** Side rail navigation (portrait) or expanded drawer (landscape)

### Dialogs (from node 12:2)
- **Corner radius:** 24dp (from shape language -- cards/dialogs)
- **Background:** Elevated Charcoal `#222228`
- **Title:** Bold 17dp (Dialog Title style)
- **Body:** Regular 13dp (Dialog Body style), Muted Gray color
- **Buttons:** Inline, side-by-side ("Cancel" + "Delete"/"Confirm")
  - Cancel: Ghost/outline style
  - Confirm/Destructive: Filled blue or red, 12dp radius
- **Types observed:**
  - Delete confirmation (single + batch)
  - Storage full warning
  - New Folder creation
  - Clear cache confirmation
  - Resolve conflict dialog (with version comparison)

### State Components (from Figma screens)
- **Loading:** Centered icon with text below (e.g., cloud icon + "Loading preview...")
- **Error:** Centered illustration/icon + error message + "Retry" button
  - Example from Files (8:2): Cloud error icon + "Couldn't load files" + "Check your connection..." + blue Retry button
- **Empty:** Centered icon + message + sometimes CTA
  - Example from Recents (10:2): Clock icon + "No recent files yet"
  - Example from Files (8:2): Folder icon + "This folder is empty" + "Add files using the + button below"

### Bottom Navigation
- **5 tabs:** Home, Files, Recents, Sync, Settings
- **Active indicator:** Blue color `#4F8EF7` + filled icon + text label
- **Inactive:** Gray `#8E8E9A` + outlined icon + no label
- **Background:** Dark Charcoal `#1A1A1F`

---

## Interaction Flows (from Figma screens)

### Home Screen Flow (7:2)
1. Three states: All synced, Active sync ("Syncing 3 items..."), Offline ("You're offline -- showing cached files")
2. Storage card + Sync status card at top
3. "Recent" section with "See all" link -> Recents tab
4. Thumbnail grid + file list below

### File Browser Flow (8:2)
1. List view (default) and Grid view toggle
2. Context menu on long-press: Rename, Move, Copy, Download, Share, Delete
3. Breadcrumb navigation at top
4. Multi-select mode with count header ("4 selected")
5. Error state with retry
6. Empty folder state with illustration

### Search Flow (9:2)
1. Search field with scope chips ("Searching in Projects" / "Search everywhere")
2. Typing -> results update in real-time
3. "No results" empty state
4. Results show file icon + name + path

### Sync Flow (11:2)
1. Idle: "Everything is up to date" with cloud check icon
2. Active: Transfer list with progress bars + cancel buttons
3. Conflicts: Red badge, conflict list items
4. Failed: Upload failed items with "Retry" buttons
5. Conflict resolution dialog: Side-by-side version comparison + "Keep Mine" / "Use Server"

### Dialog Flow (12:2)
1. Confirmation dialogs: Two-button layout (Cancel + Action)
2. New Folder: Text input + Create button with validation
3. Passphrase: Multi-step with validation feedback

---

## Major Deviations: Figma vs Implementation

These are verified differences between the Figma source of truth and the current codebase.

### CRITICAL -- Color Palette Mismatch

| Token Role | Figma | Code (Light) | Code (Dark) | Severity |
|---|---|---|---|---|
| Primary | `#4F8EF7` | `#2563EB` | `#60A5FA` | HIGH |
| Error | `#F24D4D` | `#DC2626` | `#F87171` | HIGH |
| Tertiary/Accent | `#9B6FEB` | `#7C3AED` | `#A78BFA` | MEDIUM |
| Background (dark) | `#0F0F11` | N/A | `#0F172A` | HIGH |
| Surface (dark) | `#1A1A1F` | N/A | `#1E293B` | HIGH |
| Text primary (dark) | `#F2F2F7` | N/A | `#F1F5F9` | MEDIUM |
| Background (light) | `#F8F8FA` | `#FAFAFA` | N/A | LOW |
| Text primary (light) | `#0F0F11` | `#0F172A` | N/A | MEDIUM |

The code uses a Tailwind CSS Slate palette. The Figma design uses a custom near-black/charcoal palette with more neutral-toned grays (less blue).

### CRITICAL -- Missing Extended Colors

Figma defines these semantic colors with NO corresponding code tokens:
- **Success (Vivid Green `#23C55E`)** -- needed for sync status, file operations
- **Warning (Warm Amber `#F5A623`)** -- needed for conflicts, storage warnings
- **Offline (Neutral Gray `#6B7280`)** -- needed for offline status indicators

### HIGH -- Typography Mismatch

1. Figma specifies **Inter** font family explicitly; code uses platform default (Roboto/SF Pro)
2. Figma uses **ExtraBold (800)** for display/titles; code uses Bold (700) or SemiBold (600)
3. Figma uses **JetBrains Mono** for filenames, paths, metadata; code has no monospace font
4. Figma type sizes are non-standard (32, 26, 24, 20, 17, 15, 14, 13, 12, 10dp); code uses M3 standard scale (57, 45, 36, 32, 28, 24, 22, 16, 14, 12, 11sp)

### HIGH -- Button Corner Radius

Figma specifies **12dp radius** for buttons. Code uses M3 `Button` default which is fully rounded (20dp). This creates a significantly different visual appearance.

### MEDIUM -- Spacing Grid Gap

Figma includes **12dp, 48dp, 64dp** spacing values. Code only has xs(4), sm(8), md(16), lg(24), xl(32).

### MEDIUM -- Text Field Style

Figma shows custom dark-styled fields with 12dp radius and uppercase labels. Code uses standard M3 `OutlinedTextField` with 4dp radius.

### LOW -- FoldioScaffold Missing Snackbar Support
Unchanged from prior analysis.

### Previously Reported Deviations (Still Valid)

- DEV-01: FoldioScaffold missing snackbar support (HIGH)
- DEV-02: Text fields use String state instead of TextFieldState (MEDIUM)
- DEV-05: FoldioEmptyState missing illustration and CTA (MEDIUM -- now confirmed by Figma showing icon + text + CTA)
- DEV-06: No extended/custom colors (MEDIUM -- now CRITICAL, Figma clearly defines success/warning/offline)
- DEV-07: Missing TertiaryButton/TextButton (MEDIUM)
- DEV-08: No ConfirmationDialog component (HIGH -- Figma shows multiple dialog patterns)
- DEV-09: No BottomSheet component (MEDIUM)
- DEV-10: No FAB component (MEDIUM -- Figma shows FAB with 16dp radius)

---

## Recommended Fix Priority

### P0 -- Must fix before feature development
1. **Update color palette** to match Figma values (all colors are wrong)
2. **Add extended colors** (success, warning, offline)
3. **Set button corner radius** to 12dp
4. **Add Inter font family** (or verify acceptable platform equivalent with design review)

### P1 -- Fix during feature development
5. **Add JetBrains Mono** for file/path/metadata typography
6. **Add missing spacing tokens** (12dp, 48dp, 64dp)
7. **Create ConfirmationDialog** component matching Figma dialog specs
8. **Update text field styling** to match Figma (12dp radius, dark custom style)
9. **Add snackbar support** to FoldioScaffold

### P2 -- Fix when the related feature is built
10. **Create FAB component** (16dp radius, 56x56dp)
11. **Create BottomSheet component**
12. **Add TertiaryButton/TextButton** variant
13. **Enhance FoldioEmptyState** with icon + CTA pattern
14. **Add bottom navigation** component
15. **Add file type icon** system (colored icons per file type)

---

## Next Steps

1. Get design review signoff on whether to adopt Figma palette exactly or negotiate adjustments
2. After palette decision, update `FoldioColors.kt` with verified Figma values
3. Update `FoldioTypography.kt` to include Inter and JetBrains Mono fonts
4. Add 12dp corner radius shape system
5. Create missing components (dialog, FAB, bottom sheet, bottom nav)
6. Set up Code Connect mappings after components match Figma designs
