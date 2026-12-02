package com.zacksimpson.beam

import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.LightMedia
import com.thelightphone.sdk.LightViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.time.Instant

sealed class BeamUploadState {
    data object Uploading : BeamUploadState()
    data class Done(val shareUrl: String, val expiresAt: Instant) : BeamUploadState()
    data class Failed(val message: String) : BeamUploadState()
}

class BeamUploadViewModel(
    private val media: LightMedia,
    private val item: LightMedia.Item,
    private val api: BeamApi,
    private val linkRegistry: BeamLinkRegistry,
) : LightViewModel<Unit>() {

    private val _state = MutableStateFlow<BeamUploadState>(BeamUploadState.Uploading)
    val state: StateFlow<BeamUploadState> = _state.asStateFlow()

    private val _progress = MutableStateFlow(0f)
    val progress: StateFlow<Float> = _progress.asStateFlow()

    init {
        start()
    }

    fun retry() {
        _progress.value = 0f
        _state.value = BeamUploadState.Uploading
        start()
    }

    private fun start() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val kind = when (item) {
                    is LightMedia.Item.Image -> BeamMediaKind.IMAGE
                    is LightMedia.Item.Video -> BeamMediaKind.VIDEO
                }
                val contentType = when (kind) {
                    BeamMediaKind.IMAGE -> "image/jpeg"
                    BeamMediaKind.VIDEO -> "video/mp4"
                }
                val created = api.createUpload(kind, item.sizeBytes)
                media.readItem(item) { stream ->
                    api.uploadStream(
                        uploadUrl = created.uploadUrl,
                        contentType = contentType,
                        sizeBytes = item.sizeBytes,
                        input = stream,
                        onProgress = { sent ->
                            _progress.value = if (item.sizeBytes > 0) {
                                (sent.toFloat() / item.sizeBytes.toFloat()).coerceIn(0f, 1f)
                            } else {
                                1f
                            }
                        },
                    )
                } ?: error("Couldn't read that file. It may have been deleted.")
                // best-effort: this is only so the links screen can show a thumbnail
                // later, never a reason to report a successful upload as failed.
                runCatching { linkRegistry.record(created.token, item) }
                BeamUploadState.Done(
                    shareUrl = created.shareUrl,
                    expiresAt = Instant.fromEpochSeconds(created.expiresAtEpochSeconds),
                )
            }.fold(
                onSuccess = { _state.value = it },
                onFailure = { _state.value = BeamUploadState.Failed(it.message ?: "Couldn't send that.") },
            )
        }
    }
}
