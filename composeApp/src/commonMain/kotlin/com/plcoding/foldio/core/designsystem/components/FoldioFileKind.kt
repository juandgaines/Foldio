package com.plcoding.foldio.core.designsystem.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.ds_file_kind_archives
import foldio.composeapp.generated.resources.ds_file_kind_audio
import foldio.composeapp.generated.resources.ds_file_kind_documents
import foldio.composeapp.generated.resources.ds_file_kind_images
import foldio.composeapp.generated.resources.ds_file_kind_other
import foldio.composeapp.generated.resources.ds_file_kind_reserved
import foldio.composeapp.generated.resources.ds_file_kind_version_history
import foldio.composeapp.generated.resources.ds_file_kind_videos
import org.jetbrains.compose.resources.stringResource

/**
 * Design-system file-kind enum consumed by [FoldioStorageCard] (Row multi-segment
 * donut) and [FoldioStorageBreakdownCard] (legend rows). Mirrors Figma 828:294 +
 * 2235:13979.
 *
 * Kept distinct from the feature-domain `FileKind` enum
 * (`filemanagement/domain/FileKind`) so design-system components do not depend on
 * a feature module. Reconciliation between the two palettes is tracked in
 * `home-recon.md` § 8 (out of scope for DSM-004).
 */
enum class FoldioFileKind {
    IMAGES,
    VIDEOS,
    DOCUMENTS,
    AUDIO,
    ARCHIVES,
    OTHER,
    VERSION_HISTORY,

    // Quota reserved by in-flight uploads (GET /storage/usage → reservedBytes).
    // Rendered as a breakdown footer row, like VERSION_HISTORY.
    RESERVED,
}

/**
 * Material Symbol per [FoldioFileKind]. Centralised so both the multi-segment
 * donut (PR1) and the breakdown legend rows (PR2) stay in sync.
 */
internal fun FoldioFileKind.materialIcon(): ImageVector = when (this) {
    FoldioFileKind.IMAGES -> Icons.Default.Image
    FoldioFileKind.VIDEOS -> Icons.Default.Videocam
    FoldioFileKind.DOCUMENTS -> Icons.Default.Description
    FoldioFileKind.AUDIO -> Icons.Default.MusicNote
    FoldioFileKind.ARCHIVES -> Icons.Default.Archive
    FoldioFileKind.OTHER -> Icons.Default.MoreHoriz
    FoldioFileKind.VERSION_HISTORY -> Icons.Default.History
    FoldioFileKind.RESERVED -> Icons.Default.CloudUpload
}

/**
 * Resolves the user-facing label for [FoldioFileKind] via string resources so the
 * breakdown card stays localisable.
 */
@Composable
internal fun FoldioFileKind.label(): String = when (this) {
    FoldioFileKind.IMAGES -> stringResource(Res.string.ds_file_kind_images)
    FoldioFileKind.VIDEOS -> stringResource(Res.string.ds_file_kind_videos)
    FoldioFileKind.DOCUMENTS -> stringResource(Res.string.ds_file_kind_documents)
    FoldioFileKind.AUDIO -> stringResource(Res.string.ds_file_kind_audio)
    FoldioFileKind.ARCHIVES -> stringResource(Res.string.ds_file_kind_archives)
    FoldioFileKind.OTHER -> stringResource(Res.string.ds_file_kind_other)
    FoldioFileKind.VERSION_HISTORY -> stringResource(Res.string.ds_file_kind_version_history)
    FoldioFileKind.RESERVED -> stringResource(Res.string.ds_file_kind_reserved)
}
