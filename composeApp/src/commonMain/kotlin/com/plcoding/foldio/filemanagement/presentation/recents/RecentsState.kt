package com.plcoding.foldio.filemanagement.presentation.recents

import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.filemanagement.domain.Item

data class RecentsState(
    val items: List<Item> = emptyList(),
    val isLoading: Boolean = false,
    val error: UiText? = null,
)
