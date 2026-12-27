package io.github.nutea.anylisten.ui

import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext

internal val LocalMotionEnabled = staticCompositionLocalOf { true }

// One observer for the window. Canvas-based visualizers must also stop at zero scale.
@Composable
internal fun systemMotionEnabled(): Boolean {
    val resolver = LocalContext.current.contentResolver
    fun enabled() = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    var motion by remember(resolver) { mutableStateOf(enabled()) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { motion = enabled() }
        }
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        motion = enabled()
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return motion
}

@Composable
fun rememberMotionEnabled(): Boolean = LocalMotionEnabled.current

internal val ListenEase = CubicBezierEasing(.22f, .8f, .24f, 1f)

/** Apply to the same interaction source as the clickable. Never shrink the hit target. */
@Composable
internal fun Modifier.pressFeedback(source: MutableInteractionSource, scale: Float = .96f): Modifier {
    if (!rememberMotionEnabled()) return this
    val pressed by source.collectIsPressedAsState()
    val amount = animateFloatAsState(
        if (pressed) scale else 1f,
        animationSpec = if (pressed) tween(85, easing = FastOutSlowInEasing)
            else spring(dampingRatio = .72f, stiffness = 560f), label = "touch",
    )
    return graphicsLayer { scaleX = amount.value; scaleY = amount.value }
}

fun View.tickHaptic() {
    if (isHapticFeedbackEnabled) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
}

fun View.confirmHaptic() {
    if (!isHapticFeedbackEnabled) return
    if (Build.VERSION.SDK_INT >= 30) performHapticFeedback(HapticFeedbackConstants.CONFIRM)
    else performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
}

fun playerEnter(enabled: Boolean): EnterTransition =
    if (enabled) slideInVertically(tween(370, easing = ListenEase)) { it } else EnterTransition.None

fun playerExit(enabled: Boolean): ExitTransition =
    if (enabled) slideOutVertically(tween(290, easing = CubicBezierEasing(.32f, .02f, .5f, 1f))) { it }
    else ExitTransition.None

fun crossfadeSpec(enabled: Boolean) =
    if (enabled) fadeIn(tween(180)) togetherWith fadeOut(tween(120)) else EnterTransition.None togetherWith ExitTransition.None
