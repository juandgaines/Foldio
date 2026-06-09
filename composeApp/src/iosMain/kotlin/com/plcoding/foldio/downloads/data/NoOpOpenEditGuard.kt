package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.downloads.domain.OpenEditGuard

/**
 * iOS [OpenEditGuard] actual (Phase J / issue #199). Always returns `false`:
 * iOS has no SAF external-edit surface today (`IosExternalEditor` is a no-op),
 * so there is never an open editing session for a proactive refresh to race.
 *
 * If an iOS external-edit surface is added later, replace this with a guard
 * backed by whatever pin/open-session tracking that surface introduces.
 */
internal class NoOpOpenEditGuard : OpenEditGuard {

    override fun isOpenForEdit(fileId: String): Boolean = false
}
