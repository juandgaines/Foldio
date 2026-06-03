package com.plcoding.foldio.externaledit.domain

/**
 * Composite SAF doc-id helpers for the External-Edit provider. Lives in
 * `externaledit/domain` so the (Android) editor — also a domain class — can
 * compose doc-ids without importing from `externaledit/data`. The data-layer
 * parser site (`FoldioDocumentsProvider`) and the coordinator itself reuse the
 * same canonical pair (EXT-006).
 *
 * Two doc-id shapes round-trip through `DocumentsContract.buildDocumentUri`:
 *  - legacy `fileId` (Edit's original ADR-020 form) → current-version semantics
 *  - composite `"$fileId#$versionId"` (W5' preview pivot — #165 / #172) →
 *    past-version view / download
 *
 * **Source set:** `commonMain`. The grammar is pure Kotlin (`String`/`Char`
 * ops only); placing it in `commonMain` keeps the doc-id contract reachable
 * from any future iOS analog of the External-Edit pipeline (EXT-017).
 */

/**
 * Separator the composite past-version doc-id uses. Round-trips safely through
 * `DocumentsContract.buildDocumentUri` (path-segment URL encoding handles `#`
 * as `%23`) and lands back at the provider as the same string.
 */
internal const val DOC_ID_VERSION_SEPARATOR: Char = '#'

/** Build the composite doc-id. Inverse of [parseDocId]. */
internal fun composeDocId(fileId: String, versionId: String): String =
    "$fileId$DOC_ID_VERSION_SEPARATOR$versionId"

/**
 * Parse a SAF doc-id into `(fileId, versionId?)`. A doc-id with no separator
 * is treated as a current-version request (legacy back-compat — the original
 * Edit flow's doc-id shape).
 *
 * **Empty-string normalisation (EXT-002).** A trailing separator with no
 * version suffix (`"fileId#"`) is normalised to `versionId = null` rather than
 * `versionId = ""`. The empty-string flavour used to leak through whenever a
 * caller built the doc-id from a nullable `currentVersionId` via `?: ""` —
 * downstream `versionId != null` branches then misrouted the open to the
 * past-version path with an empty versionId, which can never cache-hit and
 * 404s on the server. Normalising at the parser keeps the contract one-shaped
 * — callers see a clean nullable, not "non-null but empty".
 */
internal fun parseDocId(rawDocId: String): Pair<String, String?> {
    val sep = rawDocId.indexOf(DOC_ID_VERSION_SEPARATOR)
    return if (sep < 0) {
        rawDocId to null
    } else {
        rawDocId.substring(0, sep) to rawDocId.substring(sep + 1).takeIf { it.isNotEmpty() }
    }
}
