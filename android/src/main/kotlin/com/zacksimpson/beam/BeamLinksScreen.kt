package com.zacksimpson.beam

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import com.thelightphone.sdk.LightMedia
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightScrollView
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightTheme
import com.thelightphone.sdk.ui.LightThemeController
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.gridUnitsAsDp
import com.thelightphone.sdk.ui.lightClickable
import kotlin.time.Instant

// same checkerboard-while-loading color as the home grid (BeamMediaGrid.kt); there's
// no SDK color token for it, so it's duplicated rather than shared across two small files.
private val CheckerColorA = Color(0xFFD8D8D8)

/** everything currently live on the server: a thumbnail (when this install is the one
 *  that uploaded it), size, how much longer it has, and a tap through to remove it or
 *  adjust its expiry. */
class BeamLinksScreen(sealedActivity: SealedLightActivity) :
    LightScreen<Unit, BeamLinksViewModel>(sealedActivity) {

    override val viewModelClass: Class<BeamLinksViewModel>
        get() = BeamLinksViewModel::class.java

    override fun createViewModel(): BeamLinksViewModel =
        BeamLinksViewModel(BeamApi(BuildConfig.BEAM_SERVER_URL, BuildConfig.BEAM_UPLOAD_SECRET))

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
        val state by viewModel.state.collectAsState()
        val media = lightContext.media
        val registry = remember { BeamLinkRegistry(lightContext.dataStore) }
        val density = LocalDensity.current
        val thumbnailWidthDp = THUMBNAIL_GRID_UNITS.gridUnitsAsDp()
        val targetPx = remember(thumbnailWidthDp, density) { with(density) { thumbnailWidthDp.roundToPx() } }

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
                    center = LightTopBarCenter.Text("Active Links"),
                    modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
                )

                when (val s = state) {
                    BeamLinksState.Loading -> CenteredMessage("loading…")
                    is BeamLinksState.Failed -> CenteredMessage(s.message)
                    is BeamLinksState.Loaded -> if (s.uploads.isEmpty()) {
                        CenteredMessage("no active links")
                    } else {
                        LightScrollView(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(start = 1f.gridUnitsAsDp()),
                        ) {
                            s.uploads.forEach { upload ->
                                LinkRow(
                                    upload = upload,
                                    media = media,
                                    targetPx = targetPx,
                                    registry = registry,
                                    onClick = {
                                        navigateTo(screenFactory = { BeamLinkDetailScreen(it, upload) }) {
                                            viewModel.refresh()
                                        }
                                    },
                                    onViewMedia = { item ->
                                        navigateTo(screenFactory = {
                                            BeamPreviewScreen(
                                                it,
                                                item,
                                                displaySizeBytes = upload.sizeBytes,
                                                showUploadButton = false,
                                            )
                                        })
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CenteredMessage(text: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 1f.gridUnitsAsDp()),
        contentAlignment = Alignment.Center,
    ) {
        LightText(text = text, variant = LightTextVariant.Copy, align = TextAlign.Center)
    }
}

private const val THUMBNAIL_GRID_UNITS = 3f

@Composable
private fun LinkRow(
    upload: UploadSummary,
    media: LightMedia,
    targetPx: Int,
    registry: BeamLinkRegistry,
    onClick: () -> Unit,
    onViewMedia: (LightMedia.Item) -> Unit,
) {
    var item by remember(upload.token) { mutableStateOf<LightMedia.Item?>(null) }
    var bitmap by remember(upload.token) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(upload.token) {
        val resolved = registry.lookupItem(upload.token) ?: return@LaunchedEffect
        item = resolved
        bitmap = decodeThumbnail(media, resolved, targetPx).bitmap
    }

    val alpha = rememberFadeInAlpha(visible = bitmap != null)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 0.5f.gridUnitsAsDp()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(THUMBNAIL_GRID_UNITS.gridUnitsAsDp())
                .background(CheckerColorA)
                .let { base -> item?.let { base.lightClickable(onClick = { onViewMedia(it) }) } ?: base },
        ) {
            bitmap?.let {
                Image(
                    bitmap = it,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().alpha(alpha),
                )
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .lightClickable(onClick = onClick)
                .padding(start = 0.75f.gridUnitsAsDp()),
        ) {
            LightText(text = formatByteSize(upload.sizeBytes), variant = LightTextVariant.Copy)
            LightText(
                text = formatExpiry(Instant.fromEpochSeconds(upload.expiresAtEpochSeconds)),
                variant = LightTextVariant.Detail,
            )
        }
    }
}
