package com.zacksimpson.beam

import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SimpleLightScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed class BeamLinksState {
    data object Loading : BeamLinksState()
    data class Loaded(val uploads: List<UploadSummary>) : BeamLinksState()
    data class Failed(val message: String) : BeamLinksState()
}

class BeamLinksViewModel(private val api: BeamApi) : LightViewModel<Unit>() {

    private val _state = MutableStateFlow<BeamLinksState>(BeamLinksState.Loading)
    val state: StateFlow<BeamLinksState> = _state.asStateFlow()

    override fun onScreenShow(screen: SimpleLightScreen<Unit>) {
        super.onScreenShow(screen)
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _state.value = BeamLinksState.Loading
            _state.value = try {
                BeamLinksState.Loaded(api.listUploads().sortedBy { it.expiresAtEpochSeconds })
            } catch (e: BeamApiException) {
                BeamLinksState.Failed(e.message ?: "couldn't load active links")
            }
        }
    }
}
