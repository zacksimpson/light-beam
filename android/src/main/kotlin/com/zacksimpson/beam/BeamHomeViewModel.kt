package com.zacksimpson.beam

import android.Manifest
import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.LightMedia
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SimpleLightScreen
import com.thelightphone.sdk.checkPermission
import com.thelightphone.sdk.shared.LightServiceMethod
import com.thelightphone.sdk.shared.asKotlinResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed class BeamHomeState {
    data object CheckingAccess : BeamHomeState()
    data object AccessNeeded : BeamHomeState()
    data class Ready(val items: List<LightMedia.Item>) : BeamHomeState()
}

class BeamHomeViewModel(
    private val media: LightMedia,
) : LightViewModel<Unit>() {

    private val _state = MutableStateFlow<BeamHomeState>(BeamHomeState.CheckingAccess)
    val state: StateFlow<BeamHomeState> = _state.asStateFlow()

    override fun onScreenShow(screen: SimpleLightScreen<Unit>) {
        super.onScreenShow(screen)
        refresh()
    }

    fun refresh() {
        viewModelScope.launch(Dispatchers.IO) {
            _state.value = BeamHomeState.CheckingAccess
            val hasImages = isGranted(Manifest.permission.READ_MEDIA_IMAGES)
            val hasVideos = isGranted(Manifest.permission.READ_MEDIA_VIDEO)
            if (!hasImages || !hasVideos) {
                _state.value = BeamHomeState.AccessNeeded
                return@launch
            }
            val merged = (media.loadImages().items + media.loadVideos().items)
                .sortedByDescending { it.dateAddedEpochSeconds }
            _state.value = BeamHomeState.Ready(merged)
        }
    }

    private suspend fun isGranted(permission: String): Boolean =
        checkPermission(permission).asKotlinResult
            .map { it.permissionResult == LightServiceMethod.GetPermission.Result.Granted }
            .getOrDefault(false)
}
