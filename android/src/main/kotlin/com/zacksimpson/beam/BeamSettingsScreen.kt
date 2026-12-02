package com.zacksimpson.beam

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightIcon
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

/** same list-of-rows shape as reminders-native's Settings tab, just with one row so far:
 *  the title shown on a link's recipient-facing page (and its link preview card). */
class BeamSettingsScreen(sealedActivity: SealedLightActivity) :
    LightScreen<Unit, BeamSettingsViewModel>(sealedActivity) {

    override val viewModelClass: Class<BeamSettingsViewModel>
        get() = BeamSettingsViewModel::class.java

    override fun createViewModel(): BeamSettingsViewModel = BeamSettingsViewModel(
        api = BeamApi(BuildConfig.BEAM_SERVER_URL, BuildConfig.BEAM_UPLOAD_SECRET),
        store = BeamSettingsStore(lightContext.dataStore),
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
                    center = LightTopBarCenter.Text("Settings"),
                    modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
                )

                val failure = state as? BeamSettingsState.Failed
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
                    label = "Page Title",
                    value = state.pageTitle,
                    onClick = {
                        val pageTitle = state.pageTitle
                        navigateTo(screenFactory = { BeamPageTitleEditorScreen(it, pageTitle) }) { result ->
                            if (result != null && result.isNotBlank()) viewModel.setPageTitle(result)
                        }
                    },
                )

                ToggleRow(
                    label = "Strip Metadata",
                    description = "Removes EXIF and location data",
                    enabled = state.stripMetadata,
                    onToggle = viewModel::setStripMetadata,
                )
            }
        }
    }
}

/** label + current value, tap through to change it - same shape as BeamLinkDetailScreen's
 *  own ValueRow (itself matching reminders-native's Task Behaviors screen). */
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

/** same shape as the system Settings toggles (e.g. General > Haptic Feedback): the
 *  switch icon on the left, a heading-size title, and a smaller detail caption under
 *  it. whole row is the hit target, tap anywhere to flip it. */
@Composable
private fun ToggleRow(label: String, description: String, enabled: Boolean, onToggle: (Boolean) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .lightClickable(onClick = { onToggle(!enabled) })
            .padding(
                start = 1.5f.gridUnitsAsDp(),
                end = 1.5f.gridUnitsAsDp(),
                top = 1f.gridUnitsAsDp(),
                bottom = 1f.gridUnitsAsDp(),
            ),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LightIcon(
                icon = if (enabled) LightIcons.TOGGLE_STATE_ON else LightIcons.TOGGLE_STATE_OFF,
                modifier = Modifier.padding(end = 1f.gridUnitsAsDp()),
            )
            LightText(text = label, variant = LightTextVariant.Heading)
        }
        LightText(
            text = description,
            variant = LightTextVariant.Detail,
            modifier = Modifier.padding(start = 3f.gridUnitsAsDp()),
        )
    }
}
