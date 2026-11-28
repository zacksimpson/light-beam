package com.zacksimpson.beam

import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.LightMedia
import com.thelightphone.sdk.LightViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class BeamPreviewViewModel(
    media: LightMedia,
    item: LightMedia.Item,
) : LightViewModel<Unit>() {

    private val _bitmap = MutableStateFlow<ImageBitmap?>(null)
    val bitmap: StateFlow<ImageBitmap?> = _bitmap.asStateFlow()

    init {
        if (item is LightMedia.Item.Image) {
            viewModelScope.launch {
                _bitmap.value = media.decodeImage(item)
            }
        }
    }
}
