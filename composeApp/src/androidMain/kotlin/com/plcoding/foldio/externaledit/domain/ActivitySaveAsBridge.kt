package com.plcoding.foldio.externaledit.domain

import android.net.Uri

/**
 * Activity-lifecycle surface for the SAF save-as picker bridge. Separate from
 * [SaveAsPicker] (the request surface) so MainActivity depends on a domain
 * contract — not the concrete data-layer impl.
 *
 * Implementations live in androidMain/data/. The same concrete typically
 * implements both [SaveAsPicker] and [ActivitySaveAsBridge] — they're split
 * by audience, not by lifetime.
 */
interface ActivitySaveAsBridge {
    fun bindLauncher(launch: (displayName: String, mimeType: String) -> Unit)
    fun unbindLauncher(launch: (displayName: String, mimeType: String) -> Unit)
    fun deliverResult(uri: Uri?)
}
