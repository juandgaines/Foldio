package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.extended
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.ds_storage_breakdown_subtitle
import foldio.composeapp.generated.resources.ds_storage_breakdown_title
import org.jetbrains.compose.resources.stringResource

/**
 * Per Figma `storage-breakdown-card` ([2235:13979](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=2235-13979)).
 *
 * Three layouts driven by [StorageBreakdownLayout]:
 * - [StorageBreakdownLayout.PHONE] — 362dp wide, 2-col grid (3 rows × 2 cols).
 * - [StorageBreakdownLayout.TABLET] — 488dp wide, 2-col flex grid (cols `flex 1`).
 * - [StorageBreakdownLayout.PHONE_LANDSCAPE] — 260dp wide, single-column list with
 *   an inline (stacked) header instead of the wide left-col header used by the
 *   other two.
 *
 * Composes a header (title + subtitle), a body of [FoldioStorageBreakdownItem]
 * legend rows, and an optional version-history footer separated by a 0.5dp
 * divider. All layouts share the same container (`extended.surfaceElevated`,
 * 14dp padding/radius/gap, no border) — only the body arrangement differs.
 */
enum class StorageBreakdownLayout {
    PHONE,
    TABLET,
    PHONE_LANDSCAPE,
}

data class FoldioStorageBreakdownItem(
    val kind: FoldioFileKind,
    val bytes: Long,
    val isEmpty: Boolean = false,
)

@Composable
fun FoldioStorageBreakdownCard(
    breakdown: List<FoldioStorageBreakdownItem>,
    modifier: Modifier = Modifier,
    versionHistory: FoldioStorageBreakdownItem? = null,
    reserved: FoldioStorageBreakdownItem? = null,
    layout: StorageBreakdownLayout = StorageBreakdownLayout.PHONE,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.extended.surfaceElevated)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        BreakdownHeader()
        when (layout) {
            StorageBreakdownLayout.PHONE,
            StorageBreakdownLayout.TABLET -> BreakdownGrid(items = breakdown)
            StorageBreakdownLayout.PHONE_LANDSCAPE -> BreakdownColumnList(items = breakdown)
        }
        if (versionHistory != null) {
            BreakdownDivider()
            LegendRow(item = versionHistory, kind = LegendRowKind.VersionHistory)
        }
        // Reserved (in-flight upload reservations) renders below Version history
        // as its own footer row — quota held by uploads that haven't finalized,
        // surfaced from GET /storage/usage → reservedBytes.
        if (reserved != null) {
            BreakdownDivider()
            LegendRow(item = reserved, kind = LegendRowKind.Reserved)
        }
    }
}

// ---------------- Header ----------------

@Composable
private fun BreakdownHeader() {
    Column {
        Text(
            text = stringResource(Res.string.ds_storage_breakdown_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(Res.string.ds_storage_breakdown_subtitle),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ---------------- Body layouts ----------------

@Composable
private fun BreakdownGrid(items: List<FoldioStorageBreakdownItem>) {
    // PHONE + TABLET — 2-col grid with `weight(1f)` cells so labels never truncate.
    // The two variants render via the same path; the width difference is driven by
    // the card's parent width, not the cell sizing strategy.
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                pair.forEach { item ->
                    Box(modifier = Modifier.weight(1f)) {
                        LegendRow(
                            item = item,
                            kind = if (item.isEmpty) LegendRowKind.Empty else LegendRowKind.Default,
                        )
                    }
                }
                if (pair.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun BreakdownColumnList(items: List<FoldioStorageBreakdownItem>) {
    // PHONE_LANDSCAPE — single-column list. 260dp wide forces vertical stacking.
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.forEach { item ->
            LegendRow(
                item = item,
                kind = if (item.isEmpty) LegendRowKind.Empty else LegendRowKind.Default,
            )
        }
    }
}

// ---------------- Divider ----------------

@Composable
private fun BreakdownDivider() {
    // 0.5dp visually; Compose rounds sub-dp values to 1px on most densities, so
    // hairline appearance is rendering-engine dependent. Color matches the
    // Figma stroke token (#2A2A30) via extended.outlineSubtle.
    Spacer(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(MaterialTheme.colorScheme.extended.outlineSubtle),
    )
}

// ---------------- LegendRow sub-component ----------------

private enum class LegendRowKind { Default, Empty, VersionHistory, Reserved }

@Composable
private fun LegendRow(
    item: FoldioStorageBreakdownItem,
    kind: LegendRowKind,
) {
    val ext = MaterialTheme.colorScheme.extended
    val dotColor = when (kind) {
        LegendRowKind.Default -> fileKindDotColor(item.kind, ext)
        LegendRowKind.Empty -> ext.fileKindOther
        LegendRowKind.VersionHistory -> ext.fileKindVersionHistory
        // Reserved = active uploads holding quota. Amber dot #F5A623 per Figma
        // 2688:14610 (the `extended.warning` token), reading as a live,
        // transient state distinct from the stored categories.
        LegendRowKind.Reserved -> ext.warning
    }
    val resolvedKind = when (kind) {
        LegendRowKind.Empty -> FoldioFileKind.OTHER
        LegendRowKind.VersionHistory -> FoldioFileKind.VERSION_HISTORY
        LegendRowKind.Reserved -> FoldioFileKind.RESERVED
        LegendRowKind.Default -> item.kind
    }
    val label = resolvedKind.label()
    val icon = resolvedKind.materialIcon()
    val bytesText = if (kind == LegendRowKind.Empty) "0 B" else formatStorageBytes(item.bytes)
    // Empty cells render at 55% opacity per Figma 2206:13408 spec — preserves the
    // row geometry while signalling "no files of this kind yet".
    val rowAlpha = if (kind == LegendRowKind.Empty) 0.55f else 1f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(20.dp)
            .alpha(rowAlpha),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Default + Empty use an 8dp circular dot; the footer rows (VersionHistory,
        // Reserved) use an 8×8 rounded-2dp square so they read as distinct markers.
        when (kind) {
            LegendRowKind.VersionHistory,
            LegendRowKind.Reserved -> Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(dotColor),
            )
            else -> Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(dotColor),
            )
        }
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ext.fileKindOther,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = bytesText,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
        )
    }
}

private fun fileKindDotColor(
    kind: FoldioFileKind,
    ext: com.plcoding.foldio.core.designsystem.theme.FoldioExtendedColors,
): Color = when (kind) {
    FoldioFileKind.IMAGES -> ext.fileKindImages
    FoldioFileKind.VIDEOS -> ext.fileKindVideos
    FoldioFileKind.DOCUMENTS -> ext.fileKindDocuments
    FoldioFileKind.AUDIO -> ext.fileKindAudio
    FoldioFileKind.ARCHIVES -> ext.fileKindArchives
    FoldioFileKind.OTHER -> ext.fileKindOther
    FoldioFileKind.VERSION_HISTORY -> ext.fileKindVersionHistory
    // Reserved isn't a stored category; its tint is supplied by the LegendRow
    // (primary) rather than an extended file-kind token. Fall back to OTHER if
    // ever rendered through this grid-dot path.
    FoldioFileKind.RESERVED -> ext.fileKindOther
}
