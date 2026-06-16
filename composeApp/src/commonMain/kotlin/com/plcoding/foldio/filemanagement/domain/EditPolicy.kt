package com.plcoding.foldio.filemanagement.domain

/**
 * Business rules governing external-edit behavior, shared by every screen that
 * launches an edit (FileBrowser / Home / Recents) so the policy can't silently
 * diverge per ViewModel.
 */
object EditPolicy {
    /**
     * A not-yet-downloaded file larger than this pulls its bytes into the warm
     * cache on edit-open; above it we confirm the download first (15 MiB).
     */
    const val LARGE_EDIT_THRESHOLD_BYTES = 15L * 1024 * 1024
}
