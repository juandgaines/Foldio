package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.core.designsystem.util.DeviceConfiguration
import com.plcoding.foldio.core.designsystem.util.currentDeviceConfiguration

/**
 * Adaptive layout primitive for the auth flow (FIX-LOOP-3 #1, replaces
 * `FoldioAuthLayout`).
 *
 * Picks one of three compositions per the Material 3 size-class breakpoints,
 * matching the authored Figma frames (file `p3GmbWG5ZFgHFM4BzXHzCw`):
 *
 * | Window | Composition | Figma reference |
 * |---|---|---|
 * | width < 600dp (compact, phones) | Edge-to-edge column, no card | (default phone frames) |
 * | width >= 600dp AND height >= 600dp (tablet portrait) | Centered single-column card with brand on top, form below | `Sign In — Tablet Portrait` `479:2`, `Verify Email — Pending — Tablet Portrait` `481:55`, `Re-lock — Tablet Portrait` `1949:13005` |
 * | width >= 600dp AND height < 600dp (tablet / large landscape) | Centered card, two-pane: `brand` left, `form` right. If `brand == null` the card collapses to a single centered pane. | `Sign In — Landscape` `467:2`, `Create Account — Error — Landscape` `469:2`, `Verify Email — Pending — Landscape` `472:2`, `Passphrase — Landscape` `491:4`, `Re-lock — Landscape` `1949:13003` |
 *
 * Phone landscape (≈844×390) gets its own cardless two-pane composition
 * ([PhoneLandscapeLayout], U5) — Figma publishes genuine 844×390 phone-landscape
 * frames (`467:2`, `469:2`, `1949:13003`), so we no longer fall back to the
 * squashed portrait column. Documented in
 * `docs/design-cache/auth-landscape-u5.md`.
 *
 * Slots:
 *  - [brand]: optional `BrandSlot` (e.g. Foldio icon + wordmark for sign-in,
 *    "Welcome back / philipp@example.com / Locked chip" for re-lock). Pass
 *    `null` for screens whose Figma landscape has no brand pane (Verify Email,
 *    Password Change Confirm).
 *  - [form]: the form / CTA stack. Always rendered.
 *
 * The slot receivers expose a [ColumnScope] so existing children (which use
 * `VerticalSpacer`, `fillMaxWidth`, etc.) port over unchanged.
 *
 * The composable also publishes [LocalAuthSurfaceKind] so descendants — like
 * `EmailVerifyScreen`'s inner Stage Columns — can adapt their own
 * `fillMaxSize` semantics to avoid over-stretching inside a card.
 */
@Composable
fun FoldioAuthAdaptiveLayout(
    modifier: Modifier = Modifier,
    brand: (@Composable ColumnScope.() -> Unit)? = null,
    horizontalPadding: Dp = FoldioTheme.spacing.lg,
    /**
     * Vertical stacking inside the inner column. Default `Top` keeps the
     * existing layout for screens with a brand header (Login, Register,
     * PasswordChange) — content sits below the safe-area inset and grows
     * downward.
     *
     * Pass `Arrangement.Center` for screens whose Figma frame centers content
     * vertically (Verify Email, Password Change Confirm, Biometric Unlock).
     * The phone-portrait composition uses a `BoxWithConstraints`-driven
     * `heightIn(min = viewport)` trick so `Center` actually centers the
     * column inside its scrollable parent — without that, `verticalScroll`
     * collapses the column to its content height and `Center` has nothing to
     * arrange against.
     */
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    form: @Composable ColumnScope.() -> Unit,
) {
    // FIX-LOOP-6 — switched off hand-rolled inline breakpoints onto the
    // canonical DeviceConfiguration enum (Material 3 WindowSizeClass
    // breakpoints, KMP-friendly). PhonePortraitLayout still needs the
    // BoxWithConstraints' maxHeight to drive `heightIn(min = viewport)` so
    // `Arrangement.Center` works inside `verticalScroll`.
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        when (val config = currentDeviceConfiguration()) {
            DeviceConfiguration.MOBILE_PORTRAIT ->
                PhonePortraitLayout(
                    brand = brand,
                    form = form,
                    horizontalPadding = horizontalPadding,
                    verticalArrangement = verticalArrangement,
                    viewportHeight = maxHeight,
                )

            // U5 (#228): phone-landscape gets its own cardless two-pane
            // composition (brand left, form right) per Figma `467:2` / `469:2` /
            // `1949:13003` — previously this fell through to PhonePortraitLayout,
            // squashing the column on 390-tall landscape phones.
            DeviceConfiguration.MOBILE_LANDSCAPE ->
                PhoneLandscapeLayout(
                    brand = brand,
                    form = form,
                    horizontalPadding = horizontalPadding,
                    viewportHeight = maxHeight,
                )

            DeviceConfiguration.TABLET_LANDSCAPE,
            DeviceConfiguration.DESKTOP ->
                LandscapeCardLayout(
                    brand = brand,
                    form = form,
                )

            DeviceConfiguration.TABLET_PORTRAIT ->
                TabletPortraitCardLayout(
                    brand = brand,
                    form = form,
                )
        }
    }
}

/**
 * Phone-portrait composition — edge-to-edge column, no card. Brand and form are
 * stacked vertically with the existing horizontal padding.
 *
 * The Column is given `Modifier.heightIn(min = viewportHeight)` so its
 * intrinsic height is at least the available viewport even inside
 * `verticalScroll`. That makes [Arrangement.Center] meaningful — without it,
 * the scrollable column would collapse to wrap-content height and `Center`
 * would have nothing to center against (the bug behind the
 * EmailVerifyScreen "stuck at top" report).
 */
@Composable
private fun PhonePortraitLayout(
    brand: (@Composable ColumnScope.() -> Unit)?,
    form: @Composable ColumnScope.() -> Unit,
    horizontalPadding: Dp,
    verticalArrangement: Arrangement.Vertical,
    viewportHeight: Dp,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = viewportHeight)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = horizontalPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = verticalArrangement,
    ) {
        CompositionLocalProvider(LocalAuthSurfaceKind provides AuthSurfaceKind.PhonePortrait) {
            brand?.invoke(this@Column)
            form()
        }
    }
}

/**
 * Phone-landscape composition (U5) — cardless two-pane Row matching the Figma
 * 844×390 landscape frames (`467:2` Sign In, `469:2` Create Account, `1949:13003`
 * Re-lock). Brand is vertically centered in the left pane; the form lives in the
 * right pane and **scrolls independently** when taller than the viewport (the
 * Create-Account form is ~749dp on a 390-tall phone).
 *
 * No card surface — all three landscape frames are edge-to-edge on the page
 * background (confirmed against Figma 2026-06-10; the biometric "card" exception
 * from the original brief was dropped in favour of the Figma design).
 *
 * When [brand] is null (Verify Email, Password Change Confirm) the form is a
 * single centered, scrollable column — mirroring the null-brand path of the
 * tablet [LandscapeCardLayout] but without the card.
 */
@Composable
private fun PhoneLandscapeLayout(
    brand: (@Composable ColumnScope.() -> Unit)?,
    form: @Composable ColumnScope.() -> Unit,
    horizontalPadding: Dp,
    viewportHeight: Dp,
) {
    CompositionLocalProvider(LocalAuthSurfaceKind provides AuthSurfaceKind.PhonePortrait) {
        if (brand != null) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = horizontalPadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Brand pane (left) — vertically centered, no scroll.
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(end = PHONE_LANDSCAPE_PANE_GAP / 2),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    brand()
                }
                // Form pane (right) — heightIn(min = viewport) + verticalScroll
                // so it centres when short and scrolls when taller than 390.
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = viewportHeight)
                        .verticalScroll(rememberScrollState())
                        .padding(start = PHONE_LANDSCAPE_PANE_GAP / 2),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Column(
                        modifier = Modifier.widthIn(max = PHONE_LANDSCAPE_FORM_MAX_WIDTH),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        form()
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .heightIn(min = viewportHeight)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = horizontalPadding),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Column(
                    modifier = Modifier.widthIn(max = PHONE_LANDSCAPE_FORM_MAX_WIDTH),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    form()
                }
            }
        }
    }
}

/**
 * Tablet-portrait composition — centered rounded card hovering on the dark
 * background, contents stacked single-column.
 */
@Composable
private fun TabletPortraitCardLayout(
    brand: (@Composable ColumnScope.() -> Unit)?,
    form: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        AuthCard(
            modifier = Modifier
                .widthIn(max = TABLET_CARD_MAX_WIDTH)
                .padding(horizontal = TABLET_CARD_OUTER_PADDING),
        ) {
            CompositionLocalProvider(LocalAuthSurfaceKind provides AuthSurfaceKind.Card) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(CARD_INNER_PADDING),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    brand?.invoke(this)
                    form()
                }
            }
        }
    }
}

/**
 * Landscape composition — centered rounded card; if [brand] is non-null, two
 * panes (brand left, form right). If [brand] is null, single pane centered.
 */
@Composable
private fun LandscapeCardLayout(
    brand: (@Composable ColumnScope.() -> Unit)?,
    form: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        AuthCard(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = LANDSCAPE_CARD_MAX_WIDTH)
                .padding(horizontal = LANDSCAPE_CARD_OUTER_PADDING),
        ) {
            CompositionLocalProvider(LocalAuthSurfaceKind provides AuthSurfaceKind.Card) {
                if (brand != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(CARD_INNER_PADDING),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BrandPane(brand = brand)
                        FormPane(form = form)
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(CARD_INNER_PADDING),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        form()
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.BrandPane(brand: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .weight(1f)
            .padding(end = LANDSCAPE_PANE_GAP / 2),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        brand()
    }
}

@Composable
private fun RowScope.FormPane(form: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .weight(1f)
            .padding(start = LANDSCAPE_PANE_GAP / 2),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        form()
    }
}

/**
 * Shared rounded card surface used by both the tablet-portrait and landscape
 * compositions. Uses `surfaceVariant` (dark grey) as in the Figma mock — a
 * notch lighter than the page background so the card pops without being a
 * primary-tinted slab.
 */
@Composable
private fun AuthCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val shapes = FoldioTheme.shapes
    Box(
        modifier = modifier
            .clip(shapes.cardShape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
    ) {
        content()
    }
}

/**
 * Surface context published to descendants so they can adapt local
 * `Modifier.fillMaxSize()` decisions. Inner Stage columns (e.g.
 * EmailVerifyScreen.PendingContent) call `Modifier.fillMaxSize()` with
 * `Arrangement.Center`. Inside a card on tablet that over-stretches, so they
 * read this local and switch to `Modifier.wrapContentSize()` when the surface
 * is a card.
 */
enum class AuthSurfaceKind { PhonePortrait, Card }

val LocalAuthSurfaceKind = staticCompositionLocalOf { AuthSurfaceKind.PhonePortrait }

@Composable
fun authStageMaxSizeModifier(): Modifier =
    when (LocalAuthSurfaceKind.current) {
        AuthSurfaceKind.PhonePortrait -> Modifier.fillMaxSize()
        AuthSurfaceKind.Card -> Modifier.wrapContentSize().fillMaxWidth()
    }

// Card sizing tuned against the Figma frames:
//  - Tablet portrait card width on a 834dp canvas ≈ 480dp (Figma `479:2`)
//  - Landscape card width on a 972dp canvas ≈ 880dp (Figma `467:2`)
private val TABLET_CARD_MAX_WIDTH: Dp = 520.dp
private val TABLET_CARD_OUTER_PADDING: Dp = 24.dp
private val LANDSCAPE_CARD_MAX_WIDTH: Dp = 920.dp
private val LANDSCAPE_CARD_OUTER_PADDING: Dp = 48.dp
private val LANDSCAPE_PANE_GAP: Dp = 48.dp
private val CARD_INNER_PADDING: Dp = 24.dp

// Phone-landscape (U5) — cardless two-pane geometry from Figma 844×390 frames:
//  - pane gap ≈ 56dp (brand ends x=394, form starts x=450)
//  - form content fixed ≈ 342–364dp inside each 364dp pane
private val PHONE_LANDSCAPE_PANE_GAP: Dp = 56.dp
private val PHONE_LANDSCAPE_FORM_MAX_WIDTH: Dp = 364.dp

// `CompositionLocalProvider` is in the runtime package; importing here keeps
// the public-API imports above tidy.
@Composable
private fun CompositionLocalProvider(
    value: androidx.compose.runtime.ProvidedValue<*>,
    content: @Composable () -> Unit,
) = androidx.compose.runtime.CompositionLocalProvider(value, content = content)
