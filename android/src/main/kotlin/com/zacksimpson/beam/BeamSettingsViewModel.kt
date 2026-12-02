package com.zacksimpson.beam

import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SimpleLightScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed class BeamSettingsState {
    abstract val pageTitle: String
    abstract val stripMetadata: Boolean

    data class Loaded(
        override val pageTitle: String,
        override val stripMetadata: Boolean,
    ) : BeamSettingsState()

    data class Failed(
        override val pageTitle: String,
        override val stripMetadata: Boolean,
        val message: String,
    ) : BeamSettingsState()
}

class BeamSettingsViewModel(
    private val api: BeamApi,
    private val store: BeamSettingsStore,
) : LightViewModel<Unit>() {

    private val _state = MutableStateFlow<BeamSettingsState>(
        BeamSettingsState.Loaded(DEFAULT_PAGE_TITLE, stripMetadata = true),
    )
    val state: StateFlow<BeamSettingsState> = _state.asStateFlow()

    override fun onScreenShow(screen: SimpleLightScreen<Unit>) {
        super.onScreenShow(screen)
        viewModelScope.launch {
            _state.value = BeamSettingsState.Loaded(
                pageTitle = store.readPageTitle() ?: DEFAULT_PAGE_TITLE,
                stripMetadata = store.readStripMetadata(),
            )
        }
    }

    fun setPageTitle(pageTitle: String) {
        viewModelScope.launch {
            store.writePageTitle(pageTitle)
            _state.value = try {
                api.putPageTitle(pageTitle)
                BeamSettingsState.Loaded(pageTitle, state.value.stripMetadata)
            } catch (e: BeamApiException) {
                BeamSettingsState.Failed(pageTitle, state.value.stripMetadata, e.message ?: "couldn't reach the server")
            }
        }
    }

    fun setStripMetadata(enabled: Boolean) {
        viewModelScope.launch {
            store.writeStripMetadata(enabled)
            _state.value = when (val s = state.value) {
                is BeamSettingsState.Loaded -> s.copy(stripMetadata = enabled)
                is BeamSettingsState.Failed -> s.copy(stripMetadata = enabled)
            }
        }
    }

    private companion object {
        const val DEFAULT_PAGE_TITLE = "Beam"
    }
}
