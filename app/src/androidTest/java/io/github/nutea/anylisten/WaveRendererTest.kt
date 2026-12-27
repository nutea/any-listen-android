package io.github.nutea.anylisten

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import io.github.nutea.anylisten.core.model.PlayerStyle
import io.github.nutea.anylisten.core.playback.AudioWaveSignal
import io.github.nutea.anylisten.ui.screens.PlayerPalette
import io.github.nutea.anylisten.ui.screens.WaveMotion
import io.github.nutea.anylisten.ui.screens.WaveStylePreview
import io.github.nutea.anylisten.ui.screens.wavePainter
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class WaveRendererTest {
    @get:Rule val compose = createComposeRule()
    private val waves = PlayerStyle.entries.filter { it.hasWave }
    private val palette = PlayerPalette.Fallback

    @Test fun amplitudeChangesTheArtworkAtTheSamePhase() {
        val quiet = WaveMotion()
        val loud = WaveMotion()
        repeat(64) {
            quiet.advance(.02f, AudioWaveSignal.Sample())
            loud.advance(.02f, AudioWaveSignal.Sample(.8f, .95f))
        }
        assertEquals(quiet.phase, loud.phase, 0f)
        for (style in waves) {
            val painter = wavePainter(style, palette, preview = false)
            fun render(motion: WaveMotion) = Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888).apply {
                eraseColor(palette.top.toArgb())
                val canvas = Canvas(this)
                canvas.translate(160f, 160f)
                canvas.scale(.32f, .32f)
                painter.draw(canvas, motion.phase, motion)
            }
            val before = render(quiet)
            val after = render(loud)
            assertFalse("$style must respond to the audio level, even with its clock frozen", before.sameAs(after))
            assertTrue("$style must not mutate its geometry between identical frames", before.sameAs(render(quiet)))
        }
    }

    @Test fun amplitudeHistoryAdvancesAndDecaysWithTime() {
        val motion = WaveMotion()
        repeat(8) { motion.advance(.025f, AudioWaveSignal.Sample(1f, 1f)) }
        assertTrue(motion.echo(0f) > .9f)
        assertEquals(0f, motion.echo(.5f), .001f)
        repeat(16) { motion.advance(.025f, AudioWaveSignal.Sample()) }
        assertTrue(motion.echo(.5f) > .8f)
        assertTrue(motion.echo(0f) < .2f)
        repeat(90) { motion.advance(.025f, AudioWaveSignal.Sample()) }
        assertTrue(motion.echo(1f) < .01f)
    }

    @Test fun newTrackKeepsOrientationWithoutCarryingOverThePreviousSignal() {
        val clock = mutableFloatStateOf(0f)
        val first = WaveMotion(clock = clock)
        repeat(2700) { first.advance(.02f, AudioWaveSignal.Sample(.8f, .9f)) }
        assertEquals((Math.PI / 4).toFloat(), first.phase, .005f) // 54 s wraps once around the 48 s cycle.
        assertTrue(first.echo(.9f) > .8f)
        val next = WaveMotion(clock = clock)
        assertEquals(first.phase, next.phase, 0f)
        assertEquals(0f, next.level, 0f)
        assertEquals(0f, next.echo(.9f), 0f)
    }

    @Test fun previewsAreStaticAndDoNotSubscribeOrDuplicateTheActivePlayerTag() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Column(Modifier.background(palette.top)) {
                waves.chunked(3).forEach { row ->
                    Row {
                        row.forEach { WaveStylePreview(null, it, palette, Modifier.size(60.dp)) }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(80)
        waves.forEach { compose.onNodeWithTag("audio_wave_${it.name}").assertDoesNotExist() }
        val before = compose.onRoot().captureToImage().asAndroidBitmap()
        compose.mainClock.advanceTimeBy(1200)
        assertTrue(before.sameAs(compose.onRoot().captureToImage().asAndroidBitmap()))
        assertFalse(AudioWaveSignal.enabled)
    }
}
