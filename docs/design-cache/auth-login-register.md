# Design Cache: Auth Login & Register

## Figma Source
- **File:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio
- **Auth Frame:** Node `1:705` ("Foldio -- Splash, Onboarding & Auth")
- **Authentication Section:** Node `1:804` (row 2 in auth frame)
- **Frame IDs:**
  - Sign In Default: `1:805`
  - Sign In Error: `1:852`
  - Create Account Typing: `1:906`
  - Create Account Error (409): `1:975`
- **Direct links:**
  - Auth section: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-804
  - Sign In: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-805
  - Create Account: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-906

## Generated: 2026-04-09
## Updated: 2026-04-09 (Gap Fix Specs Added)
## Cache Status: FRESH -- Full implementation specs for GAP-1, GAP-3, GAP-4, GAP-5 included below

---

## Design Proof (Screenshots)

Screenshots captured from Figma via `get_screenshot` MCP tool on 2026-04-09.

| Screen | State | Figma Node | Description |
|---|---|---|---|
| Auth Section | All 4 screens | `1:804` | Overview of all login/register screens |
| Sign In | Default | `1:805` | Email + password fields, tab toggle, forgot password link |
| Sign In | Error (credentials) | `1:852` | Red error banner, red password border |
| Create Account | Typing (partial entry) | `1:906` | Password rules checklist (4 of 5, see GAP-1) |
| Create Account | Error (409 conflict) | `1:975` | Email error icon + "account already exists" |

> Verify designs at: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-804

---

## Design Tokens

### Colors Used

| Token | Value | Usage |
|---|---|---|
| Near Black | `#0F0F11` | Screen background |
| Dark Charcoal | `#1A1A1F` | Text field background, tab toggle background |
| Elevated Charcoal | `#222228` | Active tab background |
| Vivid Sky Blue | `#4F8EF7` | Primary CTA button, "Forgot password?" link, active field border |
| Clear Red | `#F24D4D` | Error banner fill (10% opacity), error border (30% opacity), error text, failed rule text |
| Vivid Green | `#23C55E` | Passed rule checkmark and text |
| Raycast Purple | `#9B6FEB` | App icon (folder_open) |
| Near White | `#F2F2F7` | Primary text (input values, wordmark, active tab text) |
| Muted Gray | `#8E8E9A` | Secondary text (labels, placeholder, inactive tab text, visibility icon) |
| Subtle Dark | `#2A2A32` | Text field border (default state) |
| White | `#FFFFFF` | Button text, home indicator |

### Typography Used

| Element | Font | Weight | Size | Color | Notes |
|---|---|---|---|---|---|
| App wordmark "Foldio" | Inter | ExtraBold (800) | 26dp | #F2F2F7 | Centered above form |
| Tab labels ("Sign In" / "Create Account") | Inter | Semi Bold (600) | 14dp | #F2F2F7 (active) / #8E8E9A (inactive) | In segmented toggle |
| Form labels ("EMAIL", "PASSWORD") | Inter | Medium (500) | 12dp | #8E8E9A | Uppercase, above fields |
| Field input text | Inter | Regular (400) | 15dp | #F2F2F7 | Inside text fields |
| Field placeholder | Inter | Regular (400) | 15dp | #8E8E9A | Dimmed when empty |
| Button label | Inter | Semi Bold (600) | 15dp | #FFFFFF | On blue button |
| Error banner text | Inter | Regular (400) | 13dp | #F24D4D | In error banner |
| "Forgot password?" link | Inter | Medium (500) | 13dp | #4F8EF7 | Below sign-in button |
| Password rule text | Inter | Regular (400) | 12dp | #23C55E (pass) / #F24D4D (fail) | Checklist items |
| Password rule icon | Material Symbols Outlined | Regular (400) | 13dp | #23C55E (check) / #F24D4D (close) | Before rule text |
| App icon (folder_open) | Material Symbols Outlined | Regular (400) | 44dp | #9B6FEB | Centered above wordmark |

### Spacing & Layout

| Dimension | Value | Usage |
|---|---|---|
| Screen width | 390dp | iPhone 14 Pro viewport |
| Screen height | 844dp | Full screen with corner radius 44dp |
| Horizontal padding | 24dp | All form elements inset from screen edges |
| Form element width | 342dp | All fields, buttons, toggles (390 - 2*24) |
| Top padding to icon | 72dp | Space from screen top to app icon |
| Icon to wordmark gap | 10dp | folder_open to "Foldio" |
| Header to tab toggle gap | 36dp | Wordmark to segmented control |
| Tab toggle to first field | 28dp | Segmented control to EMAIL label (or error banner) |
| Field label to input | 6dp | "EMAIL" label to input box |
| Email field to password section | 14dp | Between email input bottom and PASSWORD label |
| Password section to button | ~15dp | Last rule item to CTA button |
| Button to link | 14dp | CTA button to "Forgot password?" |

---

## Screens

### LoginScreen (Sign In)

- **Figma frame:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-805
- **Layout:** Column, no scroll needed (form fits within screen)
- **Components:**
  - App header: purple folder icon (44dp) + "Foldio" wordmark (Inter ExtraBold 26dp)
  - Segmented tab toggle: "Sign In" (active) / "Create Account" (inactive) -- navigates between login/register
  - Email text field: label "EMAIL" (uppercase) + bordered input field
  - Password text field: label "PASSWORD" (uppercase) + bordered input field with visibility toggle icon
  - Primary button: "Sign In" -- full-width blue CTA
  - Text link: "Forgot password?" -- blue text centered below button

#### States

**Default/Idle (1:805)**
- Tab toggle shows "Sign In" selected (elevated charcoal bg `#222228`)
- Email field with placeholder "philipp@example.com" or typed value
- Password field with dot-masked text + visibility_off icon
- Sign In button enabled (blue `#4F8EF7`)
- "Forgot password?" link below

**Error -- Invalid Credentials (1:852)**
- Error banner appears between tab toggle and email field
  - Background: `#F24D4D` at 10% opacity
  - Border: `#F24D4D` at 30% opacity, 1dp weight
  - Radius: 12dp
  - Height: 44dp
  - Text: "Incorrect email or password. Please try again." (Inter Regular 13dp, `#F24D4D`)
  - Dismiss button: "close" icon (18dp, `#F2F2F7`) on right side
- Password field border changes to red (`#F24D4D`)
- All other elements remain the same
- SPEC CRITICAL: Message does NOT reveal whether email or password was wrong (anti-enumeration)

**Loading (GAP-3 -- IMPLEMENTATION SPEC)**

Screen name: "Sign In -- Loading"

Duplicate Sign In Default (1:805) and apply these changes:
- **Button:** Keep bg `#4F8EF7` but set opacity to 0.6 on the entire button frame
  - Remove button text "Sign In"
  - Replace with a 20x20dp white circular progress indicator (stroke width 2dp) centered in button
  - Compose: `CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)`
- **Email field:** Reduce entire field opacity to 0.5, remove cursor/focus indicators
- **Password field:** Reduce entire field opacity to 0.5, remove cursor/focus indicators
- **"Forgot password?" link:** Reduce opacity to 0.5 (non-interactive)
- **Tab toggle:** Non-interactive (do not switch tabs during loading)
- **All other elements:** Same as default

Layout remains identical to Sign In Default -- same positions, spacing, etc. Only visual treatment changes.

Figma frame spec (if owner creates this):
- Name: "Sign In -- Loading"
- Position: Place to the right of Sign In -- Error (1:852), at x=836 within 1:804 container
- Size: 390x867dp (same as other screens)

**Network Error (GAP-4 -- IMPLEMENTATION SPEC)**

Screen name: "Sign In -- Network Error"

Duplicate Sign In Default (1:805) and add network error banner between tab toggle and email field:
- **Error banner** (identical structure to credential error on 1:852):
  - Position: x=24, y=73 (same position as credential error banner)
  - Width: 342dp, Height: 44dp
  - Background: `#F24D4D` at 10% opacity (rgba(242, 77, 77, 0.1))
  - Border: `#F24D4D` at 30% opacity (rgba(242, 77, 77, 0.3)), 1dp stroke
  - Radius: 12dp
  - Horizontal padding: 15dp left and right
  - Vertical centering of content
  - **Text:** "No internet connection. Check your connection and try again."
    - Font: Inter Regular 400, 13dp, `#F24D4D`
    - Left-aligned within banner
  - **Dismiss icon:** Material Symbols "close", 18dp, `#F2F2F7`
    - Right-aligned, vertically centered
- **Remaining elements shift down** by 58dp (44dp banner + 14dp gap):
  - Email field section: y shifts from 73 to 131
  - Password field section: y shifts from 155.5 to 213.5
  - Button: y shifts from 249 to 306
  - "Forgot password?" link: y shifts from 311 to 368

Figma frame spec (if owner creates this):
- Name: "Sign In -- Network Error"
- Position: Next to other Sign In variants in 1:804

**Email Validation Error (GAP-5 -- IMPLEMENTATION SPEC)**

Screen name: "Sign In -- Email Validation"

Duplicate Sign In Default (1:805) and modify the email field section:
- **Email field border:** Changes from `#2A2A32` to `#F24D4D` (1dp stroke)
- **Error icon inside field:** Material Symbols "error_outline", 18dp, `#F24D4D`
  - Position: right side of field at x=307, y=15 (same position as visibility toggle on password field)
- **Helper text below email field:**
  - Container: width 342dp, height 14.5dp
  - Gap between field bottom and helper: 6dp
  - Icon: Material Symbols "error_outline", 13dp, `#F24D4D`, positioned at left
  - Text: " Please enter a valid email address"
    - Font: Inter Regular 400, 12dp, `#F24D4D`
    - Position: 17dp from left (after icon + 4dp gap)
  - Pattern: Identical to the 409 error on Create Account (1:975, nodes 1:1007-1:1011)
- **Remaining elements shift down** by ~20.5dp (14.5dp helper + 6dp gap):
  - Password section: y shifts from 155.5 to 176
  - Button: y shifts from 249 to 269.5
  - "Forgot password?" link: y shifts from 311 to 331.5

Figma frame spec (if owner creates this):
- Name: "Sign In -- Email Validation"
- Position: Next to other Sign In variants in 1:804

---

### RegisterScreen (Create Account)

- **Figma frame:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-906
- **Layout:** Column, may scroll on small devices (password rules add height)
- **Components:**
  - Same app header as Login
  - Same segmented tab toggle with "Create Account" active
  - Email text field
  - Password text field with visibility toggle
  - Password rules checklist (5 items -- see GAP-1 for missing rule)
  - Primary button: "Create Account" -- full-width blue CTA

#### States

**Default/Typing (1:906) -- WITH GAP-1 FIX**
- Tab toggle shows "Create Account" selected
- Email field with placeholder "your@email.com"
- Password field with typed partial value "Pass1!" visible (not masked in this state -- user is typing)
- Password rules checklist below password field with live validation (ALL 5 RULES):
  - X (red close) "At least 9 characters" -- rule NOT met (Pass1! is 6 chars)
  - Check (green) "At least one lowercase letter" -- rule MET (Pass1! has 'a','s','s') -- **GAP-1 FIX: NEW RULE**
  - Check (green) "At least one uppercase letter" -- rule met
  - Check (green) "At least one digit" -- rule met
  - Check (green) "At least one special character" -- rule met

**GAP-1 Implementation Details (Lowercase Rule)**

The 5th rule "At least one lowercase letter" must be added to ALL password rule checklists in the app.

For screen 1:906 (Create Account Typing), add a new rule item:
- **Insert position:** Between "At least 9 characters" (1:947) and "At least one digit" (1:953)
  - This positions it as the 2nd rule in display order
- **New rule container:** Duplicate existing rule row (e.g., clone 1:953 structure)
  - Container: 342dp width, 14.5dp height
  - Icon frame: 13x13dp, positioned at (0, 0.75)
    - Icon: Material Symbols "check", 13dp, leading line-height 13dp
    - Color: `#23C55E` (PASSED -- "Pass1!" contains lowercase letters)
  - Text: " At least one lowercase letter"
    - Font: Inter Regular 400, 12dp, `#23C55E`
    - Position: x=19, y=0 (6dp gap after 13dp icon)
- **Rules container (1:946) grows:** Height increases from 73dp to ~92.5dp (add 14.5dp + 5dp spacing)
- **Password section (1:935) grows:** Height increases from 156.5dp to ~176dp
- **Button (1:971) shifts down:** y moves from 328 to ~348

For screen 1:975 (Create Account Error), apply same addition:
- **Insert position:** Between "At least 9 characters" (1:1025) and "At least one digit" (1:1031)
- Same structure as above, all green (password is valid in this state)
- Rules container (1:1024) grows from 73dp to ~92.5dp
- Password section (1:1013) grows from 155.5dp to ~175dp
- Button (1:1049) shifts down from 350.5 to ~370

**Canonical rule display order (for all screens with password rules):**
1. At least 9 characters
2. At least one lowercase letter
3. At least one uppercase letter
4. At least one digit
5. At least one special character

**Password Rules Checklist Spec (Reference):**
- Container: vertical layout, 5dp spacing between items
- Each rule item: icon (13dp) + text (Inter Regular 12dp)
- Passed rule: green check icon + green text (`#23C55E`)
- Failed rule: red close (X) icon + red text (`#F24D4D`)

**Error -- Account Exists / 409 (1:975)**
- Email field shows red error icon on right side (error_outline, `#F24D4D`)
- Below email field: error helper text "An account with this email already exists" (Inter Regular 12dp, `#F24D4D`) with error_outline icon prefix
- All password rules shown in green (password is valid) -- including the new lowercase rule
- Create Account button remains enabled (user may change email)

**Loading (GAP-3 -- IMPLEMENTATION SPEC)**

Screen name: "Create Account -- Loading"

Duplicate Create Account Typing (1:906) and apply:
- **Button (1:971):** Keep bg `#4F8EF7`, set opacity to 0.6
  - Remove "Create Account" text
  - Replace with 20x20dp white circular progress indicator (stroke width 2dp) centered
- **Email field:** Reduce opacity to 0.5
- **Password field:** Reduce opacity to 0.5
- **Password rules:** Keep visible but dimmed (opacity 0.7)
- **Tab toggle:** Non-interactive during loading

Figma frame spec:
- Name: "Create Account -- Loading"
- Position: After Create Account -- Error (1:975) in 1:804 container

**Network Error (GAP-4 -- IMPLEMENTATION SPEC)**

Screen name: "Create Account -- Network Error"

Duplicate Create Account Typing (1:906) and add network error banner:
- **Error banner:** Identical spec to "Sign In -- Network Error" (see Login states above)
  - Position: x=24, y=73 (between tab toggle and email field)
  - Width: 342dp, Height: 44dp
  - Background: `#F24D4D` at 10% opacity
  - Border: `#F24D4D` at 30% opacity, 1dp stroke
  - Radius: 12dp
  - Text: "No internet connection. Check your connection and try again." (Inter Regular 400, 13dp, `#F24D4D`)
  - Dismiss icon: Material Symbols "close", 18dp, `#F2F2F7`, right-aligned
- **All elements below banner shift down** by 58dp (44dp banner + 14dp gap)

Figma frame spec:
- Name: "Create Account -- Network Error"
- Position: After other Create Account variants in 1:804

**Email Validation Error (GAP-5 -- IMPLEMENTATION SPEC)**

Screen name: "Create Account -- Email Validation"

Duplicate Create Account Typing (1:906) and modify email field:
- **Email field border:** `#2A2A32` -> `#F24D4D`
- **Error icon in field:** Material Symbols "error_outline", 18dp, `#F24D4D`, right side (x=307, y=15)
- **Helper text below field:** Same pattern as 409 error (1:975, nodes 1:1007-1:1011)
  - Icon: "error_outline", 13dp, `#F24D4D`
  - Text: " Please enter a valid email address", Inter Regular 400, 12dp, `#F24D4D`
  - 6dp gap between field bottom and helper
- **Remaining elements shift down** to accommodate helper text

Figma frame spec:
- Name: "Create Account -- Email Validation"
- Position: After other Create Account variants in 1:804

---

## Component Specs

### App Header (Shared Login/Register)
- **Icon:** Material Symbols Outlined "folder_open", 44dp, `#9B6FEB`
- **Wordmark:** "Foldio", Inter ExtraBold 800, 26dp, `#F2F2F7`
- **Alignment:** Horizontally centered
- **Top padding:** 72dp from screen top to icon
- **Icon to wordmark gap:** 10dp

### Segmented Tab Toggle
- **Container:** width 342dp, height 45dp, bg `#1A1A1F`, radius 12dp, padding 4dp
- **Each tab:** width 167dp, height 37dp, radius 9dp
- **Active tab:** bg `#222228`, text `#F2F2F7`
- **Inactive tab:** bg transparent, text `#8E8E9A`
- **Tab text:** Inter Semi Bold 600, 14dp
- **Behavior:** Navigates between LoginScreen and RegisterScreen (preserving form state)

### Text Field
- **Container:** width 342dp, height 48dp
- **Background:** `#1A1A1F`
- **Border:** 1dp `#2A2A32` (default), `#4F8EF7` (focused), `#F24D4D` (error)
- **Radius:** 12dp
- **Input text:** Inter Regular 400, 15dp, `#F2F2F7`
- **Placeholder:** Inter Regular 400, 15dp, `#8E8E9A`
- **Internal padding:** 17dp left, 15dp top
- **Password toggle icon:** visibility_off / visibility, 18dp, `#8E8E9A`, positioned right 17dp from edge

### Field Label
- **Text:** Inter Medium 500, 12dp, `#8E8E9A`
- **Style:** Uppercase
- **Spacing:** 6dp below label to field

### Primary Button
- **Width:** 342dp (full form width)
- **Height:** 48dp
- **Background:** `#4F8EF7`
- **Radius:** 12dp
- **Text:** Inter Semi Bold 600, 15dp, `#FFFFFF`
- **Padding:** 15dp top/bottom, 24dp left/right
- **Disabled state:** Same layout, opacity reduced to ~0.6

### Error Banner
- **Width:** 342dp
- **Height:** 44dp
- **Background:** `#F24D4D` at 10% opacity
- **Border:** `#F24D4D` at 30% opacity, 1dp weight
- **Radius:** 12dp
- **Text:** Inter Regular 400, 13dp, `#F24D4D`
- **Dismiss icon:** Material Symbols "close", 18dp, `#F2F2F7`, right-aligned at 15dp from edge
- **Text padding:** 15dp left, 14dp top

### Password Rule Item
- **Layout:** Horizontal, icon + text
- **Icon container:** 13x13dp, positioned 1dp from top
- **Icon:** Material Symbols, 13dp
  - Pass: "check" icon, `#23C55E`
  - Fail: "close" icon, `#F24D4D`
- **Text:** Inter Regular 400, 12dp
  - Pass: `#23C55E`
  - Fail: `#F24D4D`
- **Icon to text gap:** 6dp
- **Rule-to-rule vertical spacing:** 5dp

### Field Error (below-field pattern from 409 state)
- **Icon:** Material Symbols "error_outline", 13dp, `#F24D4D`
- **Text:** Inter Regular 400, 12dp, `#F24D4D`
- **Spacing:** 6dp below field to error text
- **Field border:** Changes to `#F24D4D`
- **Inline field icon:** error_outline, 18dp, `#F24D4D`, right side of field

---

## Interaction Flows

### Login Flow
1. App launches -> check session -> no valid session -> show Login screen
2. User enters email + password -> taps "Sign In"
3. Button enters loading state (disabled + spinner)
4. On success: navigate to HomeScreen (or Onboarding if first install)
5. On 401 error: show error banner "Incorrect email or password. Please try again."
6. On network error: show error banner "No internet connection..."
7. User taps "Forgot password?" -> navigates to ForgotPasswordScreen
8. User taps "Create Account" tab -> navigates to RegisterScreen

### Register Flow
1. User on Login screen -> taps "Create Account" tab
2. User enters email
3. User types password -> rules validate in real-time:
   - Each rule shows green check or red X as characters are typed
   - Button should be disabled until all 5 rules pass AND email is non-empty
4. User taps "Create Account"
5. Button enters loading state
6. On success (201): navigate to Onboarding (first install) or HomeScreen
7. On 409 error: show email error with "An account with this email already exists"
8. On 400 validation error: show field-level errors
9. On network error: show error banner

---

## Gap Resolution Status

All gaps now have FULL IMPLEMENTATION SPECS in this document. Devs can implement directly from these specs.

| Gap | Description | Figma Status | Implementation Spec Status |
|---|---|---|---|
| GAP-1 | Missing "At least one lowercase letter" rule | PENDING Figma edit (read-only file) | RESOLVED -- Full spec in RegisterScreen > Default/Typing section |
| GAP-3 | No loading states for Sign In / Create Account | PENDING Figma edit | RESOLVED -- Full spec in each screen's Loading section |
| GAP-4 | No network error states | PENDING Figma edit | RESOLVED -- Full spec in each screen's Network Error section |
| GAP-5 | No email validation error states | PENDING Figma edit | RESOLVED -- Full spec in each screen's Email Validation section |

**Note:** The Figma file `p3GmbWG5ZFgHFM4BzXHzCw` is read-only for the designer agent (juandavidgaines@gmail.com). A file owner with edit access must create the actual Figma frames. The specs above provide exact node references, positions, dimensions, colors, and typography to reproduce faithfully.

**For the Figma file owner:** Each gap section above includes "Figma frame spec" notes with exact screen names and suggested positions within the parent containers.
