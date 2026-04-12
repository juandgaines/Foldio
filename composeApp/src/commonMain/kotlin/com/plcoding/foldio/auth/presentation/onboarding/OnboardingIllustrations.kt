package com.plcoding.foldio.auth.presentation.onboarding

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioAccent
import com.plcoding.foldio.core.designsystem.theme.FoldioPrimary
import com.plcoding.foldio.core.designsystem.theme.FoldioSuccess

/**
 * Onboarding illustrations — hand-coded Canvas approximations of the Figma
 * onboarding vectors (`1:721`, `1:749`, `1:775`). These are not pixel-perfect
 * exports from Figma — designer should follow up with real vector exports and
 * replace this file with `Image(painterResource(Res.drawable.onboarding_*))`.
 *
 * Delta-report finding: `ONB-ILLUS-1` (MUST FIX). Until real assets are
 * available, these three composables at least make each onboarding page
 * visually distinct and cohesive with the brand palette.
 *
 * All three illustrations share the same canvas footprint (260dp square) and
 * are rendered on a transparent background. They are decorative tiles with
 * their own internal contrast — NOT theme-adaptive — and render correctly on
 * both light and dark screen backgrounds because each tile starts with its
 * own disc backdrop. The brand references (`FoldioPrimary`, `FoldioAccent`,
 * `FoldioSuccess`) come from the shared brand palette; the remaining
 * neutrals live as file-private constants below because the auth-palette
 * constants they used to consume were deleted in DSM-002.
 */

// File-private illustration palette. Decorative tiles with their own internal
// contrast — NOT theme-adaptive. The tiles render correctly on both light and
// dark backgrounds because each starts with its own disc backdrop. Figma art
// uses raster PNGs so these hex values are authoritative for the code version.
// See Figma 309:33/309:54/309:75 (light raster) and 1:721/1:749/1:775 (dark).
private val IllustrationTileBackground = Color(0xFF1A1A1F) // disc backdrop
private val IllustrationElevatedChip = Color(0xFF222228)   // phone / laptop chips
private val IllustrationMutedDetail = Color(0xFF2A2A32)    // laptop base bar
private val IllustrationHighlight = Color(0xFFF2F2F7)      // file-line highlights, keyhole
private val IllustrationSignal = Color(0xFF8E8E9A)         // dashed signal arcs

private val IllustrationSize = 260.dp

/**
 * Step 1 — "Your files, everywhere". Figma node `1:721`.
 *
 * Visual: stacked file cards in purple/blue with a phone chip, a sync arrow,
 * and a laptop chip around them. Conveys multi-device file sync.
 */
@Composable
fun OnboardingFilesIllustration(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.size(IllustrationSize),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Background disc — subtle charcoal to separate from screen bg.
            drawRoundRect(
                color = IllustrationTileBackground,
                topLeft = Offset(x = 0f, y = 0f),
                size = Size(w, h),
                cornerRadius = CornerRadius(w * 0.18f, w * 0.18f),
            )

            // Card 1 (back): purple accent file card.
            val card1 = Rect(
                offset = Offset(x = w * 0.18f, y = h * 0.22f),
                size = Size(w * 0.54f, h * 0.40f),
            )
            drawRoundRect(
                color = FoldioAccent,
                topLeft = card1.topLeft,
                size = card1.size,
                cornerRadius = CornerRadius(w * 0.04f, w * 0.04f),
            )
            // Card 1 lines (file contents).
            drawFileLines(card1, lineColor = IllustrationHighlight.copy(alpha = 0.85f))

            // Card 2 (front): primary blue file card, offset down-right.
            val card2 = Rect(
                offset = Offset(x = w * 0.28f, y = h * 0.38f),
                size = Size(w * 0.54f, h * 0.40f),
            )
            drawRoundRect(
                color = FoldioPrimary,
                topLeft = card2.topLeft,
                size = card2.size,
                cornerRadius = CornerRadius(w * 0.04f, w * 0.04f),
            )
            drawFileLines(card2, lineColor = IllustrationHighlight.copy(alpha = 0.85f))

            // Phone chip (top-left): small vertical rounded rect.
            val phone = Rect(
                offset = Offset(x = w * 0.04f, y = h * 0.08f),
                size = Size(w * 0.14f, h * 0.22f),
            )
            drawRoundRect(
                color = IllustrationElevatedChip,
                topLeft = phone.topLeft,
                size = phone.size,
                cornerRadius = CornerRadius(w * 0.025f, w * 0.025f),
            )
            drawRoundRect(
                color = FoldioPrimary,
                topLeft = Offset(phone.left + w * 0.015f, phone.top + h * 0.03f),
                size = Size(phone.width - w * 0.03f, phone.height - h * 0.06f),
                cornerRadius = CornerRadius(w * 0.015f, w * 0.015f),
            )

            // Laptop chip (bottom-right): horizontal rounded rect with base.
            val laptopBody = Rect(
                offset = Offset(x = w * 0.66f, y = h * 0.66f),
                size = Size(w * 0.28f, h * 0.18f),
            )
            drawRoundRect(
                color = IllustrationElevatedChip,
                topLeft = laptopBody.topLeft,
                size = laptopBody.size,
                cornerRadius = CornerRadius(w * 0.02f, w * 0.02f),
            )
            drawRoundRect(
                color = FoldioPrimary,
                topLeft = Offset(laptopBody.left + w * 0.015f, laptopBody.top + h * 0.015f),
                size = Size(laptopBody.width - w * 0.03f, laptopBody.height - h * 0.04f),
                cornerRadius = CornerRadius(w * 0.01f, w * 0.01f),
            )
            // Laptop base bar.
            drawRoundRect(
                color = IllustrationMutedDetail,
                topLeft = Offset(laptopBody.left - w * 0.02f, laptopBody.bottom + h * 0.005f),
                size = Size(laptopBody.width + w * 0.04f, h * 0.012f),
                cornerRadius = CornerRadius(w * 0.005f, w * 0.005f),
            )

            // Sync arc (dashed) linking phone → cards → laptop.
            val arcPath = Path().apply {
                moveTo(w * 0.14f, h * 0.32f)
                quadraticTo(w * 0.50f, h * 0.02f, w * 0.86f, h * 0.66f)
            }
            drawPath(
                path = arcPath,
                color = FoldioSuccess,
                style = Stroke(
                    width = w * 0.012f,
                    pathEffect = PathEffect.dashPathEffect(
                        intervals = floatArrayOf(w * 0.025f, w * 0.018f),
                    ),
                ),
            )
        }
    }
}

/**
 * Step 2 — "Always available". Figma node `1:749`.
 *
 * Visual: a soft cloud shape with an offline bolt indicator inside, conveying
 * offline-capable cloud sync.
 */
@Composable
fun OnboardingCloudIllustration(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.size(IllustrationSize),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Background disc.
            drawRoundRect(
                color = IllustrationTileBackground,
                topLeft = Offset(x = 0f, y = 0f),
                size = Size(w, h),
                cornerRadius = CornerRadius(w * 0.18f, w * 0.18f),
            )

            // Cloud — constructed from 4 overlapping circles + a base rect.
            val cloudCenter = Offset(w * 0.50f, h * 0.50f)
            val baseR = w * 0.14f
            drawCircle(
                color = FoldioPrimary,
                radius = baseR * 1.35f,
                center = Offset(cloudCenter.x - baseR * 1.2f, cloudCenter.y),
            )
            drawCircle(
                color = FoldioPrimary,
                radius = baseR * 1.55f,
                center = Offset(cloudCenter.x - baseR * 0.2f, cloudCenter.y - baseR * 0.55f),
            )
            drawCircle(
                color = FoldioPrimary,
                radius = baseR * 1.35f,
                center = Offset(cloudCenter.x + baseR * 1.15f, cloudCenter.y - baseR * 0.2f),
            )
            drawCircle(
                color = FoldioPrimary,
                radius = baseR * 1.2f,
                center = Offset(cloudCenter.x + baseR * 0.45f, cloudCenter.y + baseR * 0.35f),
            )
            drawRoundRect(
                color = FoldioPrimary,
                topLeft = Offset(cloudCenter.x - baseR * 2.1f, cloudCenter.y),
                size = Size(baseR * 4.2f, baseR * 1.25f),
                cornerRadius = CornerRadius(baseR * 0.5f, baseR * 0.5f),
            )

            // Offline bolt — yellow accent inside the cloud, hand-drawn path.
            val boltPath = Path().apply {
                val cx = cloudCenter.x
                val cy = cloudCenter.y - baseR * 0.05f
                moveTo(cx + baseR * 0.18f, cy - baseR * 0.85f)
                lineTo(cx - baseR * 0.35f, cy + baseR * 0.10f)
                lineTo(cx - baseR * 0.02f, cy + baseR * 0.10f)
                lineTo(cx - baseR * 0.18f, cy + baseR * 0.85f)
                lineTo(cx + baseR * 0.35f, cy - baseR * 0.10f)
                lineTo(cx + baseR * 0.02f, cy - baseR * 0.10f)
                close()
            }
            drawPath(path = boltPath, color = FoldioAccent)

            // Signal arcs above the cloud — 2 dashed arcs suggesting wi-fi waves.
            drawCircle(
                color = IllustrationSignal.copy(alpha = 0.6f),
                radius = baseR * 3.0f,
                center = Offset(cloudCenter.x, cloudCenter.y + baseR * 0.4f),
                style = Stroke(
                    width = w * 0.008f,
                    pathEffect = PathEffect.dashPathEffect(
                        intervals = floatArrayOf(w * 0.018f, w * 0.018f),
                    ),
                ),
            )
        }
    }
}

/**
 * Step 3 — "Private by default". Figma node `1:775`.
 *
 * Visual: a padlock glyph with a subtle shield backdrop, conveying E2E
 * encryption (AES-256-GCM per spec).
 */
@Composable
fun OnboardingLockIllustration(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.size(IllustrationSize),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Background disc.
            drawRoundRect(
                color = IllustrationTileBackground,
                topLeft = Offset(x = 0f, y = 0f),
                size = Size(w, h),
                cornerRadius = CornerRadius(w * 0.18f, w * 0.18f),
            )

            // Shield backdrop — rounded rect tilted slightly, using accent purple
            // at reduced alpha to hint at the brand.
            val shieldInset = w * 0.18f
            drawRoundRect(
                color = FoldioAccent.copy(alpha = 0.18f),
                topLeft = Offset(shieldInset, shieldInset),
                size = Size(w - shieldInset * 2, h - shieldInset * 2),
                cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
            )
            drawRoundRect(
                color = FoldioAccent,
                topLeft = Offset(shieldInset, shieldInset),
                size = Size(w - shieldInset * 2, h - shieldInset * 2),
                cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
                style = Stroke(width = w * 0.008f),
            )

            // Padlock body.
            val lockBody = Rect(
                offset = Offset(x = w * 0.32f, y = h * 0.44f),
                size = Size(w * 0.36f, h * 0.28f),
            )
            drawRoundRect(
                color = FoldioPrimary,
                topLeft = lockBody.topLeft,
                size = lockBody.size,
                cornerRadius = CornerRadius(w * 0.03f, w * 0.03f),
            )

            // Padlock shackle — upper arch drawn with a thick stroked arc.
            drawArc(
                color = FoldioPrimary,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(w * 0.38f, h * 0.28f),
                size = Size(w * 0.24f, h * 0.24f),
                style = Stroke(width = w * 0.028f),
            )

            // Keyhole — small dot + slot in the lock body.
            val keyholeCenter = Offset(w * 0.50f, h * 0.56f)
            drawCircle(
                color = IllustrationHighlight,
                radius = w * 0.020f,
                center = keyholeCenter,
            )
            drawRoundRect(
                color = IllustrationHighlight,
                topLeft = Offset(keyholeCenter.x - w * 0.010f, keyholeCenter.y),
                size = Size(w * 0.020f, h * 0.050f),
                cornerRadius = CornerRadius(w * 0.005f, w * 0.005f),
            )

            // Small "AES-256" indicator chip below the lock — a minimalist
            // rounded bar; no text rendering in Canvas to keep this asset
            // lightweight. Designer to replace with proper label in final art.
            drawRoundRect(
                color = FoldioSuccess,
                topLeft = Offset(x = w * 0.36f, y = h * 0.78f),
                size = Size(w * 0.28f, h * 0.040f),
                cornerRadius = CornerRadius(w * 0.020f, w * 0.020f),
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFileLines(
    card: Rect,
    lineColor: Color,
) {
    val pad = card.width * 0.10f
    val lineHeight = card.height * 0.06f
    val lineSpacing = card.height * 0.12f
    val startX = card.left + pad
    var y = card.top + pad * 1.6f
    val widths = floatArrayOf(0.75f, 0.55f, 0.68f, 0.40f)
    for (ratio in widths) {
        drawRoundRect(
            color = lineColor,
            topLeft = Offset(startX, y),
            size = Size((card.width - pad * 2) * ratio, lineHeight),
            cornerRadius = CornerRadius(lineHeight * 0.5f, lineHeight * 0.5f),
        )
        y += lineSpacing
    }
}
