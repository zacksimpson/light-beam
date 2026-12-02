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

// loadImages/loadVideos each default to the SDK's own MAX_LISTED (100), capped
// independently per type - a library with more than 100 photos but fewer than
// 100 videos would silently lose its older photos while keeping every video.
// the grid itself is a lazy, on-demand-decode list, so there's no real cost to
// asking for far more than any real library will ever have.
private const val MEDIA_LOAD_LIMIT = 20_000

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
            val merged = (
                media.loadImages(MEDIA_LOAD_LIMIT).items +
                    media.loadVideos(MEDIA_LOAD_LIMIT).items
                ).sortedByDescending { it.dateAddedEpochSeconds }
            _state.value = BeamHomeState.Ready(merged)
        }
    }

    private suspend fun isGranted(permission: String): Boolean =
        checkPermission(permission).asKotlinResult
            .map { it.permissionResult == LightServiceMethod.GetPermission.Result.Granted }
            .getOrDefault(false)
}
