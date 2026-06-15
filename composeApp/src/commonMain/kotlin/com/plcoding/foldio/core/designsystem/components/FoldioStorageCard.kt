package com.plcoding.foldio.core.designsystem.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.extended
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.ds_storage_card_sync_offline
import foldio.composeapp.generated.resources.ds_storage_card_sync_synced
import foldio.composeapp.generated.resources.ds_storage_card_sync_syncing
import foldio.composeapp.generated.resources.ds_storage_card_sync_syncing_count
import foldio.composeapp.generated.resources.storage_label
import foldio.composeapp.generated.resources.storage_used_of
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/**
 * Per Figma `storage-card` ([828:294](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=828-294)).
 *
 * Two layouts:
 * - [StorageCardLayout.ROW] — 362×84dp. Multi-segment donut (by [StorageSegment])
 *   left of label/bytes, plated sync badge on the right with a vertical divider
 *   before the sync block. Container uses `extended.surfaceElevated` with a 1dp
 *   `extended.outlineSubtle` border. Updated 2026-05-12 per DSM-004.
 * - [StorageCardLayout.COLUMN] — 260×241dp. Large central single-tint donut with
 *   centred percent text, label below, sync row at the bottom.
 *
 * Three sync states (independent of fraction-based threshold colouring):
 * SYNCED / SYNCING / OFFLINE.
 */
enum class StorageCardLayout {
    ROW,

    // Note: Figma frame tagged "[z-deprecated 2026-04-23]"; kept for parity until designer
    // removes from the master. Master 828:294 still exposes COLUMN as a public variant.
    COLUMN,
}

enum class SyncCardState {
    SYNCED,
    SYNCING,
    OFFLINE,
}

/**
 * One slice of the Row-variant multi-segment donut. [fraction] is the share of
 * total storage taken by [kind] (0f..1f). Segments do not have to sum to 1f —
 * any remainder is rendered as the unfilled track.
 */
data class StorageSegment(
    val kind: FoldioFileKind,
    val fraction: Float,
)

@Composable
fun FoldioStorageCard(
    usedBytes: Long,
    totalBytes: Long,
    syncState: SyncCardState,
    modifier: Modifier = Modifier,
    layout: StorageCardLayout = StorageCardLayout.ROW,
    breakdown: List<StorageSegment> = emptyList(),
    syncingItemCount: Int? = null,
) {
    val fraction = if (totalBytes > 0L) {
        (usedBytes.coerceAtLeast(0L).toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    when (layout) {
        StorageCardLayout.ROW -> StorageCardRow(
            syncState = syncState,
            fraction = fraction,
            usedBytes = usedBytes,
            totalBytes = totalBytes,
            breakdown = breakdown,
            modifier = modifier,
        )
        StorageCardLayout.COLUMN -> StorageCardColumn(
            syncState = syncState,
            fraction = fraction,
            usedBytes = usedBytes,
            totalBytes = totalBytes,
            syncingItemCount = syncingItemCount,
            modifier = modifier,
        )
    }
}

// ---------------- Row variant (DSM-004 rewrite) ----------------

@Composable
private fun StorageCardRow(
    syncState: SyncCardState,
    fraction: Float,
    usedBytes: Long,
    totalBytes: Long,
    breakdown: List<StorageSegment>,
    modifier: Modifier,
) {
    val container = MaterialTheme.colorScheme.extended.surfaceElevated
    val border = MaterialTheme.colorScheme.extended.outlineSubtle
    val percentColor = when (syncState) {
        SyncCardState.OFFLINE -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurface
    }
    val isOffline = syncState == SyncCardState.OFFLINE
    val segmentTrack = MaterialTheme.colorScheme.surface

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(container)
            .border(1.dp, border, RoundedCornerShape(14.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier.size(56.dp),
            contentAlignment = Alignment.Center,
        ) {
            StorageSegmentDonut(
                segments = breakdown,
                fallbackFraction = fraction,
                isOffline = isOffline,
                diameter = 56.dp,
                stroke = 6.dp,
                trackColor = segmentTrack,
            )
            Text(
                text = "${(fraction * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = percentColor,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(Res.string.storage_label),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            VerticalSpacer(height = 2.dp)
            Text(
                text = stringResource(
                    Res.string.storage_used_of,
                    formatStorageBytes(usedBytes),
                    formatStorageBytes(totalBytes),
                ),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(
            modifier = Modifier
                .width(1.dp)
                .height(40.dp)
                .background(border),
        )
        SyncBlockRow(syncState = syncState)
    }
}

@Composable
private fun SyncBlockRow(syncState: SyncCardState) {
    val (icon, plate, iconTint, labelTint, labelText) = syncBlockTokens(syncState)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(plate),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = labelText,
            style = MaterialTheme.typography.labelSmall,
            color = labelTint,
        )
    }
}

private data class SyncBlockTokens(
    val icon: ImageVector,
    val plate: Color,
    val iconTint: Color,
    val labelTint: Color,
    val labelText: String,
)

@Composable
private fun syncBlockTokens(syncState: SyncCardState): SyncBlockTokens = when (syncState) {
    // Per Figma 828:294: Synced plate #0F2A1F + icon #23C55E + label #3DD68C.
    // `extended.success` (#23C55E) maps cleanly to icon/plate-derivation; label tint is
    // brighter than the success token — accepted drift, reusing extended.success keeps
    // the token surface small (alternative was a new `successBright` token nobody else uses).
    SyncCardState.SYNCED -> SyncBlockTokens(
        icon = Icons.Default.Check,
        plate = Color(0xFF0F2A1F),
        iconTint = MaterialTheme.colorScheme.extended.success,
        labelTint = MaterialTheme.colorScheme.extended.success,
        labelText = stringResource(Res.string.ds_storage_card_sync_synced),
    )
    SyncCardState.SYNCING -> SyncBlockTokens(
        icon = Icons.Default.Sync,
        plate = Color(0xFF1C2C4A),
        iconTint = MaterialTheme.colorScheme.primary,
        labelTint = MaterialTheme.colorScheme.primary,
        labelText = stringResource(Res.string.ds_storage_card_sync_syncing),
    )
    SyncCardState.OFFLINE -> SyncBlockTokens(
        icon = Icons.Default.CloudOff,
        plate = Color(0xFF25252B),
        iconTint = MaterialTheme.colorScheme.extended.offline,
        labelTint = MaterialTheme.colorScheme.onSurface,
        labelText = stringResource(Res.string.ds_storage_card_sync_offline),
    )
}

// ---------------- Column variant ----------------

@Composable
private fun StorageCardColumn(
    syncState: SyncCardState,
    fraction: Float,
    usedBytes: Long,
    totalBytes: Long,
    syncingItemCount: Int?,
    modifier: Modifier,
) {
    // Note: matches Figma 828:294 Column container; not promoted to a token because no
    // other consumer (same scoping pattern as the Row variant's plate backgrounds).
    val container = Color(0xFF1B1B1F)
    val (badgeStatus, tint, label) = when (syncState) {
        SyncCardState.SYNCED -> Triple(
            ItemSyncStatus.SYNCED,
            MaterialTheme.colorScheme.extended.success,
            stringResource(Res.string.ds_storage_card_sync_synced),
        )
        SyncCardState.SYNCING -> Triple(
            ItemSyncStatus.SYNCING,
            MaterialTheme.colorScheme.primary,
            if (syncingItemCount != null) {
                stringResource(Res.string.ds_storage_card_sync_syncing_count, syncingItemCount)
            } else {
                stringResource(Res.string.ds_storage_card_sync_syncing)
            },
        )
        SyncCardState.OFFLINE -> Triple(
            ItemSyncStatus.UNAVAILABLE,
            MaterialTheme.colorScheme.extended.offline,
            stringResource(Res.string.ds_storage_card_sync_offline),
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(container)
            // Border hex differs from the Row variant's #2A2A30 by 2 in the blue channel —
            // intentional in Figma 828:294 Column. Same accepted-drift inline-literal pattern.
            .border(1.dp, Color(0xFF2A2A32), RoundedCornerShape(16.dp))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            StorageDonut(
                fraction = fraction,
                diameter = 96.dp,
                stroke = 10.dp,
                indicatorColor = tint,
                // Container is #1B1B1F (per DRIFT fix); colorScheme.surface (#1A1A1F) would
                // render an invisible track. extended.outlineSubtle (#2A2A30) gives the
                // faint visible ring shown in Figma 828:294 Column variants.
                trackColor = MaterialTheme.colorScheme.extended.outlineSubtle,
            )
            Text(
                text = "${(fraction * 100).roundToInt()}%",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        VerticalSpacer(height = 16.dp)
        Text(
            text = stringResource(Res.string.storage_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        VerticalSpacer(height = 4.dp)
        Text(
            text = stringResource(
                Res.string.storage_used_of,
                formatStorageBytes(usedBytes),
                formatStorageBytes(totalBytes),
            ),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        VerticalSpacer(height = 12.dp)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SyncStatusIndicator(
                syncStatus = badgeStatus,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = tint,
            )
        }
    }
}

// ---------------- Donut renderers ----------------

/**
 * Multi-segment donut for the Row variant. Each non-zero [segments] entry draws a
 * clockwise arc tinted per its [FoldioFileKind]. Any unused fraction renders as the
 * track. When [isOffline] is true, all segments collapse to a single neutral grey
 * — sync state takes visual precedence over per-kind tinting. If [segments] is
 * empty, falls back to a single arc of [fallbackFraction] in the documents tint
 * so the donut is never blank (covers the "no breakdown data yet" case).
 */
@Composable
private fun StorageSegmentDonut(
    segments: List<StorageSegment>,
    fallbackFraction: Float,
    isOffline: Boolean,
    diameter: Dp,
    stroke: Dp,
    trackColor: Color,
) {
    val offlineTint = MaterialTheme.colorScheme.extended.offline
    val ext = MaterialTheme.colorScheme.extended
    val palette = remember(ext) {
        mapOf(
            FoldioFileKind.IMAGES to ext.fileKindImages,
            FoldioFileKind.VIDEOS to ext.fileKindVideos,
            FoldioFileKind.DOCUMENTS to ext.fileKindDocuments,
            FoldioFileKind.AUDIO to ext.fileKindAudio,
            FoldioFileKind.ARCHIVES to ext.fileKindArchives,
            FoldioFileKind.OTHER to ext.fileKindOther,
            FoldioFileKind.VERSION_HISTORY to ext.fileKindVersionHistory,
        )
    }
    val fallbackTint = ext.fileKindDocuments
    val tintFor: (FoldioFileKind) -> Color = if (isOffline) {
        { offlineTint }
    } else {
        { kind -> palette[kind] ?: fallbackTint }
    }

    val nonZero = segments.filter { it.fraction > 0f }
    // Animate the sweep so the donut grows/shrinks toward new totals instead of
    // snapping. The fallback single-arc animates its fraction directly; the
    // multi-segment path animates the aggregate fill and scales each segment by
    // that ratio (loop-safe — no per-segment composable calls), so proportions
    // settle while the whole arc eases to its new length.
    val animatedFallback = animatedStorageFraction(fallbackFraction)
    val targetTotal = nonZero.fold(0f) { acc, s -> acc + s.fraction.coerceIn(0f, 1f) }
        .coerceIn(0f, 1f)
    val animatedTotal = animatedStorageFraction(targetTotal)
    val segmentScale = if (targetTotal > 0f) animatedTotal / targetTotal else 1f

    Canvas(modifier = Modifier.size(diameter)) {
        val strokePx = stroke.toPx()
        val arcSize = Size(size.width - strokePx, size.height - strokePx)
        val topLeft = Offset(strokePx / 2f, strokePx / 2f)

        drawArc(
            color = trackColor,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokePx),
        )

        if (nonZero.isEmpty()) {
            val safe = animatedFallback.coerceIn(0f, 1f)
            if (safe > 0f) {
                drawArc(
                    color = if (isOffline) offlineTint else fallbackTint,
                    startAngle = -90f,
                    sweepAngle = 360f * safe,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }
            return@Canvas
        }

        var start = -90f
        nonZero.forEach { segment ->
            val sweep = 360f * segment.fraction.coerceIn(0f, 1f) * segmentScale
            drawArc(
                color = tintFor(segment.kind),
                startAngle = start,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx),
            )
            start += sweep
        }
    }
}

/**
 * Single-tint donut for the Column variant. Track is rendered at full circle in
 * [trackColor]; fill is a foreground arc starting at 12 o'clock (-90°) and
 * sweeping clockwise to [fraction] · 360°. Stroke uses ROUND caps to match the
 * rounded-end pill in `progress-bar`.
 */
@Composable
private fun StorageDonut(
    fraction: Float,
    diameter: Dp,
    stroke: Dp,
    indicatorColor: Color,
    trackColor: Color,
) {
    val safeFraction = animatedStorageFraction(fraction.coerceIn(0f, 1f))
    Canvas(modifier = Modifier.size(diameter)) {
        val strokePx = stroke.toPx()
        val arcSize = Size(size.width - strokePx, size.height - strokePx)
        val topLeft = Offset(strokePx / 2f, strokePx / 2f)

        drawArc(
            color = trackColor,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round),
        )
        if (safeFraction > 0f) {
            drawArc(
                color = indicatorColor,
                startAngle = -90f,
                sweepAngle = 360f * safeFraction,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
        }
    }
}

/**
 * Eases a storage fill value toward its target so the donut arc animates on
 * change instead of snapping. Short-circuits under [LocalInspectionMode] (snaps
 * straight to the target) so screenshot goldens stay deterministic — same
 * convention as `Modifier.foldioShimmer()`.
 */
@Composable
private fun animatedStorageFraction(target: Float): Float {
    if (LocalInspectionMode.current) return target
    val animated by animateFloatAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
        label = "storage-arc",
    )
    return animated
}
