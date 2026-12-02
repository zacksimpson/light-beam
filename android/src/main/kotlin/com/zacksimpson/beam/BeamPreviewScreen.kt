package com.zacksimpson.beam

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import com.thelightphone.sdk.LightMedia
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightBottomBar
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightTheme
import com.thelightphone.sdk.ui.LightThemeController
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.gridUnitsAsDp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MIN_ZOOM = 1f
private const val MAX_ZOOM = 5f

/** shown after picking a photo/video and before uploading it: back button, the file's
 *  size in the header, pinch-to-zoom and pan for photos (same gesture code as
 *  photos-tool's viewer), real playback for videos, and an UPLOAD button to continue.
 *  also reused read-only from the active links screen to view what a link points to -
 *  there, showUploadButton is false and displaySizeBytes carries the real size from the
 *  server (the stand-in Item looked up locally doesn't know it). */
class BeamPreviewScreen(
    sealedActivity: SealedLightActivity,
    private val item: LightMedia.Item,
    private val displaySizeBytes: Long = item.sizeBytes,
    private val showUploadButton: Boolean = true,
) : LightScreen<Unit, BeamPreviewViewModel>(sealedActivity) {

    override val viewModelClass: Class<BeamPreviewViewModel>
        get() = BeamPreviewViewModel::class.java

    override fun createViewModel(): BeamPreviewViewModel = BeamPreviewViewModel(lightContext.media, item)

    override fun willShow() {
        super.willShow()
        GrayscaleFilter.keepColorOn(lightContext)
    }

    override fun onAppPause() {
        super.onAppPause()
        GrayscaleFilter.restoreGrayscale(lightContext)
    }

    @Composable
    override fun Content() {
        val themeColors by LightThemeController.colors.collectAsState()
        val bitmap by viewModel.bitmap.collectAsState()

        LightTheme(colors = themeColors) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LightThemeTokens.colors.background),
            ) {
                LightTopBar(
                    leftButton = LightBarButton.LightIcon(
                        icon = LightIcons.BACK,
                        onClick = { goBack() },
                    ),
                    center = LightTopBarCenter.Text(formatByteSize(displaySizeBytes)),
                    modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
                )

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (item) {
                        is LightMedia.Item.Video -> lightContext.media.Video(
                            item = item,
                            modifier = Modifier.fillMaxSize(),
                            scale = ContentScale.Fit,
                        )
                        is LightMedia.Item.Image -> ZoomableImage(bitmap = bitmap)
                    }
                }

                if (showUploadButton) {
                    LightBottomBar(
                        items = listOf(
                            LightBarButton.Text(
                                text = "UPLOAD",
                                onClick = {
                                    navigateTo(screenFactory = { BeamUploadScreen(it, item) })
                                },
                            ),
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun ZoomableImage(bitmap: ImageBitmap?) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val newScale = (scale * zoom).coerceIn(MIN_ZOOM, MAX_ZOOM)
                    scale = newScale
                    offset = if (newScale <= MIN_ZOOM) Offset.Zero else offset + pan
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        bitmap?.let {
            Image(
                bitmap = it,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
            )
        }
    }
}
