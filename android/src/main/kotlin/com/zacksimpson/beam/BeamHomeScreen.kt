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
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightTheme
import com.thelightphone.sdk.ui.LightThemeController
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.gridUnitsAsDp

@InitialScreen
class BeamHomeScreen(sealedActivity: SealedLightActivity) :
    LightScreen<Unit, BeamHomeViewModel>(sealedActivity) {

    override val viewModelClass: Class<BeamHomeViewModel>
        get() = BeamHomeViewModel::class.java

    override fun createViewModel(): BeamHomeViewModel = BeamHomeViewModel(lightContext.media)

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
                        items = s.items,
                        media = lightContext.media,
                        onSelect = { item ->
                            navigateTo(screenFactory = { BeamPreviewScreen(it, item) })
                        },
                        onOpenLinks = {
                            navigateTo(screenFactory = { BeamLinksScreen(it) })
                        },
                        onOpenSettings = {
                            navigateTo(screenFactory = { BeamSettingsScreen(it) })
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
    items: List<LightMedia.Item>,
    media: LightMedia,
    onSelect: (LightMedia.Item) -> Unit,
    onOpenLinks: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        LightTopBar(
            leftButton = LightBarButton.LightIcon(
                icon = LightIcons.LIST,
                onClick = onOpenSettings,
            ),
            center = LightTopBarCenter.Text("Beam"),
            rightButton = LightBarButton.LightIcon(
                icon = LightIcons.TETHERING,
                onClick = onOpenLinks,
            ),
        )
        if (items.isEmpty()) {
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
            BeamMediaGrid(
                items = items,
                media = media,
                onSelect = onSelect,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
