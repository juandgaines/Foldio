package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.plcoding.foldio.core.designsystem.theme.extended

// ---------------------------------------------------------------------------
// FoldioFolderPickerDialog — DS atom that hosts FoldioFolderTreeDrawer inside
// a modal folder-picker card. Two modes (Move / Read = Upload destination) and
// four visual states (Default / Empty / Loading / Invalid) per Figma
// `2019:13338` family. Stateless: caller owns dialog open/dismiss + the inner
// tree state. See `docs/design-cache/ds-folder-tree.md` Consumer 1 for the
// full spec.
//
// Focus-trap is provided by Compose `Dialog` (NOT `Popup`). Title + subtitle
// carry explicit traversalIndex so TalkBack reads them before the body. The
// embedded tree drawer inherits its own a11y contract from
// FoldioFolderTreeDrawer (breadcrumb live-region, row Role.Button, etc.).
// ---------------------------------------------------------------------------

/**
 * Picker mode — determines title copy + primary-CTA copy.
 */
sealed interface FolderPickerMode {
    /**
     * Move N items into a destination folder.
     *
     * @param itemCount Count to render in the title. Must be >= 1.
     * @param singleItemName When [itemCount] is 1, render the item name in the
     *   title instead of the count (`Move "Design"` vs `Move 1 items`). Ignored
     *   when [itemCount] > 1.
     */
    data class Move(
        val itemCount: Int,
        val singleItemName: String? = null,
    ) : FolderPickerMode

    /** Upload-destination picker. */
    data object Read : FolderPickerMode
}

/**
 * Picker visual state. Drives subtitle, footer affordance, CTA enablement.
 */
sealed interface FolderPickerState {
    /** Normal browsing — tree is loaded, CTA enabled. */
    data object Default : FolderPickerState

    /**
     * Read mode only: user has no folders. Body collapses into a centered
     * "No folders yet" card; footer becomes a two-button row.
     */
    data object Empty : FolderPickerState

    /** Tree is still loading. CTA + create-folder link disabled. */
    data object Loading : FolderPickerState

    /**
     * Move mode only: the user has navigated to a destination that would
     * create a cycle (move into self / subfolder). A warning banner replaces
     * the create-folder link and the CTA is disabled.
     *
     * @param message Body copy for the warning banner. Caller-localized.
     */
    data class Invalid(val message: String) : FolderPickerState
}

// UPG-016 (revised 2026-05-15) — dialog is responsive instead of fixed at
// 340dp. On phones the card fills 92% of available width minus 16dp side
// margins; on tablets/landscape it caps below so it doesn't span the window.
// #287: capped at 360dp (was 480) — a folder list needs no more width and the
// previous cap looked stretched on tablets.
private val OuterCardMaxWidth = 360.dp
private val OuterCardMinWidth = 300.dp
private val OuterCardSideMargin = 16.dp
private val OuterCardWidthFraction = 0.92f
private val OuterCardCornerRadius = 20.dp
private val OuterCardPadding = 20.dp
private val SectionGap = 14.dp
private val ActionRowGap = 10.dp
private val PickerButtonHeight = 40.dp
private val PickerCancelButtonWidth = 120.dp
private val PickerPrimaryButtonWidth = 140.dp
private val PickerButtonCornerRadius = 12.dp
private val WarningBannerHeight = 40.dp
private val WarningBannerCorner = 10.dp
private val EmptyCardWidth = 300.dp
private val EmptyCardHeight = 200.dp
private val EmptyCardCorner = 16.dp
private val EmptyIconTileSize = 48.dp
private val EmptyIconTileCorner = 14.dp
private val DisabledCtaAlpha = 0.38f

// UPG-016 E2 — fixed drawer heights per Figma. Default/Invalid frames are
// 349.5dp tall; Loading is 245.5dp (skeleton rows + no extra empty-state).
// Half-dp rounded to nearest whole-dp because Compose dp ints are integers
// and the visual delta is sub-pixel.
private val PickerDrawerHeightDefault = 349.dp
private val PickerDrawerHeightLoading = 246.dp

/**
 * Modal folder-picker dialog. Hosts a [FoldioFolderTreeDrawer] for the
 * destination tree and wires title / subtitle / action-row affordances per
 * [mode] × [state].
 *
 * Stateless — the caller owns the dialog open/close lifecycle (typically via
 * a remember-mutableStateOf-bool in the screen-level ViewModel + composable
 * pair) and the inner tree state.
 *
 * Folder creation is offered through the [FoldioFolderTreeDrawer]'s own
 * header icon-button (Default / Loading / Invalid states) and through the
 * Read/Empty action-row "Create folder" button — both wired to
 * [onCreateFolder]. There is no separate footer link; the inner affordance
 * is the single canonical entry point.
 *
 * @param mode See [FolderPickerMode] — drives title + primary-CTA copy.
 * @param state See [FolderPickerState] — drives subtitle, body, enablement.
 * @param treeHeader Forwarded to the embedded [FoldioFolderTreeDrawer].
 *   Reflects the *destination* drill path, not the source path.
 * @param treeState Forwarded to the embedded [FoldioFolderTreeDrawer].
 * @param onFolderClick Tree-row tap callback. Forwarded to drawer.
 * @param onBreadcrumbCrumbClick Breadcrumb crumb tap callback. Forwarded.
 * @param onCreateFolder Tap on the embedded tree-drawer's create-folder
 *   icon-button OR the Read/Empty "Create folder" action-row button.
 * @param onPrimaryAction Tap on the primary CTA (Move / Upload here).
 *   Ignored when [state] disables the CTA. In Read/Empty this is *not*
 *   invoked — that variant has its own two-button row wired through
 *   [onUploadToRoot] and [onCreateFolder].
 * @param onUploadToRoot Tap on the ghost "Upload to Root" button in the
 *   Read/Empty variant only. Ignored in every other state.
 * @param onCancel Tap on the Cancel ghost button (or dismiss-via-back /
 *   outside-tap on the Compose `Dialog`).
 * @param modifier First optional parameter per DS convention. Applied to
 *   the outer card Surface.
 * @param primaryEnabledOverride Optional override for the primary-CTA
 *   enablement. `null` (default) defers to state-based logic
 *   (`state is FolderPickerState.Default` → enabled). Non-null forces the
 *   CTA enablement to this value regardless of [state]. Used by consumers
 *   that need to gate the CTA on additional logic — e.g. UPG-014 picker
 *   drill-down model where "at root, no destination picked yet" must disable
 *   Move even though [state] is `Default`. Read-mode "Upload here" uses the
 *   same override so callers can pin disable-at-root for that mode too.
 *   Ignored in the Read/Empty action-row variant (which has its own two-
 *   button slate).
 * @param dialogProperties Hoisted Compose `DialogProperties`. Default keeps
 *   back-press + outside-tap dismissal enabled.
 */
@Composable
fun FoldioFolderPickerDialog(
    mode: FolderPickerMode,
    state: FolderPickerState,
    treeHeader: FolderTreeHeader,
    treeState: FolderTreeState,
    onFolderClick: (folderId: String) -> Unit,
    onBreadcrumbCrumbClick: (crumbIndex: Int) -> Unit,
    onCreateFolder: () -> Unit,
    onPrimaryAction: () -> Unit,
    onUploadToRoot: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    primaryEnabledOverride: Boolean? = null,
    dialogProperties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
) {
    Dialog(
        onDismissRequest = onCancel,
        properties = dialogProperties,
    ) {
        // UPG-016 (revised) — opt out of platform default width and host the
        // card inside a Box with horizontal margins. The Card sizes itself
        // responsively via Modifier.fillMaxWidth + widthIn cap. Result: phones
        // get ~92% width minus 16dp side margins; tablets cap at 480dp so the
        // content doesn't span the whole window.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = OuterCardSideMargin),
            contentAlignment = Alignment.Center,
        ) {
            FoldioFolderPickerCard(
                mode = mode,
                state = state,
                treeHeader = treeHeader,
                treeState = treeState,
                onFolderClick = onFolderClick,
                onBreadcrumbCrumbClick = onBreadcrumbCrumbClick,
                onCreateFolder = onCreateFolder,
                onPrimaryAction = onPrimaryAction,
                onUploadToRoot = onUploadToRoot,
                onCancel = onCancel,
                modifier = modifier,
                primaryEnabledOverride = primaryEnabledOverride,
            )
        }
    }
}

/**
 * Inner card content of the picker — the dialog-less variant.
 *
 * Two production use-cases:
 * 1. Embed the picker in a bottom sheet, side rail, or full-screen takeover
 *    where the consumer owns the surrounding window chrome (no Compose
 *    `Dialog` needed).
 * 2. Render the picker inside a screenshot test where the `Dialog` wrapper
 *    doesn't paint into the layoutlib preview surface.
 *
 * For typical modal picker UX use [FoldioFolderPickerDialog] — it adds the
 * focus-trap and back-press handling on top of this card.
 */
@Composable
fun FoldioFolderPickerCard(
    mode: FolderPickerMode,
    state: FolderPickerState,
    treeHeader: FolderTreeHeader,
    treeState: FolderTreeState,
    onFolderClick: (folderId: String) -> Unit,
    onBreadcrumbCrumbClick: (crumbIndex: Int) -> Unit,
    onCreateFolder: () -> Unit,
    onPrimaryAction: () -> Unit,
    onUploadToRoot: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    primaryEnabledOverride: Boolean? = null,
) {
    // UPG-016 D1 — Surface bg is `surfaceVariant` (`#222228`) per Figma
    // `2019:13338` (was `surfaceContainerHighest`).
    // Width: responsive — fill 92% of available width on phones, cap at
    // 480dp on wider screens, never narrower than 300dp.
    Surface(
        modifier = modifier
            .fillMaxWidth(OuterCardWidthFraction)
            .widthIn(min = OuterCardMinWidth, max = OuterCardMaxWidth),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(OuterCardCornerRadius),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(OuterCardPadding),
            verticalArrangement = Arrangement.spacedBy(SectionGap),
        ) {
            PickerTitle(mode = mode)
            PickerSubtitle(mode = mode, state = state)
            PickerBody(
                state = state,
                treeHeader = treeHeader,
                treeState = treeState,
                onFolderClick = onFolderClick,
                onCreateFolder = onCreateFolder,
                onBreadcrumbCrumbClick = onBreadcrumbCrumbClick,
            )
            // UPG-016 (revised 2026-05-15) — the inline "Create folder here"
            // row was redundant with the create-folder icon-button inside the
            // drawer header (FoldioFolderTreeDrawer.CreateFolderIconButton).
            // Per user direction, the drawer-header icon is the SINGLE entry
            // point; this body no longer renders a duplicate affordance.
            if (state is FolderPickerState.Invalid) {
                InvalidWarningBanner(message = state.message)
            }
            PickerActionRow(
                mode = mode,
                state = state,
                onPrimaryAction = onPrimaryAction,
                onCreateFolder = onCreateFolder,
                onUploadToRoot = onUploadToRoot,
                onCancel = onCancel,
                primaryEnabledOverride = primaryEnabledOverride,
            )
        }
    }
}

@Composable
private fun PickerTitle(mode: FolderPickerMode) {
    val text = when (mode) {
        is FolderPickerMode.Move -> when {
            mode.itemCount == 1 && !mode.singleItemName.isNullOrBlank() -> "Move \"${mode.singleItemName}\""
            else -> "Move ${mode.itemCount} items"
        }
        FolderPickerMode.Read -> "Upload to"
    }
    Text(
        text = text,
        fontSize = 18.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { traversalIndex = 0f },
    )
}

@Composable
private fun PickerSubtitle(mode: FolderPickerMode, state: FolderPickerState) {
    val text = when {
        state is FolderPickerState.Empty && mode is FolderPickerMode.Read ->
            "Create your first folder to organize uploads"
        state is FolderPickerState.Loading -> "Loading subfolders…"
        else -> "Choose a destination folder"
    }
    Text(
        text = text,
        fontSize = 13.sp,
        fontWeight = FontWeight.Normal,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { traversalIndex = 1f },
    )
}

@Composable
private fun PickerBody(
    state: FolderPickerState,
    treeHeader: FolderTreeHeader,
    treeState: FolderTreeState,
    onFolderClick: (folderId: String) -> Unit,
    onCreateFolder: () -> Unit,
    onBreadcrumbCrumbClick: (crumbIndex: Int) -> Unit,
) {
    // Read/Empty replaces the embedded tree with a centered empty-state card.
    // Every other state hosts the drawer as-is — Loading / Invalid are body
    // pass-throughs because the drawer owns the skeleton / lock visuals.
    when (state) {
        FolderPickerState.Empty -> PickerEmptyCard()
        else -> {
            // UPG-016 E2 — fixed drawer height: 349dp Default/Invalid,
            // 246dp Loading (per Figma `2305:14248` / `2313:14260`). E3 —
            // fill-width inside the dialog (300dp inner after 20dp padding).
            val drawerHeight = when (state) {
                FolderPickerState.Loading -> PickerDrawerHeightLoading
                else -> PickerDrawerHeightDefault
            }
            FoldioFolderTreeDrawer(
                header = treeHeader,
                state = treeState,
                onFolderClick = onFolderClick,
                onCreateFolder = onCreateFolder,
                onBreadcrumbCrumbClick = onBreadcrumbCrumbClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(drawerHeight),
            )
        }
    }
}

@Composable
private fun PickerEmptyCard() {
    Surface(
        modifier = Modifier
            .width(EmptyCardWidth)
            .height(EmptyCardHeight),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(EmptyCardCorner),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(EmptyIconTileSize)
                    .clip(RoundedCornerShape(EmptyIconTileCorner))
                    .background(MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(28.dp),
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "No folders yet",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Files can also live at the Root.",
                fontSize = 12.sp,
                fontWeight = FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun InvalidWarningBanner(message: String) {
    val warning = MaterialTheme.colorScheme.extended.warning
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = WarningBannerHeight)
            .clip(RoundedCornerShape(WarningBannerCorner))
            .background(warning.copy(alpha = 0.1f))
            .border(
                BorderStroke(1.dp, warning.copy(alpha = 0.3f)),
                shape = RoundedCornerShape(WarningBannerCorner),
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Default.Warning,
            contentDescription = null,
            tint = warning,
            modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = message,
            fontSize = 12.sp,
            fontWeight = FontWeight.Normal,
            color = warning,
        )
    }
}

@Composable
private fun PickerActionRow(
    mode: FolderPickerMode,
    state: FolderPickerState,
    onPrimaryAction: () -> Unit,
    onCreateFolder: () -> Unit,
    onUploadToRoot: () -> Unit,
    onCancel: () -> Unit,
    primaryEnabledOverride: Boolean? = null,
) {
    // Read/Empty swaps Cancel for a two-button row: ghost "Upload to Root" +
    // primary "Create folder". Both 140dp, right-aligned, no Cancel.
    if (state is FolderPickerState.Empty && mode is FolderPickerMode.Read) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ActionRowGap, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PickerGhostButton(
                text = "Upload to Root",
                width = PickerPrimaryButtonWidth,
                enabled = true,
                onClick = onUploadToRoot,
            )
            PickerPrimaryButton(
                text = "Create folder",
                width = PickerPrimaryButtonWidth,
                enabled = true,
                onClick = onCreateFolder,
            )
        }
        return
    }

    val primaryLabel = when (mode) {
        is FolderPickerMode.Move -> "Move"
        FolderPickerMode.Read -> "Upload here"
    }
    // UPG-014: consumers (e.g. picker drill-down at root with no destination
    // chosen) may need to disable the CTA even though [state] is Default. The
    // override wins when non-null; otherwise the state-based default applies.
    val primaryEnabled = primaryEnabledOverride
        ?: (state is FolderPickerState.Default)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ActionRowGap, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PickerGhostButton(
            text = "Cancel",
            width = PickerCancelButtonWidth,
            enabled = true,
            onClick = onCancel,
        )
        PickerPrimaryButton(
            text = primaryLabel,
            width = PickerPrimaryButtonWidth,
            enabled = primaryEnabled,
            onClick = onPrimaryAction,
        )
    }
}

@Composable
private fun PickerGhostButton(
    text: String,
    width: androidx.compose.ui.unit.Dp,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val effectiveAlpha = if (enabled) 1f else DisabledCtaAlpha
    Box(
        modifier = Modifier
            .width(width)
            .height(PickerButtonHeight)
            .clip(RoundedCornerShape(PickerButtonCornerRadius))
            .alpha(effectiveAlpha)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .semantics {
                role = Role.Button
                contentDescription = text
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun PickerPrimaryButton(
    text: String,
    width: androidx.compose.ui.unit.Dp,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val effectiveAlpha = if (enabled) 1f else DisabledCtaAlpha
    // UPG-016 WARN-001 — `Modifier.alpha(x)` establishes a compositing layer
    // that applies to every subsequent draw modifier and child composable. The
    // previous order placed `.background(primary)` BEFORE `.alpha(...)`, so the
    // background draw committed at full opacity and only the child Text faded.
    // Putting `.alpha(effectiveAlpha)` first means the layer is set up before
    // `.background(...)` draws into it, so the disabled state correctly fades
    // both the fill and the label to 0.38.
    Box(
        modifier = Modifier
            .width(width)
            .height(PickerButtonHeight)
            .alpha(effectiveAlpha)
            .clip(RoundedCornerShape(PickerButtonCornerRadius))
            .background(MaterialTheme.colorScheme.primary)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .semantics {
                role = Role.Button
                contentDescription = text
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimary,
        )
    }
}

// ---------------------------------------------------------------------------
