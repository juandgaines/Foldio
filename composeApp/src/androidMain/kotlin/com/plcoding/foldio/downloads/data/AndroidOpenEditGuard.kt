package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.downloads.domain.OpenEditGuard
import com.plcoding.foldio.externaledit.data.ExternalEditCoordinator

/**
 * Android [OpenEditGuard] actual (Phase J / issue #199). Delegates to the
 * process-heap pin map owned by [ExternalEditCoordinator] (ADR-026 §4) so a
 * proactive background refresh never swaps the persistent cache out from under
 * a file the user has open in a SAF external editor.
 *
 * The pin map is JVM-heap and resets on process death — so post-kill a refresh
 * could race an abandoned edit. That race is harmless: OCC's `baseVersionId`
 * conflict path still prevents a silent overwrite (the save surfaces a 409 and
 * the conflict UI). See the plan's risk register.
 */
internal class AndroidOpenEditGuard(
    private val coordinator: ExternalEditCoordinator,
) : OpenEditGuard {

    override fun isOpenForEdit(fileId: String): Boolean =
        coordinator.isPinned(fileId)
}
