package com.zacksimpson.beam

import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SimpleLightScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed class BeamSettingsState {
    data class Loaded(val pageTitle: String) : BeamSettingsState()
    data class Failed(val pageTitle: String, val message: String) : BeamSettingsState()
}

class BeamSettingsViewModel(
    private val api: BeamApi,
    private val store: BeamSettingsStore,
) : LightViewModel<Unit>() {

    private val _state = MutableStateFlow<BeamSettingsState>(BeamSettingsState.Loaded(DEFAULT_PAGE_TITLE))
    val state: StateFlow<BeamSettingsState> = _state.asStateFlow()

    override fun onScreenShow(screen: SimpleLightScreen<Unit>) {
        super.onScreenShow(screen)
        viewModelScope.launch {
            _state.value = BeamSettingsState.Loaded(store.readPageTitle() ?: DEFAULT_PAGE_TITLE)
        }
    }

    fun setPageTitle(pageTitle: String) {
        viewModelScope.launch {
            store.writePageTitle(pageTitle)
            _state.value = try {
                api.putPageTitle(pageTitle)
                BeamSettingsState.Loaded(pageTitle)
            } catch (e: BeamApiException) {
                BeamSettingsState.Failed(pageTitle, e.message ?: "couldn't reach the server")
            }
        }
    }

    private companion object {
        const val DEFAULT_PAGE_TITLE = "Beam"
    }
}
