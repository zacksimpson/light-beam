package com.zacksimpson.beam

import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.LightViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed class BeamLinkDetailState {
    data object Idle : BeamLinkDetailState()
    data object Working : BeamLinkDetailState()
    data class Failed(val message: String) : BeamLinkDetailState()
    data object Done : BeamLinkDetailState()
}

class BeamLinkDetailViewModel(
    private val api: BeamApi,
    private val token: String,
) : LightViewModel<Unit>() {

    private val _state = MutableStateFlow<BeamLinkDetailState>(BeamLinkDetailState.Idle)
    val state: StateFlow<BeamLinkDetailState> = _state.asStateFlow()

    fun remove() {
        viewModelScope.launch {
            _state.value = BeamLinkDetailState.Working
            _state.value = try {
                api.deleteUpload(token)
                BeamLinkDetailState.Done
            } catch (e: BeamApiException) {
                BeamLinkDetailState.Failed(e.message ?: "couldn't remove this link")
            }
        }
    }

    fun setExpiry(hours: Double) {
        viewModelScope.launch {
            _state.value = BeamLinkDetailState.Working
            _state.value = try {
                api.adjustExpiry(token, hours)
                BeamLinkDetailState.Done
            } catch (e: BeamApiException) {
                BeamLinkDetailState.Failed(e.message ?: "couldn't adjust this link's expiry")
            }
        }
    }
}
