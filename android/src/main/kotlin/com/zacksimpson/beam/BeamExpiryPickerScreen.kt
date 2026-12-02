package com.zacksimpson.beam

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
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

data class BeamExpiryOption(val label: String, val hours: Double)

val BEAM_EXPIRY_OPTIONS = listOf(
    BeamExpiryOption("1 Hour", 1.0),
    BeamExpiryOption("6 Hours", 6.0),
    BeamExpiryOption("24 Hours", 24.0),
    BeamExpiryOption("3 Days", 72.0),
    BeamExpiryOption("7 Days", 168.0),
)

/** single-select list, same shape as reminders-native's OptionPickerScreen: tapping an
 *  option returns its hours as the screen result, nothing if backed out. there's no
 *  selected option underlined here - the current value is a live countdown, not a stored
 *  preference, so it generally doesn't land exactly on one of these presets. */
class BeamExpiryPickerScreen(sealedActivity: SealedLightActivity) : SimpleLightScreen<Double?>(sealedActivity) {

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

        LightTheme(colors = themeColors) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LightThemeTokens.colors.background),
            ) {
                LightTopBar(
                    leftButton = LightBarButton.LightIcon(
                        icon = LightIcons.BACK,
                        onClick = { goBack(null) },
                    ),
                    center = LightTopBarCenter.Text("Change Expiration"),
                    modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
                )
                LightScrollView(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 1f.gridUnitsAsDp()),
                ) {
                    BEAM_EXPIRY_OPTIONS.forEach { option ->
                        LightText(
                            text = option.label,
                            variant = LightTextVariant.Heading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .lightClickable(onClick = { goBack(option.hours) })
                                .padding(vertical = 0.75f.gridUnitsAsDp()),
                        )
                    }
                }
            }
        }
    }
}
