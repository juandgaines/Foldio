package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FileCopy
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.action_available_offline
import foldio.composeapp.generated.resources.offline_files_remove_action
import foldio.composeapp.generated.resources.action_copy
import foldio.composeapp.generated.resources.action_delete
import foldio.composeapp.generated.resources.action_download
import foldio.composeapp.generated.resources.action_move
import foldio.composeapp.generated.resources.action_rename
import foldio.composeapp.generated.resources.external_edit_preparing
import foldio.composeapp.generated.resources.file_action_edit
import foldio.composeapp.generated.resources.versions_action_versions
import org.jetbrains.compose.resources.stringResource

// ---------------------------------------------------------------------------
// FoldioItemActionsSheet — per-item context-menu bottom sheet.
//
// Figma master `1150:2627`. Two variants:
//   - Kind=File   (390×461) — actions: Rename · Move · Copy · Download ·
//                              Available offline · Edit · Versions · Delete
//                              (destructive)
//   - Kind=Folder (390×357) — actions: Rename · Move · Copy · Delete
//                              (no Download / Edit / Versions — folders aren't a
//                              downloadable, editable, or versioned artifact)
//
// #262: the Share row was removed (sharing was a future-wave no-op everywhere
// and is not in the canonical Figma sheet). #196: the Edit row was added
// (file-only) to wire the existing Edit affordance into Home / Recents.
//
// API shape:
//   - [ItemActionsKind] is a sealed interface carrying the header copy
//     (filename + subtitle for files; folder name + count/date for folders).
//     The action list is derived internally from the kind so callers never
//     juggle a `List<BottomSheetAction>` for what is a fixed enumeration.
//   - Each action takes its own callback. Folder kinds ignore the file-only
//     callbacks (`onDownload` / `onAvailableOffline` / `onEdit` /
//     `onShowVersions`); the dispatch logic short-circuits accordingly.
//
// Stateless per DS rule (`feedback_no_remember_in_ds_components`): every
// input is hoisted; sheet animation state is exposed via [sheetState] with a
// sensible default for callers that don't need programmatic dismissal.
//
// Accessibility:
//   - Header carries `traversalIndex = -1f` so TalkBack reads filename +
//     subtitle before any action row.
//   - Action rows inherit Role.Button semantics from [FoldioBottomSheet]'s
//     clickable Row + the icon's contentDescription = action label.
//   - Destructive (Delete) row tints text + icon with `colorScheme.error`
//     while keeping a 48dp touch target.
// ---------------------------------------------------------------------------

/**
 * Kind of item the actions sheet targets. Sealed so the action list and
 * header copy are derived internally — callers never juggle string lookups.
 *
 * @property name Primary display name (filename for files, folder name for
 *   folders). Ellipsizes single-line at the end.
 * @property subtitle Secondary muted line. Files: `"1.8 MB · PDF Document"`
 *   per Figma state 3. Folders: `"12 files · Yesterday"` per Figma state 12.
 */
sealed interface ItemActionsKind {
    val name: String
    val subtitle: String

    /**
     * File context-menu variant. Renders the file-type icon plate using
     * [extension] (e.g. `"pdf"` → red PDF glyph).
     */
    data class File(
        override val name: String,
        override val subtitle: String,
        val extension: String?,
    ) : ItemActionsKind

    /** Folder context-menu variant. Renders the generic folder icon. */
    data class Folder(
        override val name: String,
        override val subtitle: String,
    ) : ItemActionsKind
}

/**
 * Per-item context-menu bottom sheet per Figma `item-actions-sheet`
 * (1150:2627). See file-level KDoc for the full action matrix.
 *
 * [onDownload], [onEdit] and [onShowVersions] are ignored when [item] is a
 * [ItemActionsKind.Folder] — Figma's folder variant does not surface those
 * actions. We still accept the parameter (instead of making it nullable) so
 * callers can pass the same dispatch lambda for both file and folder rows
 * without `if (kind is File)` branching.
 *
 * @param item Sealed kind driving header copy + action list.
 * @param onRename Always shown.
 * @param onMove Always shown.
 * @param onCopy Always shown.
 * @param onDownload File-only — ignored for folders. Exports the plaintext into
 *   the device Downloads folder (`ExternalEditor.download`, #298), fetching the
 *   ciphertext on demand when not cached. Shown for every file; disabled only
 *   when offline AND not cached. Distinct from [onAvailableOffline] which pins to
 *   the internal encrypted cache.
 * @param onAvailableOffline File-only — ignored for folders. Pins the file's
 *   ciphertext to the internal `download_cipher_cache/` so it's accessible
 *   offline (`DownloadRepository.queueDownload`). Visible from Settings →
 *   Offline Files. W5' preview pivot — split out from the old "Download" row
 *   which previously did this implicitly. Default no-op for back-compat.
 * @param onEdit File-only — ignored for folders (#196). Opens the file in
 *   another app for external editing (`ExternalEditor`). On Home / Recents this
 *   routes into Files where the download-gating lives; default no-op for callers
 *   that don't wire editing.
 * @param onShowVersions File-only — opens the per-file Version History screen
 *   (AC-005-003). Inserted between Share and Delete in the file variant per
 *   design-cache §7 resolution. Ignored for folders (folders have no
 *   versions). Callers that don't yet wire versioning can pass a no-op.
 * @param isEditGating File-only — when true the Edit row shows a "Preparing to
 *   edit…" label and is non-tappable while the caller is download-gating this
 *   item for external editing (Files' ADR-020 affordance). Default false so
 *   Home / Recents, which route Edit into Files rather than gating in-place,
 *   render the plain "Edit" label.
 * @param onDelete Always shown (destructive tint).
 * @param onDismiss Sheet drag-to-dismiss / scrim tap.
 * @param footerText Optional muted footer line ("Modified Mar 13, 2026 ·
 *   Syncing…"). Reserved for a follow-up — [FoldioBottomSheet] currently
 *   exposes only a header slot. Accept the parameter for API symmetry with
 *   Figma states 3/12 so wave consumers don't churn the signature.
 * @param sheetState Hoisted modal sheet state. Default suffices for the
 *   common case; pass a custom instance to dismiss programmatically.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldioItemActionsSheet(
    item: ItemActionsKind,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onEdit: () -> Unit = {},
    onAvailableOffline: () -> Unit = {},
    onRemoveOffline: () -> Unit = {},
    isAvailableOffline: Boolean = false,
    onShowVersions: () -> Unit = {},
    isOffline: Boolean = false,
    isDownloaded: Boolean = false,
    isEditGating: Boolean = false,
    footerText: String? = null,
    sheetState: SheetState = rememberModalBottomSheetState(),
) {
    val actions = actionsForKind(
        kind = item,
        onRename = onRename,
        onMove = onMove,
        onCopy = onCopy,
        onDownload = onDownload,
        onAvailableOffline = onAvailableOffline,
        onRemoveOffline = onRemoveOffline,
        isAvailableOffline = isAvailableOffline,
        onEdit = onEdit,
        onShowVersions = onShowVersions,
        onDelete = onDelete,
        isOffline = isOffline,
        isDownloaded = isDownloaded,
        isEditGating = isEditGating,
    )

    FoldioBottomSheet(
        onDismiss = onDismiss,
        actions = actions,
        modifier = modifier,
        sheetState = sheetState,
        header = {
            ItemActionsHeader(item = item)
        },
    )
    // [footerText] is part of the public API for symmetry with Figma states
    // 3/12 ("Modified Mar 13, 2026 · Syncing…") but [FoldioBottomSheet]
    // currently exposes only a header slot. Follow-up: extend the bottom
    // sheet primitive with a footer slot OR have the caller surface a
    // snackbar with the footer text after dismissal.
    @Suppress("UNUSED_PARAMETER")
    val unusedFooter = footerText
}

@Composable
private fun ItemActionsHeader(item: ItemActionsKind) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics { traversalIndex = -1f },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FileTypeIcon(
            isFolder = item is ItemActionsKind.Folder,
            extension = (item as? ItemActionsKind.File)?.extension,
        )
        HorizontalSpacer(width = 12.dp)
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Build the action list for the given kind. Uses `material-icons-extended`
 * (already a project dependency via `composeApp/build.gradle.kts:92`) so each
 * row carries its bespoke Figma glyph instead of a placeholder. Wave consumers
 * can still override icons per-action via [BottomSheetAction] when wiring
 * this sheet for non-Files contexts.
 */
@Composable
private fun actionsForKind(
    kind: ItemActionsKind,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onDownload: () -> Unit,
    onAvailableOffline: () -> Unit,
    onRemoveOffline: () -> Unit,
    isAvailableOffline: Boolean,
    onEdit: () -> Unit,
    onShowVersions: () -> Unit,
    onDelete: () -> Unit,
    isOffline: Boolean,
    isDownloaded: Boolean,
    isEditGating: Boolean,
): List<BottomSheetAction> {
    // Writes are blocked while offline (no offline write queue in v1), matching
    // the Files section's FileContextMenu gating: Rename / Move / Copy / Delete
    // disable, and "Available offline" (which must download) disables too. Edit
    // stays enabled only when the file is already downloaded. Local-only rows —
    // Download (SAF export of pinned plaintext), Remove-from-offline (evict),
    // Versions (own screen handles offline) — remain enabled.
    val writesEnabled = !isOffline
    val renameLabel = stringResource(Res.string.action_rename)
    val moveLabel = stringResource(Res.string.action_move)
    val copyLabel = stringResource(Res.string.action_copy)
    val downloadLabel = stringResource(Res.string.action_download)
    val availableOfflineLabel = stringResource(Res.string.action_available_offline)
    val removeOfflineLabel = stringResource(Res.string.offline_files_remove_action)
    // ADR-020 (Files): while download-gating the item for external editing the
    // Edit row reads "Preparing to edit <name>…" and is disabled. Off by
    // default (Home / Recents route Edit into Files rather than gating here).
    val editLabel = if (isEditGating) {
        stringResource(Res.string.external_edit_preparing, kind.name)
    } else {
        stringResource(Res.string.file_action_edit)
    }
    val versionsLabel = stringResource(Res.string.versions_action_versions)
    val deleteLabel = stringResource(Res.string.action_delete)

    return buildList {
        add(
            BottomSheetAction(
                icon = Icons.Filled.Edit,
                label = renameLabel,
                onClick = onRename,
                enabled = writesEnabled,
            ),
        )
        add(
            BottomSheetAction(
                icon = Icons.AutoMirrored.Filled.DriveFileMove,
                label = moveLabel,
                onClick = onMove,
                enabled = writesEnabled,
            ),
        )
        add(
            BottomSheetAction(
                icon = Icons.Filled.FileCopy,
                label = copyLabel,
                onClick = onCopy,
                enabled = writesEnabled,
            ),
        )
        if (kind is ItemActionsKind.File) {
            // #298 — Download exports to the device Downloads folder for ANY file:
            // the ciphertext is fetched on demand when not already cached, so this
            // is no longer gated to pinned files (reverts the #297 interim gate).
            // The one case it can't satisfy is offline AND not cached — nothing
            // local to export and no network to fetch — so disable it then, the
            // same condition as Edit below.
            add(
                BottomSheetAction(
                    icon = Icons.Filled.Download,
                    label = downloadLabel,
                    onClick = onDownload,
                    enabled = isDownloaded || !isOffline,
                ),
            )
            // W5' preview pivot — the pin-to-cache affordance. #288: when the
            // file is already pinned (available offline) it flips to "Remove
            // from offline" (evict) so a single row toggles both directions.
            if (isAvailableOffline) {
                // Eviction is a local op — leave it enabled offline.
                add(
                    BottomSheetAction(
                        icon = Icons.Filled.CloudOff,
                        label = removeOfflineLabel,
                        onClick = onRemoveOffline,
                    ),
                )
            } else {
                // Pinning must download the ciphertext — needs a connection.
                add(
                    BottomSheetAction(
                        icon = Icons.Filled.OfflinePin,
                        label = availableOfflineLabel,
                        onClick = onAvailableOffline,
                        enabled = !isOffline,
                    ),
                )
            }
            // #196 — "Edit" row (file-only). Opens the file in another app for
            // external editing. Offline it's only possible when the file is
            // already downloaded (matches Files' canEdit gating); also disabled
            // while [isEditGating] (a download fetch is already in flight).
            add(
                BottomSheetAction(
                    icon = Icons.Filled.EditNote,
                    label = editLabel,
                    onClick = onEdit,
                    enabled = (isDownloaded || !isOffline) && !isEditGating,
                ),
            )
            // AC-005-003 / design-cache §7 — "Versions" entry inserted between
            // Edit and Delete. Folder variant intentionally omits this row
            // (folders have no version history).
            add(
                BottomSheetAction(
                    icon = Icons.Filled.History,
                    label = versionsLabel,
                    onClick = onShowVersions,
                ),
            )
        }
        add(
            BottomSheetAction(
                icon = Icons.Filled.Delete,
                label = deleteLabel,
                isDestructive = true,
                onClick = onDelete,
                enabled = writesEnabled,
            ),
        )
    }
}
