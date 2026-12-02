package com.zacksimpson.beam

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.MotionDurationScale
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import kotlinx.coroutines.withContext

// LightOS ships with the system's animator duration scale forced to 0 (confirmed via
// `adb shell settings get global animator_duration_scale` - 0.0), which otherwise makes
// every Compose animation, this fade included, snap instantly with no visible transition.
// withContext-ing a fixed MotionDurationScale overrides that for just this animation,
// the same fix photos-tool needed for its own thumbnail fade-in.
private object UnscaledMotionDuration : MotionDurationScale {
    override val scaleFactor: Float = 1f
}

private const val FADE_IN_DURATION_MS = 220

/** 0 -> 1 whenever [visible] flips true, ignoring the device's animator duration scale. */
@Composable
fun rememberFadeInAlpha(visible: Boolean): Float {
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        if (visible) {
            withContext(UnscaledMotionDuration) {
                alpha.animateTo(1f, animationSpec = tween(durationMillis = FADE_IN_DURATION_MS))
            }
        } else {
            alpha.snapTo(0f)
        }
    }
    return alpha.value
}
