package com.plcoding.foldio.versioning.presentation

import androidx.lifecycle.ViewModel
import com.plcoding.foldio.versioning.domain.Version
import com.plcoding.foldio.versioning.domain.VersionRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * [FUTURE-PHASE] STUB — not for end-user use.
 *
 * Scaffold-only ViewModel for the Versions screen. Holds the file id +
 * file name passed by the navigator and exposes an empty list of
 * versions; the Versioning pipeline run wires the real Paging/Flow
 * collector, actions, and one-shot events.
 *
 * The construction parameters mirror the eventual shape so the
 * pipeline can fill in implementations without changing the Koin
 * factory or the navigator's `koinViewModel(parameters = ...)` block.
 */
internal class FileVersionsViewModel(
    private val fileId: String,
    private val fileName: String,
    @Suppress("unused") private val versionRepository: VersionRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(
        FileVersionsState(
            fileId = fileId,
            fileName = fileName,
            versions = emptyList(),
        ),
    )
    val state: StateFlow<FileVersionsState> = _state.asStateFlow()
}

internal data class FileVersionsState(
    val fileId: String,
    val fileName: String,
    val versions: List<Version>,
)
