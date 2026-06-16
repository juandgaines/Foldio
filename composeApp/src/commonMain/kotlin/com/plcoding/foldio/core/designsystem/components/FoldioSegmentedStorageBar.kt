package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.core.designsystem.theme.extended

/**
 * One filled portion of a [FoldioSegmentedStorageBar]. [bytes] drives the segment's
 * proportional width; [color] is the fill. The "free" remainder is NOT a segment —
 * it renders as the bare track (see [FoldioSegmentedStorageBar]).
 */
data class StorageBarSegment(
    val bytes: Long,
    val color: Color,
)

/**
 * Device-storage breakdown bar — Figma `device-storage-card` (2730:14321). A single
 * horizontal track with filled segments laid left→right, each sized proportional to
 * its byte count; the unfilled remainder is the bare [trackColor] ("Free").
 *
 * STATELESS by contract (DS components hold no app state): the caller passes resolved
 * byte counts + colours. Widths are computed from `bytes / total`, where total =
 * sum(segments) + [freeBytes]. When the total is 0 the bar renders as an empty track
 * (no divide-by-zero — [U2-ERR-003]).
 *
 * Visuals: height 8dp, corner radius 4dp, 2dp gap between filled segments, the whole
 * track clipped to the rounded shape so the segments inherit the rounded ends.
 */
@Composable
fun FoldioSegmentedStorageBar(
    segments: List<StorageBarSegment>,
    freeBytes: Long,
    modifier: Modifier = Modifier,
    trackColor: Color = MaterialTheme.colorScheme.extended.outlineSubtle,
) {
    val total = segments.sumOf { it.bytes.coerceAtLeast(0L) } +
        freeBytes.coerceAtLeast(0L)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(BAR_HEIGHT)
            .clip(RoundedCornerShape(BAR_RADIUS))
            .background(trackColor),
    ) {
        // Gate (not early-return): nothing to fill → just the bare track, no Row.
        if (total > 0L) {
            Row(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
                // Filled segments only; the trailing remainder stays the bare track so the
                // "Free" portion reads as empty space (matches Figma — Free is not a fill).
                // Count actually-rendered fills (not the list index) so a leading
                // zero-byte segment doesn't emit a stray leading gap.
                var renderedCount = 0
                segments.forEach { segment ->
                    val fraction = (segment.bytes.coerceAtLeast(0L).toFloat() / total.toFloat())
                    if (fraction <= 0f) return@forEach
                    if (renderedCount++ > 0) {
                        // 2dp gap between filled segments (drawn as a transparent slot so the
                        // dark track shows through between fills).
                        Box(modifier = Modifier.width(SEGMENT_GAP).fillMaxHeight())
                    }
                    Box(
                        modifier = Modifier
                            .weight(fraction)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(BAR_RADIUS))
                            .background(segment.color),
                    )
                }
            // The free remainder occupies the rest of the row as bare track. Modelled as
            // a weighted spacer so the filled segments stay proportional to the total
            // (not just to the sum of the fills).
            val filledFraction = segments.sumOf {
                it.bytes.coerceAtLeast(0L)
            }.toFloat() / total.toFloat()
            val freeFraction = (1f - filledFraction).coerceAtLeast(0f)
            if (freeFraction > 0f) {
                Box(modifier = Modifier.weight(freeFraction).fillMaxHeight())
            }
            }
        }
    }
}

private val BAR_HEIGHT = 8.dp
private val BAR_RADIUS = 4.dp
private val SEGMENT_GAP = 2.dp

@Preview
@Composable
private fun FoldioSegmentedStorageBarPreview() {
    FoldioTheme {
        FoldioSegmentedStorageBar(
            segments = listOf(
                StorageBarSegment(
                    bytes = 38_100_000_000L,
                    color = MaterialTheme.colorScheme.extended.fileKindVersionHistory,
                ),
                StorageBarSegment(
                    bytes = 4_200_000_000L,
                    color = MaterialTheme.colorScheme.primary,
                ),
                StorageBarSegment(
                    bytes = 820_000_000L,
                    color = MaterialTheme.colorScheme.extended.warning,
                ),
            ),
            freeBytes = 84_900_000_000L,
            modifier = Modifier.padding(16.dp),
        )
    }
}
