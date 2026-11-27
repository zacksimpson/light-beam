package com.zacksimpson.beam

import android.Manifest
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import com.thelightphone.sdk.InitialScreen
import com.thelightphone.sdk.LightMedia
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.rememberPermissionRequestLauncher
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightBottomBar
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

@InitialScreen
class BeamHomeScreen(sealedActivity: SealedLightActivity) :
    LightScreen<Unit, BeamHomeViewModel>(sealedActivity) {

    override val viewModelClass: Class<BeamHomeViewModel>
        get() = BeamHomeViewModel::class.java

    override fun createViewModel(): BeamHomeViewModel = BeamHomeViewModel(lightContext.media)

    @Composable
    override fun Content() {
        val themeColors by LightThemeController.colors.collectAsState()
        val state by viewModel.state.collectAsState()
        val imagesPermissionLauncher = rememberPermissionRequestLauncher(Manifest.permission.READ_MEDIA_IMAGES)
        val videosPermissionLauncher = rememberPermissionRequestLauncher(Manifest.permission.READ_MEDIA_VIDEO)

        LightTheme(colors = themeColors) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LightThemeTokens.colors.background),
            ) {
                when (val s = state) {
                    BeamHomeState.CheckingAccess -> CheckingAccessContent()
                    BeamHomeState.AccessNeeded -> AccessNeededContent(
                        onGrant = {
                            imagesPermissionLauncher?.launch()
                            videosPermissionLauncher?.launch()
                        },
                    )
                    is BeamHomeState.Ready -> MediaListContent(
                        images = s.images,
                        videos = s.videos,
                        onSelect = { item ->
                            navigateTo(screenFactory = { BeamUploadScreen(it, item) })
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun CheckingAccessContent() {
    Column(modifier = Modifier.fillMaxSize()) {
        LightTopBar(
            center = LightTopBarCenter.Text("Beam"),
            modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
        )
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            LightText(text = "checking access…", variant = LightTextVariant.Copy)
        }
    }
}

@Composable
private fun AccessNeededContent(onGrant: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        LightTopBar(
            center = LightTopBarCenter.Text("Beam"),
            modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 1f.gridUnitsAsDp()),
            contentAlignment = Alignment.Center,
        ) {
            LightText(
                text = "Beam needs access to your photos and videos to send them.",
                variant = LightTextVariant.Copy,
                align = TextAlign.Center,
            )
        }
        LightBottomBar(
            items = listOf(
                LightBarButton.Text(text = "GRANT ACCESS", onClick = onGrant),
            ),
        )
    }
}

@Composable
private fun MediaListContent(
    images: List<LightMedia.Item.Image>,
    videos: List<LightMedia.Item.Video>,
    onSelect: (LightMedia.Item) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        LightTopBar(
            center = LightTopBarCenter.Text("Beam"),
            modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
        )
        if (images.isEmpty() && videos.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 1f.gridUnitsAsDp()),
                contentAlignment = Alignment.Center,
            ) {
                LightText(
                    text = "no photos or videos found",
                    variant = LightTextVariant.Copy,
                    align = TextAlign.Center,
                )
            }
        } else {
            LightScrollView(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(start = 1f.gridUnitsAsDp()),
            ) {
                if (images.isNotEmpty()) {
                    LightText(
                        text = "PHOTOS",
                        variant = LightTextVariant.Detail,
                        modifier = Modifier.padding(top = 0.5f.gridUnitsAsDp(), bottom = 0.25f.gridUnitsAsDp()),
                    )
                    images.forEach { image ->
                        MediaRow(name = image.name, sizeBytes = image.sizeBytes, onClick = { onSelect(image) })
                    }
                }
                if (videos.isNotEmpty()) {
                    LightText(
                        text = "VIDEOS",
                        variant = LightTextVariant.Detail,
                        modifier = Modifier.padding(top = 1f.gridUnitsAsDp(), bottom = 0.25f.gridUnitsAsDp()),
                    )
                    videos.forEach { video ->
                        MediaRow(name = video.name, sizeBytes = video.sizeBytes, onClick = { onSelect(video) })
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaRow(name: String, sizeBytes: Long, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .lightClickable(onClick = onClick)
            .padding(vertical = 0.75f.gridUnitsAsDp()),
    ) {
        LightText(text = name, variant = LightTextVariant.Copy)
        LightText(text = formatByteSize(sizeBytes), variant = LightTextVariant.Detail)
    }
}
