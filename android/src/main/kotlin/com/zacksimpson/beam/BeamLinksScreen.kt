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

/** everything currently live on the server: size, how much longer it has, and a tap
 *  through to remove it or adjust its expiry. */
class BeamLinksScreen(sealedActivity: SealedLightActivity) :
    LightScreen<Unit, BeamLinksViewModel>(sealedActivity) {

    override val viewModelClass: Class<BeamLinksViewModel>
        get() = BeamLinksViewModel::class.java

    override fun createViewModel(): BeamLinksViewModel =
        BeamLinksViewModel(BeamApi(BuildConfig.BEAM_SERVER_URL, BuildConfig.BEAM_UPLOAD_SECRET))

    @Composable
    override fun Content() {
        val themeColors by LightThemeController.colors.collectAsState()
        val state by viewModel.state.collectAsState()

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
                                    onClick = {
                                        navigateTo(screenFactory = { BeamLinkDetailScreen(it, upload) }) {
                                            viewModel.refresh()
                                        }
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

@Composable
private fun LinkRow(upload: UploadSummary, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .lightClickable(onClick = onClick)
            .padding(vertical = 0.75f.gridUnitsAsDp()),
    ) {
        LightText(text = formatByteSize(upload.sizeBytes), variant = LightTextVariant.Copy)
        LightText(
            text = formatExpiry(Instant.fromEpochSeconds(upload.expiresAtEpochSeconds)),
            variant = LightTextVariant.Detail,
        )
    }
}
