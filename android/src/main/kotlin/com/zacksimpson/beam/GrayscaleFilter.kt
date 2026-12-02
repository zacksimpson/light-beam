package com.zacksimpson.beam

import android.util.Log
import com.thelightphone.sdk.SealedLightContext

private const val TAG = "BeamGrayscale"
private const val KEY_DALTONIZER_ENABLED = "accessibility_display_daltonizer_enabled"
private const val KEY_DALTONIZER_MODE = "accessibility_display_daltonizer"

// LightOS keeps a systemwide grayscale filter on everywhere except Camera/Album; nothing
// in light-sdk exposes a supported way to opt into color, so this ports the same
// Settings.Secure approach photos-tool needed (needs WRITE_SECURE_SETTINGS, see lighttool.toml).
// call keepColorOn from every screen's willShow() and restoreGrayscale from every screen's
// onAppPause(), not just the home screen. those fire on whichever screen is currently on top,
// so backgrounding while a pushed screen is up won't restore grayscale unless it's wired in too.
object GrayscaleFilter {
    private var wasEnabledBeforeWeTouchedIt = false
    private var previousMode = 0
    private var weDisabledIt = false

    fun keepColorOn(lightContext: SealedLightContext) {
        val enabled = lightContext.getSecureSettingInt(KEY_DALTONIZER_ENABLED, 0)
        if (enabled != 1) return // already color; nothing to undo later either

        val mode = lightContext.getSecureSettingInt(KEY_DALTONIZER_MODE, 0)
        wasEnabledBeforeWeTouchedIt = true
        previousMode = mode
        weDisabledIt = lightContext.putSecureSettingInt(KEY_DALTONIZER_ENABLED, 0)
        if (!weDisabledIt) {
            Log.w(TAG, "couldn't disable the daltonizer; is WRITE_SECURE_SETTINGS granted? " +
                "adb shell pm grant com.zacksimpson.beam android.permission.WRITE_SECURE_SETTINGS")
        }
    }

    fun restoreGrayscale(lightContext: SealedLightContext) {
        if (!weDisabledIt || !wasEnabledBeforeWeTouchedIt) return
        lightContext.putSecureSettingInt(KEY_DALTONIZER_MODE, previousMode)
        lightContext.putSecureSettingInt(KEY_DALTONIZER_ENABLED, 1)
        weDisabledIt = false
    }
}
