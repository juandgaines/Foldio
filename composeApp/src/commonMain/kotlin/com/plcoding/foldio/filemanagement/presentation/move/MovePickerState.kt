package com.plcoding.foldio.filemanagement.presentation.move

import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.filemanagement.domain.Item

data class MovePickerState(
    val itemToMoveId: String,
    val rootFolders: List<FolderNode> = emptyList(),
    val isLoading: Boolean = false,
    val error: UiText? = null,
    val selectedFolderId: String? = null,
)

data class FolderNode(
    val item: Item,
    val children: List<FolderNode> = emptyList(),
    val isExpanded: Boolean = false,
    val isLoadingChildren: Boolean = false,
    val depth: Int = 0,
)
