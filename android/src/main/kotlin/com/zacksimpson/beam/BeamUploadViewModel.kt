package com.zacksimpson.beam

import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.LightMedia
import com.thelightphone.sdk.LightViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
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
    private val settingsStore: BeamSettingsStore,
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
            var strippedFile: File? = null
            runCatching {
                val kind = when (item) {
                    is LightMedia.Item.Image -> BeamMediaKind.IMAGE
                    is LightMedia.Item.Video -> BeamMediaKind.VIDEO
                }
                val contentType = when (kind) {
                    BeamMediaKind.IMAGE -> "image/jpeg"
                    BeamMediaKind.VIDEO -> "video/mp4"
                }
                val created = if (settingsStore.readStripMetadata()) {
                    // strip EXIF/location and other privacy metadata before any of
                    // this leaves the phone. stripping can change the file's size,
                    // so we have to measure and upload the cleaned copy, not the
                    // original.
                    val cleaned = media.exportStripped(item)
                        ?: error("Couldn't read that file. It may have been deleted.")
                    strippedFile = cleaned
                    val sizeBytes = cleaned.length()
                    api.createUpload(kind, sizeBytes).also { created ->
                        cleaned.inputStream().use { stream ->
                            api.uploadStream(
                                uploadUrl = created.uploadUrl,
                                contentType = contentType,
                                sizeBytes = sizeBytes,
                                input = stream,
                                onProgress = { sent -> updateProgress(sent, sizeBytes) },
                            )
                        }
                    }
                } else {
                    api.createUpload(kind, item.sizeBytes).also { created ->
                        media.readItem(item) { stream ->
                            api.uploadStream(
                                uploadUrl = created.uploadUrl,
                                contentType = contentType,
                                sizeBytes = item.sizeBytes,
                                input = stream,
                                onProgress = { sent -> updateProgress(sent, item.sizeBytes) },
                            )
                        } ?: error("Couldn't read that file. It may have been deleted.")
                    }
                }
                // best-effort: without a preview the link just texts as a plain url
                created.previewUploadUrl?.let { previewUrl ->
                    runCatching { buildPreviewJpeg(media, item)?.let { api.uploadPreview(previewUrl, it) } }
                }
                // best-effort: this is only so the links screen can show a thumbnail
                // later, never a reason to report a successful upload as failed.
                runCatching { linkRegistry.record(created.token, item) }
                BeamUploadState.Done(
                    shareUrl = created.shareUrl,
                    expiresAt = Instant.fromEpochSeconds(created.expiresAtEpochSeconds),
                )
            }.also {
                strippedFile?.delete()
            }.fold(
                onSuccess = { _state.value = it },
                onFailure = { _state.value = BeamUploadState.Failed(it.message ?: "Couldn't send that.") },
            )
        }
    }

    private fun updateProgress(sent: Long, totalBytes: Long) {
        _progress.value = if (totalBytes > 0) (sent.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 1f
    }
}
