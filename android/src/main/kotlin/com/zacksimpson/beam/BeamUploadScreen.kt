package com.zacksimpson.beam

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
import com.thelightphone.sdk.LightMedia
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightBottomBar
import com.thelightphone.sdk.ui.LightColors
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightProgressBar
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightTheme
import com.thelightphone.sdk.ui.LightThemeController
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.gridUnitsAsDp
import kotlin.time.Instant

class BeamUploadScreen(
    sealedActivity: SealedLightActivity,
    private val item: LightMedia.Item,
) : LightScreen<Unit, BeamUploadViewModel>(sealedActivity) {

    override val viewModelClass: Class<BeamUploadViewModel>
        get() = BeamUploadViewModel::class.java

    override fun createViewModel(): BeamUploadViewModel = BeamUploadViewModel(
        media = lightContext.media,
        item = item,
        api = BeamApi(BuildConfig.BEAM_SERVER_URL, BuildConfig.BEAM_UPLOAD_SECRET),
        linkRegistry = BeamLinkRegistry(lightContext.dataStore),
        settingsStore = BeamSettingsStore(lightContext.dataStore),
    )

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
        val progress by viewModel.progress.collectAsState()

        LightTheme(colors = themeColors) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LightThemeTokens.colors.background),
            ) {
                when (val s = state) {
                    BeamUploadState.Uploading -> UploadingContent(
                        itemName = item.name,
                        progress = progress,
                        themeColors = themeColors,
                        onBack = { goBack() },
                    )
                    is BeamUploadState.Done -> LinkReadyContent(
                        shareUrl = s.shareUrl,
                        expiresAt = s.expiresAt,
                        onCopy = { lightContext.clipboard.copyText("Beam link", s.shareUrl) },
                        onDone = { goBack() },
                    )
                    is BeamUploadState.Failed -> FailedContent(
                        message = s.message,
                        onRetry = viewModel::retry,
                        onBack = { goBack() },
                    )
                }
            }
        }
    }
}

@Composable
private fun UploadingContent(
    itemName: String,
    progress: Float,
    themeColors: LightColors,
    onBack: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        LightTopBar(
            leftButton = LightBarButton.LightIcon(
                icon = LightIcons.BACK,
                onClick = onBack,
                contentDescription = "Back",
            ),
            center = LightTopBarCenter.Text("Sending"),
            modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 2f.gridUnitsAsDp()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LightText(
                text = itemName,
                variant = LightTextVariant.Copy,
                align = TextAlign.Center,
                modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
            )
            LightProgressBar(colors = themeColors, progress = progress)
        }
    }
}

@Composable
private fun LinkReadyContent(
    shareUrl: String,
    expiresAt: Instant,
    onCopy: () -> Unit,
    onDone: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        LightTopBar(
            center = LightTopBarCenter.Text("Link Ready"),
            modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 2f.gridUnitsAsDp()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LightText(
                text = shareUrl,
                variant = LightTextVariant.Heading,
                monospace = true,
                align = TextAlign.Center,
                modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
            )
            LightText(
                text = formatExpiry(expiresAt),
                variant = LightTextVariant.Detail,
                align = TextAlign.Center,
            )
        }
        LightBottomBar(
            items = listOf(
                LightBarButton.Text(text = "COPY", onClick = onCopy),
                LightBarButton.Text(text = "DONE", onClick = onDone),
            ),
        )
    }
}

@Composable
private fun FailedContent(message: String, onRetry: () -> Unit, onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        LightTopBar(
            leftButton = LightBarButton.LightIcon(
                icon = LightIcons.BACK,
                onClick = onBack,
                contentDescription = "Back",
            ),
            center = LightTopBarCenter.Text("Sending"),
            modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 1f.gridUnitsAsDp()),
            contentAlignment = Alignment.Center,
        ) {
            LightText(text = message, variant = LightTextVariant.Copy, align = TextAlign.Center)
        }
        LightBottomBar(
            items = listOf(
                LightBarButton.Text(text = "RETRY", onClick = onRetry),
            ),
        )
    }
}

