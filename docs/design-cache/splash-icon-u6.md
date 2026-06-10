# Design Cache: Splash Screen & App Icon (U6)

## Figma Source
- **File:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio
- **Splash node:** `1:714` — https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-714
- **Icon container node:** `1:716` — https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-716
- **Glyph text node:** `1:718` (`folder_open`, Material Symbols Outlined)

## Generated: 2026-06-10
## Cache Status: FRESH (REDUCED CONFIDENCE — no standalone launcher-icon artboard in Figma; see Findings)

---

## KEY FINDING — there is no separate "app icon" artboard

The task pointed at `1:716` as the "App icon." In the current Figma it is **not** a standalone
launcher-icon design — it is the icon *container inside the splash screen* (`1:714`):

```
1:714  Container  390 x 844           <- Splash screen canvas (iPhone-ish frame)
  1:715  Container 390 x 844 (flex, center/center, padding-x 147)
    1:716  Container 96 x 96  @ (147, 374)   <- "icon" container (centered)
      1:717  Text     88 x 88  @ (4, 4)
        1:718  folder_open  88px  #9B6FEB    <- Material Symbols Outlined glyph
  1:720  Container 134 x 5 @ (128, 831)      <- home-indicator pill, white @ 30% opacity
```

So `1:716` and `1:714` describe the **same** centered glyph. There is **no dedicated adaptive /
launcher icon design** (no 108dp/safe-zone artboard, no rounded-square mask, no foreground/background
split) anywhere at these nodes. See "Implementation notes → Android launcher icon" for what this means.

---

## Design Proof (Screenshots)

Screenshots captured from Figma via `get_screenshot`. PNG bytes must be downloaded by a shell
follow-up (the designer agent cannot curl). URLs are short-lived (~7 days) — run the curl commands soon.

| File | Figma node | What it shows |
|---|---|---|
| `splash-screenshots/splash-1-714.png` | `1:714` | Full splash: centered purple `folder_open` glyph on near-black, home-indicator pill |
| `splash-screenshots/icon-1-716.png` | `1:716` | Isolated 96×96 icon container (same glyph) |

### Provenance (run these in a shell — designer cannot curl)
```bash
cd /Users/juandroiddev/Documents/pl-coding/mentorship/foldio-u6-splash/docs/design-cache/splash-screenshots

# Splash screen (node 1:714) — 518x972 px PNG
curl -o splash-1-714.png "https://www.figma.com/api/mcp/asset/f923c9b4-bfcc-4ded-8b78-4bf21e9ce3a2"

# Icon container (node 1:716) — 96x96 px PNG
curl -o icon-1-716.png "https://www.figma.com/api/mcp/asset/093a26b2-3189-4bc6-a460-f45b8f35d12f"
```
> If the URLs have expired (HTTP 403/expired), re-run `mcp__figma__get_screenshot` for nodes
> `1:714` and `1:716` (file key `p3GmbWG5ZFgHFM4BzXHzCw`) to mint fresh URLs.

> Verify designs at: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-714

---

## Design Tokens

The splash uses no Figma variables (`get_variable_defs` returned `{}`) — all values are hardcoded hex,
and they match the existing brand mark already in code (`FoldioColors.kt`).

| Token | Value | Source / usage |
|---|---|---|
| Splash background | `#0F0F11` | `1:714` / `1:715` fill. Matches `BackgroundDark` / `OnBackgroundLight` in `FoldioColors.kt`. |
| Brand glyph color | `#9B6FEB` | `1:718` text color. Matches `FoldioAccent = Color(0xFF9B6FEB)`. |
| Home-indicator pill | `#FFFFFF` @ 30% alpha (`rgba(255,255,255,0.3)`) | `1:720` — system chrome, **not** part of the app design; ignore in implementation. |

**Confirmation vs. existing brand mark:** the splash/icon **matches** the auth brand header exactly —
same `folder_open` glyph, same `#9B6FEB` foreground, same `#0F0F11` background. No divergence.

---

## Splash Spec

- **Type:** **Static** splash. No animation layers, no Lottie, no motion variants in Figma. A plain
  centered glyph on a solid background.
- **Background:** solid `#0F0F11` (near-black), full-bleed.
- **Icon:** Material Symbols Outlined `folder_open`, color `#9B6FEB`.
  - Glyph rendered at **88px** font size (`1:718`).
  - Sits inside a **96×96** container (`1:716`) with 4px inset on each side (the 88×88 `1:717` text frame).
  - **Centered** horizontally and vertically on the 390×844 canvas (container origin (147, 374);
    center ≈ canvas center, slightly above mid-line which is normal for optical centering).
  - Treat the icon as roughly **88–96 dp** tall when reproduced (the design canvas is in px at 1×, so
    px ≈ dp here).
- **Wordmark:** **None.** Unlike the auth `FoldioBrandTopBar` (which pairs the folder with a "Foldio"
  wordmark), the splash shows the glyph alone. Do **not** add text.
- **Text style:** n/a (no text on the splash).

## Icon Spec (as drawn at `1:716`)

- **Background:** none of its own — inherits the splash `#0F0F11`. There is no rounded-square icon
  mask, no separate icon background fill.
- **Foreground glyph:** `folder_open` (Material Symbols Outlined, Regular), `#9B6FEB`, 88px in a 96px box.
- **Safe-zone / padding:** the glyph occupies 88 of 96 px (≈ 92% of the box, 4px margin all sides).
  This is a splash-centering inset, **not** an Android-adaptive-icon safe zone. For an adaptive icon the
  foreground should instead sit within the inner **~66dp of the 108dp** canvas (≈ 61%) — i.e. the glyph
  must be scaled **down** relative to its splash proportions so it survives the circular/squircle mask
  crop. See implementation notes.

---

## Implementation notes for dev

The brand mark is a single Material Symbol — `folder_open` in `#9B6FEB` on `#0F0F11`. There is **no
raster art**. The dev should reproduce it as a **vector drawable** (extract the `folder_open` path from
Material Symbols Outlined, or use a 1:1 SVG export). No PNG/raster export is required for fidelity.

### Android — splash (androidx.core:core-splashscreen)

Add the SplashScreen API. Concretely:

1. Add dependency `androidx.core:core-splashscreen`.
2. Define a splash theme (e.g. `Theme.Foldio.Splash`) extending `Theme.SplashScreen` with:
   - `windowSplashScreenBackground` = `#0F0F11` (define a color, e.g. `@color/splash_background`).
   - `windowSplashScreenAnimatedIcon` = a vector drawable of `folder_open` tinted `#9B6FEB`
     (static — no AnimatedVectorDrawable needed since the design is static).
   - `postSplashScreenTheme` = `@style/Theme.Foldio` (the current app theme).
3. Point the launcher `<activity>`/application theme at the splash theme; the current
   `androidApp/src/main/res/values/themes.xml` only defines `Theme.Foldio` (no splash items yet), so
   this is net-new.
4. Call `installSplashScreen()` in `MainActivity.onCreate()` **before** `setContent`.
   `MainActivity` currently does not install a splash screen.

   Note: the system splash window already draws the centered icon at the OS-mandated size on a solid
   `windowSplashScreenBackground`. The icon glyph will be auto-masked to a circle on API 31+ — keep the
   `folder_open` path within the inner ~2/3 of its drawable canvas so it isn't clipped (use a 108dp
   viewport with the glyph ~70dp). The splash icon and the launcher icon foreground can share the same
   vector drawable.

### Android — launcher icon (mipmap ic_launcher) — NEEDS UPDATING

**The current launcher icon is the stock Android Studio template and does NOT match the brand.** Confirmed:
- `androidApp/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` → `<adaptive-icon>` referencing
  `@drawable/ic_launcher_background` + `@drawable/ic_launcher_foreground`.
- `drawable/ic_launcher_background.xml` → solid **green `#3DDC84`** + the template grid lines.
- `drawable-v24/ic_launcher_foreground.xml` → the **default Android-robot head** vector (white on the
  green grid), not the Foldio folder.
- Manifest already wires `android:icon="@mipmap/ic_launcher"` and `android:roundIcon="@mipmap/ic_launcher_round"`.

**Action for dev:** replace the adaptive icon to match the brand:
- `ic_launcher_background` → solid `#0F0F11` (replace the green + grid vector with a single 108×108 fill).
- `ic_launcher_foreground` → `folder_open` glyph in `#9B6FEB`, **scaled into the inner ~66dp safe zone**
  of the 108dp canvas (≈ 61%, more inset than the splash's 92%) so the circular/squircle mask doesn't
  crop the folder. Center it.
- Keep `ic_launcher.xml` / `ic_launcher_round.xml` structure (adaptive-icon with background+foreground).
- Optionally add a `<monochrome>` layer (same folder path) for Android 13+ themed icons.

> Design-vs-asset gap: Figma has no launcher-icon artboard, so the safe-zone scaling is a
> platform-convention decision, not a Figma measurement. Flag for designer confirmation if pixel-exact
> launcher art is wanted; otherwise the folder-in-safe-zone reproduction above is the recommended default.

### iOS — LaunchScreen

- Use `UILaunchScreen` (Info.plist) or a LaunchScreen storyboard with:
  - Background color `#0F0F11` (define a "SplashBackground" color in the asset catalog or set the
    storyboard view's background).
  - A centered image of the `folder_open` glyph tinted `#9B6FEB`. Provide it as a template/vector PDF or
    an SF Symbol-equivalent rendered asset; size it to roughly match the Android splash proportions
    (icon ≈ 88pt, centered).
- The iOS **app icon** (AppIcon asset set) is **not** designed in these Figma nodes either — same gap as
  Android. Reproduce the folder glyph on `#0F0F11` (iOS app icons are full-bleed squares with no
  transparency; the system applies the rounded-rect mask) and provide the required sizes.

---

## Asset export

- No raster/SVG asset export was performed via Figma MCP beyond the two screenshots above. The mark is a
  single Material Symbol (`folder_open`); reproduce it as a vector drawable / SF Symbol rather than
  exporting a bitmap. If a literal SVG of the Figma glyph is wanted, re-run `get_design_context` on
  `1:718` and lift the path, or export the Material Symbols Outlined `folder_open` glyph at 1:1.

## Interaction Flows
- Cold start → OS splash window (`#0F0F11` + centered `folder_open` purple glyph) → app content
  (`postSplashScreenTheme` = `Theme.Foldio`). Static, no animation. The splash should dismiss as soon as
  first frame is ready (default SplashScreen behavior; no artificial delay).
