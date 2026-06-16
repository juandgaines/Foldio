package com.plcoding.foldio.settings.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.components.FoldioSegmentedStorageBar
import com.plcoding.foldio.core.designsystem.components.StorageBarSegment
import com.plcoding.foldio.core.designsystem.components.formatStorageBytes
import com.plcoding.foldio.core.designsystem.modifier.foldioShimmer
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.core.designsystem.theme.extended
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.settings_device_storage_legend_foldio
import foldio.composeapp.generated.resources.settings_device_storage_legend_foldio_cache
import foldio.composeapp.generated.resources.settings_device_storage_legend_free
import foldio.composeapp.generated.resources.settings_device_storage_legend_other_apps
import foldio.composeapp.generated.resources.settings_device_storage_subtitle
import foldio.composeapp.generated.resources.settings_device_storage_title
import foldio.composeapp.generated.resources.settings_device_storage_used_of
import org.jetbrains.compose.resources.stringResource

/**
 * Device storage breakdown card — Figma `device-storage-card`
 * ([2730:14321](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=2730-14321)).
 *
 * Header (storage icon + title/subtitle) → "X of Y used" line → the segmented
 * [FoldioSegmentedStorageBar] → a 4-row legend (rounded-square dot + label +
 * right-aligned byte value). All byte values format via [formatStorageBytes].
 *
 * Takes the resolved byte counts as primitives (not the domain `DeviceStorageReport`)
 * so the card stays a pure presentation piece, decoupled from the data layer — the
 * Settings screen maps the report into these params. When [report] is null the card
 * renders a [DeviceStorageCardSkeleton] instead (loading / error → no blank, no zeros).
 *
 * Colour mapping (per design cache `device-storage-card.md`):
 * - Other apps → `extended.fileKindVersionHistory` (#64748B exact)
 * - Foldio → `colorScheme.primary` (#4F8EF7 exact)
 * - Foldio cache → `extended.warning` (#F5A623 exact)
 * - Free legend dot → `onSurfaceVariant` (FLAG-3: #5B5B66 has no token; the brighter
 *   neutral is the designer-recommended map)
 * - bar track / Free remainder → `extended.outlineSubtle` (#2A2A30)
 */
@Composable
fun DeviceStorageCard(
    report: DeviceStorageCardData?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.extended.surfaceElevated)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag("settings-device-storage-card"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DeviceStorageHeader()
        if (report == null) {
            DeviceStorageCardSkeleton()
        } else {
            DeviceStorageBody(report)
        }
    }
}

@Composable
private fun DeviceStorageHeader() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.Storage,
            contentDescription = null,
            // Header icon tint #a8a8b3 has no exact token; onSurfaceVariant is the
            // nearest neutral (see design cache settings FLAG-2).
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(Res.string.settings_device_storage_title),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(Res.string.settings_device_storage_subtitle),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DeviceStorageBody(report: DeviceStorageCardData) {
    Text(
        text = stringResource(
            Res.string.settings_device_storage_used_of,
            formatStorageBytes(report.usedBytes),
            formatStorageBytes(report.totalBytes),
        ),
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth(),
    )

    val ext = MaterialTheme.colorScheme.extended
    val otherAppsColor = ext.fileKindVersionHistory
    val foldioColor = MaterialTheme.colorScheme.primary
    val cacheColor = ext.warning
    // FLAG-3: the Free legend dot (#5B5B66) has no token; onSurfaceVariant is the
    // brighter neutral the designer recommended in lieu of a new storageFree token.
    val freeColor = MaterialTheme.colorScheme.onSurfaceVariant

    FoldioSegmentedStorageBar(
        segments = listOf(
            StorageBarSegment(bytes = report.otherAppsBytes, color = otherAppsColor),
            StorageBarSegment(bytes = report.foldioBytes, color = foldioColor),
            StorageBarSegment(bytes = report.foldioCacheBytes, color = cacheColor),
        ),
        freeBytes = report.freeBytes,
        modifier = Modifier.testTag("settings-device-storage-bar"),
    )

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        LegendRow(
            dotColor = otherAppsColor,
            label = stringResource(Res.string.settings_device_storage_legend_other_apps),
            value = formatStorageBytes(report.otherAppsBytes),
        )
        LegendRow(
            dotColor = foldioColor,
            label = stringResource(Res.string.settings_device_storage_legend_foldio),
            value = formatStorageBytes(report.foldioBytes),
        )
        LegendRow(
            dotColor = cacheColor,
            label = stringResource(Res.string.settings_device_storage_legend_foldio_cache),
            value = formatStorageBytes(report.foldioCacheBytes),
        )
        LegendRow(
            dotColor = freeColor,
            label = stringResource(Res.string.settings_device_storage_legend_free),
            value = formatStorageBytes(report.freeBytes),
        )
    }
}

@Composable
private fun LegendRow(
    dotColor: Color,
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(dotColor),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
        )
    }
}

/**
 * Loading placeholder — a shimmering used-line, bar, and four legend rows so the
 * card keeps its geometry while [DeviceStorageCardData] resolves (REL — never a
 * blank surface or zeros). [foldioShimmer] short-circuits under inspection mode so
 * goldens stay deterministic.
 */
@Composable
private fun DeviceStorageCardSkeleton() {
    val base = MaterialTheme.colorScheme.surfaceVariant
    Box(
        modifier = Modifier
            .fillMaxWidth(0.5f)
            .height(16.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(base)
            .foldioShimmer(),
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(base)
            .foldioShimmer(),
    )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(4) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.7f)
                    .height(14.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(base)
                    .foldioShimmer(),
            )
        }
    }
}

/**
 * Primitive view-data for [DeviceStorageCard] — the Settings layer maps the domain
 * `DeviceStorageReport` into this so the card never imports the data/domain type.
 * `usedBytes` = total − free; the four segment counts sum (with free) to total.
 */
data class DeviceStorageCardData(
    val totalBytes: Long,
    val freeBytes: Long,
    val otherAppsBytes: Long,
    val foldioBytes: Long,
    val foldioCacheBytes: Long,
) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0L)
}

@Preview
@Composable
private fun DeviceStorageCardPreview() {
    FoldioTheme {
        DeviceStorageCard(
            report = DeviceStorageCardData(
                totalBytes = 128_000_000_000L,
                freeBytes = 84_900_000_000L,
                otherAppsBytes = 38_100_000_000L,
                foldioBytes = 4_200_000_000L,
                foldioCacheBytes = 820_000_000L,
            ),
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Preview
@Composable
private fun DeviceStorageCardLoadingPreview() {
    FoldioTheme {
        DeviceStorageCard(report = null, modifier = Modifier.padding(16.dp))
    }
}
