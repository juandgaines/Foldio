package com.plcoding.foldio.core.designsystem.components

/**
 * Design-system file-kind enum consumed by [FoldioStorageCard] (Row multi-segment
 * donut) and `FoldioStorageBreakdownCard` (legend rows). Mirrors Figma 828:294 +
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
}
