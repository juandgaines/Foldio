package com.plcoding.foldio.filemanagement.domain

import com.plcoding.foldio.core.domain.policy.LargeFilePolicy

/**
 * Business rules governing external-edit behavior, shared by every screen that
 * launches an edit (FileBrowser / Home / Recents) so the policy can't silently
 * diverge per ViewModel.
 */
object EditPolicy {
    /** @see LargeFilePolicy.LARGE_THRESHOLD_BYTES — single cross-feature source of truth. */
    const val LARGE_EDIT_THRESHOLD_BYTES = LargeFilePolicy.LARGE_THRESHOLD_BYTES
}
