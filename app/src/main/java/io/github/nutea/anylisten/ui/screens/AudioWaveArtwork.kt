package io.github.nutea.anylisten.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.core.graphics.withTranslation
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import io.github.nutea.anylisten.R
import io.github.nutea.anylisten.core.model.PlayerStyle
import io.github.nutea.anylisten.core.playback.AudioWaveSignal
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

private data class StyleLabels(val name: Int, val detail: Int)

private fun PlayerStyle.labels(): StyleLabels = when (this) {
    PlayerStyle.CLASSIC -> StyleLabels(R.string.player_style_classic, R.string.player_style_classic_detail)
    PlayerStyle.IMMERSIVE -> StyleLabels(R.string.player_style_immersive, R.string.player_style_immersive_detail)
    PlayerStyle.COSMIC_DUST -> StyleLabels(R.string.player_style_dust, R.string.player_style_dust_detail)
    PlayerStyle.PULSE_PARTICLES -> StyleLabels(R.string.player_style_particles, R.string.player_style_particles_detail)
    PlayerStyle.CRYSTAL_WAVE -> StyleLabels(R.string.player_style_crystal, R.string.player_style_crystal_detail)
    PlayerStyle.SILK_RIBBON -> StyleLabels(R.string.player_style_silk, R.string.player_style_silk_detail)
    PlayerStyle.VINYL -> StyleLabels(R.string.player_style_vinyl, R.string.player_style_vinyl_detail)
    PlayerStyle.ECHO_ARCS -> StyleLabels(R.string.player_style_echo, R.string.player_style_echo_detail)
}

internal fun playerStyleName(style: PlayerStyle): Int = style.labels().name
internal fun playerStyleDetail(style: PlayerStyle): Int = style.labels().detail

internal const val TURN = 2f * PI.toFloat()

/**
 * One clock for the art layer and the canvas. The main thread advances the envelopes and
 * sample trail before publishing the phase. Draw callbacks observe that single state value.
 */
internal class WaveMotion(
    preview: Boolean = false,
    clock: MutableFloatState = mutableFloatStateOf(if (preview) .41f else 0f),
) {
    var phase by clock
        private set
    var level = if (preview) .64f else 0f
        private set
    var peak = if (preview) .87f else 0f
        private set
    var pulse = if (preview) .46f else 0f
        private set

    // Recent amplitude, not an FFT. The fixed time step keeps the trail speed independent of Hz.
    private val trail = FloatArray(40) { if (preview) .51f + .32f * sin(it * .55f) + .15f * sin(it * 1.3f) else 0f }
    private var start = 0
    private var elapsed = 0f

    fun advance(dt: Float, sample: AudioWaveSignal.Sample) {
        val previous = level
        level += (sample.level - level) * (1f - exp(-dt * if (sample.level > level) 22f else 5f))
        peak += (sample.peak - peak) * (1f - exp(-dt * if (sample.peak > peak) 34f else 8f))
        pulse = maxOf(pulse * exp(-6f * dt), ((sample.level - previous) * 2.6f).coerceIn(0f, 1f))
        elapsed += dt
        while (elapsed >= .025f) {
            elapsed -= .025f
            start = (start + trail.lastIndex) % trail.size
            trail[start] = .72f * level + .28f * peak
        }
        phase = (phase + dt * (TURN / 48f)) % TURN
    }

    fun echo(distance: Float): Float {
        val index = (distance * (trail.size - 2) - elapsed / .025f).coerceAtLeast(0f)
        val lower = index.toInt()
        val a = trail[(start + lower) % trail.size]
        val b = trail[(start + lower + 1) % trail.size]
        return a + (b - a) * (index - lower)
    }
}

@Composable
private fun rememberWaveMotion(active: Boolean, trackKey: String?, signal: () -> AudioWaveSignal.Sample): WaveMotion {
    // Preserve orientation across tracks, but never draw another song's levels or history.
    val clock = remember { mutableFloatStateOf(0f) }
    val motion = remember(trackKey) { WaveMotion(clock = clock) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latestSignal by rememberUpdatedState(signal)
    LaunchedEffect(active, lifecycle, motion) {
        if (!active) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            AudioWaveSignal.acquire()
            try {
                var previous = 0L
                while (isActive) withFrameNanos { now ->
                    if (previous == 0L) previous = now
                    val elapsed = now - previous
                    // Follow vsync up to ~60 Hz. Never fast-forward across a stall or pause.
                    if (elapsed >= 16_000_000L) {
                        previous = now
                        motion.advance((elapsed / 1_000_000_000f).coerceAtMost(.1f), latestSignal())
                    }
                }
            } finally { AudioWaveSignal.release() }
        }
    }
    return motion
}

@Composable
internal fun AudioWaveArtwork(image: Any?, style: PlayerStyle, palette: PlayerPalette, active: Boolean,
    modifier: Modifier = Modifier, trackKey: String? = null, signal: () -> AudioWaveSignal.Sample = { AudioWaveSignal.current() }) {
    WaveArtwork(image, style, palette, rememberWaveMotion(active, trackKey, signal), preview = false,
        modifier = modifier.testTag("audio_wave_${style.name}"))
}

/** The chooser uses the real renderer at a fixed phase, without a lifecycle or PCM subscription. */
@Composable
internal fun WaveStylePreview(image: Any?, style: PlayerStyle, palette: PlayerPalette, modifier: Modifier = Modifier) {
    WaveArtwork(image, style, palette, remember { WaveMotion(preview = true) }, preview = true, modifier)
}

@Composable
private fun WaveArtwork(image: Any?, style: PlayerStyle, palette: PlayerPalette, motion: WaveMotion,
    preview: Boolean, modifier: Modifier) {
    val painter = remember(style, palette, preview) { wavePainter(style, palette, preview) }
    val shape = if (painter.cornerPercent == 50) CircleShape else RoundedCornerShape(painter.cornerPercent)
    // Isolate this redraw from the pager, song details and transport controls.
    Box(modifier.graphicsLayer().drawBehind {
        val phase = motion.phase
        val canvas = drawContext.canvas.nativeCanvas
        val scale = size.minDimension / 1000f
        canvas.withTranslation(center.x, center.y) {
            scale(scale, scale)
            painter.draw(this, phase, motion)
        }
    }, contentAlignment = Alignment.Center) {
        val rotate = !preview && painter.rotationDegrees != 0f
        Box(Modifier.fillMaxSize(painter.coverFraction).graphicsLayer {
            rotationZ = if (rotate) motion.phase / TURN * painter.rotationDegrees else 0f
        }.clip(shape)) {
            // The record already draws its own central label. Avoid a second record inside it.
            if (style != PlayerStyle.VINYL) Image(painterResource(R.drawable.cover_default_track), null,
                Modifier.fillMaxSize().background(palette.top), contentScale = ContentScale.Crop)
            if (image != null) AsyncImage(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}
