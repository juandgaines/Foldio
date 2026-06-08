package com.plcoding.foldio.conflicts.domain

import com.plcoding.foldio.core.domain.DevicePlatform

/**
 * Domain representation of a single open or in-flight file-version conflict.
 *
 * Persisted in the Room `conflicts` table; one row per [fileId] (PK + upsert
 * semantics — receiving `FILE_VERSION_CONFLICT_DETECTED` twice for the same file
 * replaces the row rather than inserting a duplicate per UPG-R4-011).
 *
 * Pure data type — no Room or kotlinx.serialization annotations live here per
 * `kmp-architecture` domain-layer constraints.
 *
 * ## Detection discriminator (W5')
 *
 * [detection] distinguishes the two ways a conflict can surface:
 *  - [Detection.EditEdit] — both client and server have a competing version
 *    of the file. Surfaced by the backend via `FILE_VERSION_CONFLICT_DETECTED`
 *    SSE / 409 on `/uploads/initiate` (the canonical D1 path).
 *  - [Detection.DeletedElsewhere] — the local client has a pending or failed
 *    update-upload, and the file was deleted on another device. Synthesized
 *    client-side by `SyncEventDispatcher` when `FILE_DELETED` arrives for a
 *    fileId with a queued update-upload (D2 path; no backend signal).
 *
 * The wire-level `theirsVersionId` only exists for EditEdit conflicts — for
 * DeletedElsewhere there is no remote version to keep, so it's absent from the
 * sealed variant rather than nullable on the top-level record.
 *
 * ## Device label provenance (EXT-014)
 *
 * The "mine" side has two mutually-exclusive sources for its device label
 * depending on the detection path:
 *  - **D1 (EditEdit)** — the backend emits a free-form per-device label
 *    (e.g. "iPhone 14 Pro", "Pixel 7") on the SSE wire. The data layer passes
 *    it through verbatim in [mineDeviceName]; [minePlatform] is `null`.
 *  - **D2 (DeletedElsewhere)** — the conflict is synthesized client-side and
 *    the data layer must NOT generate user-visible English copy
 *    (kmp-architecture data-layer constraint). [minePlatform] carries the
 *    structured platform identifier; [mineDeviceName] is `null`. The
 *    presentation layer resolves [minePlatform] to a localized
 *    `Res.string.device_label_*` resource.
 *
 * The presentation layer dispatches on the nullability of [minePlatform]:
 * non-null → resource string, null → `mineDeviceName.orEmpty()` dynamic
 * string.
 *
 * "Theirs" only ever uses [theirsDeviceName] (D2 has no theirs side; D1
 * always has a backend-supplied string).
 */
data class ConflictRecord(
    val fileId: String,
    val mineVersionId: String?,
    val detection: Detection,
    val kind: String?,
    val status: String,
    val detectedAt: String,
    val mineDeviceName: String?,
    val theirsDeviceName: String?,
    val mineSizeBytes: Long?,
    val theirsSizeBytes: Long?,
    val minePlatform: DevicePlatform? = null,
) {

    /** Convenience: the EditEdit theirsVersionId, or `null` when [Detection.DeletedElsewhere]. */
    val theirsVersionId: String?
        get() = (detection as? Detection.EditEdit)?.theirsVersionId

    /**
     * The two shapes a `ConflictRecord` can take. Modeled as a sealed interface
     * so dialog branching (D1 vs D2) is exhaustive at the call site and
     * `theirsVersionId` is only present where it's semantically meaningful.
     */
    sealed interface Detection {

        /**
         * Canonical edit/edit conflict — both client and server have a competing
         * version. The user picks Keep Mine, Use Server, or Keep Both.
         */
        data class EditEdit(val theirsVersionId: String) : Detection

        /**
         * The user has a pending or failed update-upload for a file that was
         * deleted on another device. Client-only synthesis (D2). The user picks
         * Discard or Save as new.
         */
        data object DeletedElsewhere : Detection
    }

    companion object {
        const val STATUS_DETECTED = "DETECTED"
        const val STATUS_RESOLVING = "RESOLVING"
        const val STATUS_RESOLVED = "RESOLVED"

        /** Wire value for [Detection.EditEdit] — persisted in `conflicts.detectionKind`. */
        const val DETECTION_EDIT_EDIT = "EDIT_EDIT"

        /** Wire value for [Detection.DeletedElsewhere] — persisted in `conflicts.detectionKind`. */
        const val DETECTION_DELETED_ELSEWHERE = "DELETED_ELSEWHERE"
    }
}
