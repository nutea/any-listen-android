package io.github.nutea.anylisten.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.nutea.anylisten.R
import io.github.nutea.anylisten.ui.rememberMotionEnabled
import kotlin.math.sin

@Composable
internal fun PlaybackIndicator(isPlaying: Boolean) {
    val animate = isPlaying && rememberMotionEnabled()
    val phase = if (animate) {
        val transition = rememberInfiniteTransition(label = "playing bars")
        transition.animateFloat(0f, (Math.PI * 2).toFloat(),
            infiniteRepeatable(tween(1750, easing = LinearEasing)), label = "bar phase")
    } else null
    val color = MaterialTheme.colorScheme.primary
    val label = stringResource(R.string.queue_now_playing)
    val status = stringResource(if (isPlaying) R.string.indicator_playing else R.string.indicator_paused)
    Canvas(Modifier.size(18.dp).testTag("playback_indicator").semantics {
        contentDescription = label; stateDescription = status
    }) {
        val width = size.width / 7f
        val t = phase?.value
        repeat(4) { index ->
            val ratio = if (t == null) pausedBars[index] else {
                .58f + .25f * sin(t * 2f + index * 1.7f) + .15f * sin(t * 3f - index * 1.2f)
            }
            val height = size.height * ratio
            drawRoundRect(color, Offset(index * width * 2, size.height - height), Size(width, height), CornerRadius(width / 2))
        }
    }
}

private val pausedBars = floatArrayOf(.35f, .7f, .5f, .3f)
