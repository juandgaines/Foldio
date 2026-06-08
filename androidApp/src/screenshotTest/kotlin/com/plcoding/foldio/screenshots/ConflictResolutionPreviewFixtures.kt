package com.plcoding.foldio.screenshots

import com.plcoding.foldio.conflicts.domain.ConflictRecord
import com.plcoding.foldio.conflicts.presentation.ConflictResolutionState
import com.plcoding.foldio.conflicts.presentation.VersionCellData
import com.plcoding.foldio.core.designsystem.components.VersionDeviceKind
import com.plcoding.foldio.core.presentation.util.UiText

// ---------------------------------------------------------------------------
// EXT-011 — Conflict resolution preview state fixtures.
//
// Previously these `previewState*` properties lived as public top-level vals
// in `composeApp/.../ConflictResolutionDialog.kt` (production source) so the
// `androidApp` screenshot test module could drive the dialog without spinning
// up a ViewModel. The external review flagged shipping preview-test
// affordances as public production API — see
// `docs/reviews/w5-prime-conflicts-external-review.md` §EXT-011.
//
// The fixtures now live in the `androidApp/screenshotTest` source set so they
// no longer ship in the production binary. The dialog itself
// (`ConflictResolutionDialog`) was bumped from `internal` to public so the
// screenshot tests can call the actual production composable directly — same
// pattern as `FoldioDialog`, whose `BasicAlertDialog`-wrapped body renders
// inside Compose Preview surfaces.
//
// Fix-loop 1k (ADR-025 / Phase C.3) — the offline-variant fixtures were
// removed alongside the in-dialog offline banner. The CTA `enabled` gate +
// the VM's defense-in-depth `error_no_internet` snackbar are the offline
// affordance now; there is no rendered chrome difference between an online
// and offline dialog for a golden to capture.
// ---------------------------------------------------------------------------

/** Sample state for the D1 EditEdit preview / golden. */
internal val previewStateEditEdit = ConflictResolutionState(
    fileId = "preview-d1",
    fileName = "banner_final.png",
    detection = ConflictRecord.Detection.EditEdit(theirsVersionId = "v-server-1"),
    mineCell = VersionCellData(
        deviceName = UiText.DynamicString("Pixel 7 Pro"),
        deviceKind = VersionDeviceKind.PHONE,
        timestamp = UiText.DynamicString("Mar 15, 2:34 PM"),
        sizeLabel = UiText.DynamicString("2.1 MB"),
    ),
    theirsCell = VersionCellData(
        deviceName = UiText.DynamicString("MacBook Pro"),
        deviceKind = VersionDeviceKind.LAPTOP,
        timestamp = UiText.DynamicString("Mar 15, 3:12 PM"),
        sizeLabel = UiText.DynamicString("2.3 MB"),
    ),
)

/** D2 — DeletedElsewhere; "theirs" cell is null because the remote tombstoned. */
internal val previewStateDeletedElsewhere = ConflictResolutionState(
    fileId = "preview-d2",
    fileName = "banner_final.png",
    detection = ConflictRecord.Detection.DeletedElsewhere,
    mineCell = VersionCellData(
        deviceName = UiText.DynamicString("iPhone 15"),
        deviceKind = VersionDeviceKind.PHONE,
        timestamp = UiText.DynamicString("Mar 15, 4:18 PM"),
        sizeLabel = UiText.DynamicString("2.3 MB"),
    ),
    theirsCell = null,
)

/** D1 + isLoading=true variant — every CTA disabled, inline spinner visible. */
internal val previewStateLoadingD1 = previewStateEditEdit.copy(isLoading = true)
