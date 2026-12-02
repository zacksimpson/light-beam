package com.zacksimpson.beam

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.SealedLightActivity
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
import com.thelightphone.sdk.ui.lightClickable
import kotlin.time.Instant

private val EXPIRY_PRESETS = listOf(
    "1 HOUR" to 1.0,
    "6 HOURS" to 6.0,
    "24 HOURS" to 24.0,
    "3 DAYS" to 72.0,
    "7 DAYS" to 168.0,
)

/** one active link: current size/expiry, a tap-list of expiry presets (same link stays
 *  valid, the server rewrites its expiry in place), and a REMOVE button to take it down
 *  right now. */
class BeamLinkDetailScreen(
    sealedActivity: SealedLightActivity,
    private val upload: UploadSummary,
) : LightScreen<Unit, BeamLinkDetailViewModel>(sealedActivity) {

    override val viewModelClass: Class<BeamLinkDetailViewModel>
        get() = BeamLinkDetailViewModel::class.java

    override fun createViewModel(): BeamLinkDetailViewModel = BeamLinkDetailViewModel(
        api = BeamApi(BuildConfig.BEAM_SERVER_URL, BuildConfig.BEAM_UPLOAD_SECRET),
        token = upload.token,
    )

    @Composable
    override fun Content() {
        val themeColors by LightThemeController.colors.collectAsState()
        val state by viewModel.state.collectAsState()

        LaunchedEffect(state) {
            if (state is BeamLinkDetailState.Done) goBack()
        }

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
                    center = LightTopBarCenter.Text(formatByteSize(upload.sizeBytes)),
                    modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 1f.gridUnitsAsDp()),
                ) {
                    LightText(
                        text = formatExpiry(Instant.fromEpochSeconds(upload.expiresAtEpochSeconds)),
                        variant = LightTextVariant.Copy,
                        modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
                    )

                    val failure = state as? BeamLinkDetailState.Failed
                    if (failure != null) {
                        LightText(
                            text = failure.message,
                            variant = LightTextVariant.Detail,
                            modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
                        )
                    }

                    LightText(
                        text = "SET EXPIRY TO",
                        variant = LightTextVariant.Detail,
                        modifier = Modifier.padding(bottom = 0.25f.gridUnitsAsDp()),
                    )
                    EXPIRY_PRESETS.forEach { (label, hours) ->
                        LightText(
                            text = label,
                            variant = LightTextVariant.Copy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .lightClickable(onClick = { viewModel.setExpiry(hours) })
                                .padding(vertical = 0.5f.gridUnitsAsDp()),
                        )
                    }
                }

                LightBottomBar(
                    items = listOf(
                        LightBarButton.Text(
                            text = "COPY",
                            onClick = { lightContext.clipboard.copyText("Beam link", upload.shareUrl) },
                        ),
                        LightBarButton.Text(text = "REMOVE", onClick = { viewModel.remove() }),
                    ),
                )
            }
        }
    }
}
