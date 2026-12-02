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

/** one active link: a settings-style row (current time remaining, tap through to change
 *  it - same ValueRow shape as reminders-native's Task Behaviors screen), and COPY /
 *  REMOVE at the bottom. REMOVE goes through a confirm screen first, same as the SDK's
 *  own AuthenticatorConfirmRemoveScreen. */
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

                Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    val failure = state as? BeamLinkDetailState.Failed
                    if (failure != null) {
                        LightText(
                            text = failure.message,
                            variant = LightTextVariant.Detail,
                            modifier = Modifier.padding(
                                horizontal = 1.5f.gridUnitsAsDp(),
                                vertical = 1f.gridUnitsAsDp(),
                            ),
                        )
                    }

                    ValueRow(
                        label = "Link Expiration",
                        value = formatExpiry(Instant.fromEpochSeconds(upload.expiresAtEpochSeconds)),
                        onClick = {
                            navigateTo(screenFactory = { BeamExpiryPickerScreen(it) }) { hours ->
                                if (hours != null) viewModel.setExpiry(hours)
                            }
                        },
                    )
                }

                LightBottomBar(
                    items = listOf(
                        LightBarButton.Text(
                            text = "COPY",
                            onClick = { lightContext.clipboard.copyText("Beam link", upload.shareUrl) },
                        ),
                        LightBarButton.Text(
                            text = "REMOVE",
                            onClick = {
                                navigateTo(screenFactory = { BeamConfirmRemoveLinkScreen(it, upload) }) { confirmed ->
                                    if (confirmed) viewModel.remove()
                                }
                            },
                        ),
                    ),
                )
            }
        }
    }
}

/** label + current value, tap through to change it - same shape as reminders-native's
 *  Task Behaviors screen (e.g. "Default List" / "After Quick Add"). */
@Composable
private fun ValueRow(label: String, value: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .lightClickable(onClick = onClick)
            .padding(start = 1.5f.gridUnitsAsDp(), top = 1f.gridUnitsAsDp(), bottom = 1f.gridUnitsAsDp()),
    ) {
        LightText(text = label, variant = LightTextVariant.Detail)
        LightText(text = value, variant = LightTextVariant.Heading)
    }
}
