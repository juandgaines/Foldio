# Design Cache: Auth Onboarding & Password Reset

## Figma Source
- **File:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio
- **Auth Frame:** Node `1:705` ("Foldio -- Splash, Onboarding & Auth")
- **Frame IDs:**
  - Splash Screen: `1:710`
  - Onboarding Step 1: `1:721`
  - Onboarding Step 2: `1:749`
  - Onboarding Step 3: `1:775`
  - Forgot Password: `1:1057`
  - Reset Email Sent: `1:1101`
  - Reset Password (new password entry): NOT IN FIGMA -- see GAP-2
- **Direct links:**
  - Onboarding section: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-709
  - Recovery section: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-1056

## Generated: 2026-04-09
## Updated: 2026-04-09 (Gap Fix Specs Added)
## Cache Status: FRESH -- Full implementation specs for GAP-2, GAP-3, GAP-4, GAP-5 included below

---

## Design Proof (Screenshots)

Screenshots captured from Figma via `get_screenshot` MCP tool on 2026-04-09.

| Screen | State | Figma Node | Description |
|---|---|---|---|
| Splash & Onboarding | All 4 screens | `1:709` | Splash + 3 onboarding steps overview |
| Splash | Default | `1:710` | Purple folder icon centered on dark bg |
| Onboarding 1 | Default | `1:721` | "Your files, everywhere" + device illustration |
| Onboarding 2 | Default | `1:749` | "Always available" + cloud illustration |
| Onboarding 3 | Default | `1:775` | "Private by default" + encryption illustration |
| Password Recovery | All screens | `1:1056` | Forgot password + email sent + passphrase setup |
| Forgot Password | Default | `1:1057` | Email input + "Send reset link" |
| Reset Email Sent | Success | `1:1101` | "Check your email" confirmation |

> Verify designs at: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-705

---

## Design Tokens

### Colors Used

| Token | Value | Usage |
|---|---|---|
| Near Black | `#0F0F11` | Screen background (all screens) |
| Vivid Sky Blue | `#4F8EF7` | CTA buttons, active page dot, "Back to sign in" link, email icon bg, focused field border |
| Raycast Purple | `#9B6FEB` | Splash screen folder icon |
| Near White | `#F2F2F7` | Headings, input text, status bar icons, back arrow |
| Muted Gray | `#8E8E9A` | Body text, Skip button, inactive page dots matches `#2A2A32` |
| Subtle Dark | `#2A2A32` | Inactive page dots, field borders |
| Dark Charcoal | `#1A1A1F` | Text field background |
| White | `#FFFFFF` | Button text, home indicator |

### Typography Used

| Element | Font | Weight | Size | Color | Notes |
|---|---|---|---|---|---|
| Onboarding heading | Inter | ExtraBold (800) | 28dp | #F2F2F7 | Multi-line allowed |
| Onboarding body | Inter | Regular (400) | 15dp | #8E8E9A | Below heading |
| Onboarding button | Inter | Semi Bold (600) | 15dp | #FFFFFF | "Next" / "Get Started" |
| "Skip" link | Inter | Medium (500) | 14dp | #8E8E9A | Top right |
| Reset heading | Inter | ExtraBold (800) | 26dp | #F2F2F7 | "Reset your password" |
| Reset body | Inter | Regular (400) | 14dp | #8E8E9A | Description below heading |
| Form label | Inter | Medium (500) | 12dp | #8E8E9A | "EMAIL" uppercase |
| Field text | Inter | Regular (400) | 15dp | #F2F2F7 | Input value |
| Button text | Inter | Semi Bold (600) | 15dp | #FFFFFF | "Send reset link" |
| Email sent heading | Inter | ExtraBold (800) | 24dp | #F2F2F7 | "Check your email" |
| Email sent body | Inter | Regular (400) | 14dp | #8E8E9A | Description |
| Email sent bold | Inter | Semi Bold (600) | 14dp | #F2F2F7 | Email address (bold within body) |
| "Back to sign in" | Inter | Medium (500) | 14dp | #4F8EF7 | Text link |
| Back arrow icon | Material Symbols | Regular (400) | 22dp | #F2F2F7 | "arrow_back" |

---

## Screens

### SplashScreen

- **Figma frame:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-710
- **Layout:** Centered content on full-screen dark background
- **Components:**
  - Purple folder icon: Material Symbols "folder_open", 44dp (estimated), `#9B6FEB`, centered
- **Background:** `#0F0F11`
- **Behavior:** Brief display during app initialization, then transitions to either Onboarding (first install) or Login (returning user)

---

### OnboardingScreen

- **Figma frames:** 
  - Step 1: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-721
  - Step 2: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-749
  - Step 3: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-775
- **Layout:** Full screen, illustration top, content bottom
- **Background:** `#0F0F11`
- **Screen size:** 390x844dp (iPhone 14 Pro)

#### Structure (Top to Bottom)

1. **Skip button** -- top right, positioned at y=58, right margin ~24dp
   - Text: "Skip", Inter Medium 500, 14dp, `#8E8E9A`
   - Navigates directly to Login screen

2. **Illustration area** -- centered, 390x380dp, starting at y=183
   - Step 1: File/folder device illustration (files syncing across phone, tablet, laptop)
   - Step 2: Cloud with offline bolt illustration (cloud with offline indicator)
   - Step 3: Lock/encryption illustration (padlock with AES-256-GCM label, security visual)
   - These are decorative illustrations using the app's brand colors (blue, green, purple)

3. **Content area** -- bottom section, starting at y=563
   - **Page dots:** Horizontal layout, 8dp gap between dots, centered
     - Active dot: 28x8dp, rounded pill (radius 4dp), `#4F8EF7`
     - Inactive dots: 8x8dp, circle (radius 4dp), `#2A2A32`
     - Step 1: [ACTIVE] [inactive] [inactive]
     - Step 2: [inactive] [ACTIVE] [inactive]
     - Step 3: [inactive] [inactive] [ACTIVE]
   - **Heading:** Inter ExtraBold 800, 28dp, `#F2F2F7`
     - Step 1: "Your files,\neverywhere" (multi-line)
     - Step 2: "Always available"
     - Step 3: "Private by default"
   - **Body text:** Inter Regular 400, 15dp, `#8E8E9A`
     - Step 1: "Sync seamlessly across all your devices, automatically."
     - Step 2: "Access your files even without an internet connection."
     - Step 3: "End-to-end encrypted. Your passphrase never leaves your device."
   - **CTA button:** Full-width (334dp), same style as other primary buttons
     - Steps 1-2: "Next" -- advances to next step
     - Step 3: "Get Started" -- navigates to Login screen
     - Button: bg `#4F8EF7`, radius 12dp, height 48dp, Inter Semi Bold 600, 15dp, white

4. **Home indicator** -- 134x5dp, white, radius 3dp, centered at y=831

#### Spec Compliance Notes
- **SPEC CRITICAL:** Onboarding is device-local (DataStore on Android / NSUserDefaults on iOS). Do NOT use `onboardingCompleted` from the server response.
- Show on every fresh install regardless of whether user has an existing account
- After completion (or skip), set device-local flag to prevent showing again on same device
- "Skip" is available on every step -- important for returning users on new devices

---

### ForgotPasswordScreen

- **Figma frame:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-1057
- **Layout:** Column, status bar + back button at top, form content below, CTA pinned to bottom
- **Background:** `#0F0F11`

#### Structure (Top to Bottom)

1. **Status bar** -- system status icons (clock, signal, wifi, battery)
   - Height: ~50dp, standard iOS status bar

2. **Back button** -- arrow_back icon, 22dp, `#F2F2F7`
   - Positioned: left 24dp, below status bar
   - Navigates back to Login screen

3. **Heading:** "Reset your password"
   - Inter ExtraBold 800, 26dp, `#F2F2F7`
   - Left-aligned, padding 24dp + 24dp (48dp from screen left)

4. **Body text:** "Enter your email and we'll send you a reset link."
   - Inter Regular 400, 14dp, `#8E8E9A`
   - Width: 284dp, wraps to 2 lines

5. **Email field section:**
   - Label: "EMAIL", Inter Medium 500, 12dp, `#8E8E9A`, uppercase
   - Field: 294dp wide, 48dp height, bg `#1A1A1F`, border `#2A2A32` (default) / `#4F8EF7` (focused), radius 12dp
   - Input: Inter Regular 400, 15dp, `#F2F2F7`
   - Note: Field is 294dp wide (not 342dp like login) due to larger left padding (48dp total)

6. **CTA button** -- pinned near bottom
   - "Send reset link", 294dp wide, 48dp height
   - bg `#4F8EF7`, radius 12dp, Inter Semi Bold 600, 15dp, white

#### States

**Default (1:1057)**
- Email field with example text "philipp@example.com"
- Button enabled

**Loading (GAP-3 -- IMPLEMENTATION SPEC)**

Screen name: "Forgot Password -- Loading"

Duplicate Forgot Password (1:1057) and apply:
- **Button (1:1097):** Keep bg `#4F8EF7`, set opacity to 0.6
  - Remove "Send reset link" text
  - Replace with 20x20dp white circular progress indicator (stroke width 2dp) centered
  - Compose: `CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)`
- **Email field:** Reduce opacity to 0.5, non-interactive
- **Back button:** Remains interactive (user can cancel by going back)

Figma frame spec:
- Name: "Forgot Password -- Loading"
- Position: After Forgot Password (1:1057) in 1:1056 container

**Success -- transitions to Reset Email Sent screen**

**Network Error (GAP-4 -- IMPLEMENTATION SPEC)**

Screen name: "Forgot Password -- Network Error"

Duplicate Forgot Password (1:1057) and add network error banner:
- **Error banner position:** Between body text (1:1086) and email field section (1:1089)
  - The body text ends at approximately y=122.59 (y=39.2 + h=43.39 within the content frame 1:1082 at y=80+16)
  - Insert banner at y=122.59 + 14dp gap = y=136.59 (within 1:1081 content frame)
- **Error banner specs:**
  - Width: 294dp (matches form width on this screen, not 342dp)
  - Height: 44dp
  - Background: `#F24D4D` at 10% opacity
  - Border: `#F24D4D` at 30% opacity, 1dp stroke
  - Radius: 12dp
  - Horizontal padding: 15dp
  - Text: "No internet connection. Check your connection and try again."
    - Font: Inter Regular 400, 13dp, `#F24D4D`
  - Dismiss icon: Material Symbols "close", 18dp, `#F2F2F7`, right-aligned
- **Email field section shifts down** by 58dp (44dp banner + 14dp gap)
- **Button remains at same absolute y position** (pinned near bottom)

Figma frame spec:
- Name: "Forgot Password -- Network Error"
- Position: After other Forgot Password variants in 1:1056

**Email Validation Error (GAP-5 -- IMPLEMENTATION SPEC)**

Screen name: "Forgot Password -- Email Validation"

Duplicate Forgot Password (1:1057) and modify email field:
- **Email field border:** Changes from `#2A2A32` to `#F24D4D`
- **Error icon in field:** Material Symbols "error_outline", 18dp, `#F24D4D`
  - Position: right side of field
- **Helper text below field:**
  - Container: width 294dp, height 14.5dp
  - Gap: 6dp below field to helper
  - Icon: Material Symbols "error_outline", 13dp, `#F24D4D`
  - Text: " Please enter a valid email address"
    - Font: Inter Regular 400, 12dp, `#F24D4D`
    - Position: 17dp from left
  - Pattern: Identical to 409 error on Create Account (1:975)

Figma frame spec:
- Name: "Forgot Password -- Email Validation"
- Position: After other Forgot Password variants in 1:1056

**SPEC CRITICAL:** The "Send reset link" action ALWAYS shows the "Check your email" success screen, even if the email does not exist. This prevents email enumeration (API always returns 204).

---

### ResetEmailSentScreen

- **Figma frame:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-1101
- **Layout:** Centered content, no form fields
- **Background:** `#0F0F11`

#### Structure

1. **Email icon** -- centered at y=293
   - Container: 76x76dp circle, bg `#4F8EF7`, radius 22dp
   - Icon: Material Symbols "mark_email_read", 36dp, white
   - Padding: 20dp all around

2. **Heading:** "Check your email"
   - Inter ExtraBold 800, 24dp, `#F2F2F7`
   - Centered, below icon

3. **Body text:** "We sent a reset link to **philipp@example.com**.\nIt may take a few minutes."
   - Line 1: Mixed style -- regular text `#8E8E9A` + bold email `#F2F2F7` (Inter Semi Bold 600, 14dp)
   - Line 2: Inter Regular 400, 14dp, `#8E8E9A`
   - Centered alignment

4. **"Back to sign in" link**
   - Inter Medium 500, 14dp, `#4F8EF7`
   - Centered, 41dp below body text
   - Navigates back to Login screen

#### Spec Notes
- This screen is shown regardless of whether the email exists -- anti-enumeration
- The email address shown is the one the user entered (passed from ForgotPasswordScreen)
- No retry or resend button in the current design (user can go back and re-submit)

---

### ResetPasswordScreen (GAP-2 -- FULL IMPLEMENTATION SPEC)

This screen is REQUIRED by spec but does not exist in Figma. It handles the deep link from the password reset email (`POST /auth/password-reset/confirm`).

**Figma frame:** NOT IN FIGMA (read-only file). Create as new frame in Password Recovery section (1:1056).

Figma frame spec (for file owner):
- Name: "Reset Password"
- Size: 390x867dp
- Position: Between Reset Email Sent (1:1101, x=418) and Passphrase Setup (1:1123, x=836)
  - Shift Passphrase Setup and Passphrase Confirmation right by 418dp to make room
  - Place at x=836 within 1:1056 container
- Background: `#0F0F11`, radius 44dp, same shadow as other screens

#### Layout (Top to Bottom, with exact Y positions)

**Reference:** Layout follows ForgotPassword (1:1057) for header, and PassphraseSetup (1:1123) for password fields + rules.

1. **Status bar** (y=0, height=50dp)
   - Same as ForgotPassword (1:1063 structure)
   - Clock "9:41" left, signal/wifi/battery icons right

2. **Back button** (y=50, height=30dp)
   - Container: x=24, width=342dp, height=30dp
   - Arrow icon: Material Symbols "arrow_back", 22dp, `#F2F2F7`
   - Positioned at x=24 within container (48dp from screen left), y=4 (vertically centered)
   - Hit area: 48x30dp minimum

3. **Heading + body** (y=80, within content frame)
   - Content frame: x=24, width=342dp
   - **Heading:** "Set new password"
     - Font: Inter ExtraBold 800, 26dp, `#F2F2F7`
     - Left-aligned within 294dp text area (x=24 within content frame)
     - Approximate height: 31dp
   - **Gap:** 8dp between heading and body
   - **Body:** "Enter your new password below."
     - Font: Inter Regular 400, 14dp, `#8E8E9A`
     - Width: 294dp, left-aligned
     - Approximate height: 22dp

4. **New Password field section** (y starts at ~155dp from content frame top)
   - **Label:** "NEW PASSWORD"
     - Font: Inter Medium 500, 12dp, `#8E8E9A`, uppercase
     - Width: 342dp, height: 14.5dp
   - **Gap:** 6dp between label and field
   - **Field:** 342dp x 48dp
     - Background: `#1A1A1F`
     - Border: `#2A2A32` (default), `#4F8EF7` (focused), 1dp stroke
     - Radius: 12dp
     - Internal padding: 17dp left, 15dp top
     - Input text: Inter Regular 400, 15dp, `#F2F2F7` (masked as dots by default)
     - Placeholder: Inter Regular 400, 15dp, `#8E8E9A`, text "Enter new password"
     - **Visibility toggle:** Material Symbols "visibility_off", 18dp, `#8E8E9A`
       - Position: right side at (307, 15) within field
       - Toggles between "visibility" and "visibility_off"
   - **Gap:** 10dp between field and rules checklist

5. **Password rules checklist** (below new password field)
   - Container: width 342dp, vertical layout, 5dp spacing between items
   - **5 rule items** (canonical order):
     1. "At least 9 characters"
     2. "At least one lowercase letter" (GAP-1 rule)
     3. "At least one uppercase letter"
     4. "At least one digit"
     5. "At least one special character"
   - Each rule: 342dp x 14.5dp
     - Icon: Material Symbols, 13dp, at (0, 0.75)
       - Passed: "check", `#23C55E`
       - Failed: "close", `#F24D4D`
     - Text: Inter Regular 400, 12dp, at x=19 (6dp gap after icon)
       - Passed: `#23C55E`
       - Failed: `#F24D4D`
   - Total rules height: 5 * 14.5dp + 4 * 5dp = 92.5dp

6. **Confirm Password field section** (below rules, ~12dp gap)
   - **Label:** "CONFIRM PASSWORD"
     - Font: Inter Medium 500, 12dp, `#8E8E9A`, uppercase
     - Width: 342dp, height: 14.5dp
   - **Gap:** 6dp between label and field
   - **Field:** 342dp x 48dp (same specs as new password field)
     - Placeholder: "Confirm new password"
     - Visibility toggle on right
   - **Gap:** 6dp between field and match indicator

7. **Password match indicator** (below confirm field)
   - Container: 342dp x 14.5dp
   - Pattern from PassphraseSetup (1:1187-1:1191):
     - **Match:** Icon "check_circle" (13dp, `#23C55E`) + " Passwords match" (Inter Regular 400, 12dp, `#23C55E`)
     - **Mismatch:** Icon "close" (13dp, `#F24D4D`) + " Passwords do not match" (Inter Regular 400, 12dp, `#F24D4D`)
     - **Empty (confirm not yet typed):** Hide indicator

8. **CTA button** (pinned near bottom area, ~y=674)
   - x=24, width=342dp, height=48dp
   - Background: `#4F8EF7`
   - Radius: 12dp
   - Text: "Reset Password", Inter Semi Bold 600, 15dp, `#FFFFFF`, centered
   - Padding: 15dp vertical, 24dp horizontal
   - **Disabled state:** Same button with opacity 0.4 (disabled until all 5 rules pass AND passwords match)

9. **Home indicator** (y=831)
   - 134x5dp, `rgba(255,255,255,0.3)`, radius 3dp, centered at x=128

#### States (Separate Figma Frames)

**State 1: Default/Empty**
- Screen name: "Reset Password"
- All fields empty (showing placeholders)
- All 5 rules shown with red "close" icon + red text
- No match indicator visible
- Button DISABLED (opacity 0.4)

**State 2: Typing (Partial)**
- Screen name: "Reset Password -- Typing"
- New password field focused (blue border `#4F8EF7`)
- Example typed text: "MyPass1" (visible, not masked -- user is typing)
- Rules validating in real-time:
  - X (red) "At least 9 characters" -- NOT met (7 chars)
  - Check (green) "At least one lowercase letter" -- met
  - Check (green) "At least one uppercase letter" -- met
  - Check (green) "At least one digit" -- met
  - X (red) "At least one special character" -- NOT met
- Confirm field still empty
- Button DISABLED (opacity 0.4)

**State 3: Valid (All Rules Met, Passwords Match)**
- Screen name: "Reset Password -- Valid"
- New password: masked dots (12+ chars)
- All 5 rules green with check icons
- Confirm password: masked dots
- Match indicator: green check_circle + "Passwords match"
- Button ENABLED (full opacity, `#4F8EF7`)

**State 4: Loading (GAP-3)**
- Screen name: "Reset Password -- Loading"
- Same as Valid state but:
  - Button opacity 0.6, text replaced with 20x20dp white progress indicator
  - Both fields reduced opacity 0.5
  - Back button remains interactive

**State 5: Error -- Expired/Invalid Token**
- Screen name: "Reset Password -- Token Error"
- Error banner at top of form content (between heading and first field):
  - Width: 342dp, Height: 44dp
  - Background: `#F24D4D` at 10% opacity
  - Border: `#F24D4D` at 30% opacity, 1dp stroke
  - Radius: 12dp
  - Text: "This reset link has expired or is invalid. Please request a new one."
    - Font: Inter Regular 400, 13dp, `#F24D4D`
  - Dismiss icon: "close", 18dp, `#F2F2F7`
- Form fields can be empty or filled
- Optionally include a "Request New Link" text link below the form
  - Font: Inter Medium 500, 14dp, `#4F8EF7`, centered
  - Navigates to ForgotPasswordScreen

**State 6: Network Error (GAP-4)**
- Screen name: "Reset Password -- Network Error"
- Same network error banner as other screens:
  - Text: "No internet connection. Check your connection and try again."
  - Same visual treatment (red bg 10%, border 30%, dismiss X)
- Position: between heading/body and first field
- All form content shifts down by 58dp

#### API Integration Notes
- Endpoint: `POST /auth/password-reset/confirm`
- Request body: `{ "token": "<from-deep-link>", "newPassword": "<user-input>" }`
- Success (204): Navigate to Login screen (optionally with success snackbar)
- 400 INVALID_TOKEN: Show "Token Error" state
- 400 VALIDATION_ERROR: Show password rule violations
- Network error: Show "Network Error" state

---

## Component Specs

### Page Dot Indicator (Onboarding)
- **Container:** Horizontal layout, centered, 8dp gap
- **Active dot:** 28x8dp, fully rounded (radius 4dp), `#4F8EF7`
- **Inactive dot:** 8x8dp, fully rounded (radius 4dp), `#2A2A32`
- **Count:** 3 dots for 3 onboarding steps
- **Compose:** Use `HorizontalPager` with custom `PagerIndicator`

### Onboarding Illustration
- **Size:** 390x380dp (full width, fixed height)
- **Position:** Centered vertically in upper portion of screen
- **Content:** Decorative illustration using brand colors (blue, green, purple)
- **Compose:** Use `Image` composable or custom `Canvas` art
- **Note:** Illustrations are complex multi-element graphics -- recommend using vector drawables or simple Compose-drawn shapes in brand colors as approximations

### Back Button (Navigation)
- **Icon:** Material Symbols "arrow_back", 22dp, `#F2F2F7`
- **Hit area:** 48x48dp (accessibility)
- **Position:** Left 24dp from edge, below status bar
- **Compose:** `IconButton` with `Icon(Icons.AutoMirrored.Filled.ArrowBack)`

### Email Icon Circle (Reset Email Sent)
- **Outer:** 76x76dp, bg `#4F8EF7`, radius 22dp
- **Inner icon:** Material Symbols "mark_email_read", 36dp, white
- **Compose:** `Box` with `CircleShape` background + `Icon`

---

## Interaction Flows

### Onboarding Flow
1. Fresh install -> device-local flag not set -> show Splash screen briefly
2. Splash -> Onboarding Step 1 ("Your files, everywhere")
3. User taps "Next" -> Onboarding Step 2 ("Always available")
4. User taps "Next" -> Onboarding Step 3 ("Private by default")
5. User taps "Get Started" -> Set device-local onboarding flag -> Navigate to Login
6. At any step, "Skip" -> Set device-local onboarding flag -> Navigate to Login
7. On next app launch, device-local flag is set -> skip onboarding, go to Login or Home (if session valid)

### Forgot Password Flow
1. Login screen -> user taps "Forgot password?"
2. Navigate to ForgotPasswordScreen
3. User enters email -> taps "Send reset link"
4. Loading state on button
5. API returns 204 (always, regardless of email existence)
6. Navigate to ResetEmailSentScreen showing entered email
7. User receives email with deep link -> opens in app
8. App navigates to ResetPasswordScreen with token from URL
9. User enters new password + confirms
10. API validates and resets password -> navigate to Login
11. User logs in with new password

### Auth Navigation Graph
```
Onboarding (first install only)
    |
    v
Login <-----> Register
  |
  v
ForgotPassword
  |
  v
ResetEmailSent
  |
  (email deep link)
  v
ResetPassword -> Login
```

---

## Gap Resolution Status

All gaps now have FULL IMPLEMENTATION SPECS in this document. Devs can implement directly from these specs.

| Gap | Description | Figma Status | Implementation Spec Status |
|---|---|---|---|
| GAP-1 | Missing lowercase rule on ResetPasswordScreen | PENDING Figma edit | RESOLVED -- ResetPasswordScreen spec includes all 5 rules |
| GAP-2 | ResetPasswordScreen does not exist | PENDING Figma edit | RESOLVED -- Full screen spec with 6 states, exact positions, all tokens |
| GAP-3 | No loading states for Forgot Password / Reset Password | PENDING Figma edit | RESOLVED -- Loading specs in each screen's state section |
| GAP-4 | No network error states on recovery screens | PENDING Figma edit | RESOLVED -- Network error specs in each screen's state section |
| GAP-5 | No email validation on ForgotPassword | PENDING Figma edit | RESOLVED -- Email validation spec in ForgotPasswordScreen states |

**Note:** The Figma file `p3GmbWG5ZFgHFM4BzXHzCw` is read-only for the designer agent (juandavidgaines@gmail.com). A file owner with edit access must create the actual Figma frames. All specs above provide exact positions, dimensions, colors, typography, and node references.
