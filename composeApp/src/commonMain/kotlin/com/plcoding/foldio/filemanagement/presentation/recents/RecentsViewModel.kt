package com.plcoding.foldio.filemanagement.presentation.recents

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.core.domain.util.onFailure
import com.plcoding.foldio.core.domain.util.onSuccess
import com.plcoding.foldio.core.presentation.util.toUiText
import com.plcoding.foldio.filemanagement.domain.FileRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class RecentsViewModel(
    private val fileRepository: FileRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(RecentsState())
    val state = _state.asStateFlow()

    private val eventChannel = Channel<RecentsEvent>()
    val events = eventChannel.receiveAsFlow()

    private var started = false

    fun onStart() {
        if (started) return
        started = true
        loadRecents()
    }

    fun onAction(action: RecentsAction) {
        when (action) {
            is RecentsAction.OnItemClick -> {
                viewModelScope.launch {
                    eventChannel.send(
                        RecentsEvent.NavigateToItem(
                            itemId = action.item.id,
                            parentId = action.item.parentId,
                        )
                    )
                }
            }
            RecentsAction.Refresh -> loadRecents()
        }
    }

    private fun loadRecents() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }

            fileRepository.getRecents(limit = 20)
                .onSuccess { items ->
                    _state.update {
                        it.copy(items = items, isLoading = false)
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(isLoading = false, error = error.toUiText())
                    }
                }
        }
    }
}
