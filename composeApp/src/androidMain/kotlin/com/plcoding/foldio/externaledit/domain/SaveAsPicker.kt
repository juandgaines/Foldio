package com.plcoding.foldio.externaledit.domain

import android.net.Uri

/**
 * Domain contract for the SAF "Save As" picker invoked by
 * [AndroidExternalEditor.download] (W5' preview pivot — closes #172).
 *
 * The implementation lives in `externaledit/data/` (see `SafSaveAsBridge`)
 * because the picker needs an Activity-bound `ActivityResultLauncher`, which
 * is platform plumbing the domain layer must not see. This interface is the
 * narrow seam: the editor depends on a suspend `requestSave` that returns the
 * destination URI the user picked, or `null` if cancelled / no Activity bound.
 *
 * Why the seam is in `domain/`: `AndroidExternalEditor` is the domain-side
 * `ExternalEditor` impl and can only import from `domain/` — same one-way
 * boundary EXT-003 / EXT-005 codified.
 */
interface SaveAsPicker {

    /**
     * Suspends until the user picks a destination URI or dismisses the picker.
     * Returns `null` when the user cancelled or no foreground host is bound
     * (the impl treats "no Activity launcher" as cancellation rather than
     * hanging the caller indefinitely).
     */
    suspend fun requestSave(displayName: String, mimeType: String): Uri?
}
