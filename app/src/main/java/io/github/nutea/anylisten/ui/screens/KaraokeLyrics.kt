package io.github.nutea.anylisten.ui.screens

import android.os.SystemClock
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.nutea.anylisten.core.model.LyricLine
import io.github.nutea.anylisten.core.model.LyricTiming
import io.github.nutea.anylisten.ui.PlayerUiState
import kotlinx.coroutines.isActive

/** Interpolate only the visible lyric view, anchored to Media3 samples; never advance while paused. */
@Composable
internal fun rememberLyricPlaybackPosition(state: PlayerUiState, animate: Boolean): State<Long> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latest by rememberUpdatedState(state)
    val position = remember(state.track?.cacheKey) { mutableLongStateOf(state.positionMs) }
    LaunchedEffect(state.positionMs, state.positionSampleTimeMs, state.isPlaying, animate) { position.longValue = state.positionMs }
    LaunchedEffect(lifecycle, animate, state.isPlaying, state.isBuffering, state.track?.cacheKey) {
        if (animate && state.isPlaying && !state.isBuffering) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (isActive) withFrameNanos {
                    val sample = latest
                    // Stop extrapolating if the next 400 ms sample is late, rather than drifting indefinitely.
                    position.longValue = LyricTiming.interpolate(sample.positionMs, sample.positionSampleTimeMs,
                        SystemClock.elapsedRealtime(), sample.playbackSpeed, sample.durationMs)
                }
            }
        }
    }
    return position
}

@Composable
internal fun KaraokeLyricText(line: LyricLine, positionMs: Long, modifier: Modifier = Modifier) {
    KaraokeLyricText(line, positionMs = { positionMs }, modifier = modifier)
}

private data class Glyph(val bounds: Rect, val rtl: Boolean)

/** Cache shaped glyph bounds once per layout. Clip only the overlay as playback advances. */
@Composable
internal fun KaraokeLyricText(line: LyricLine, positionMs: () -> Long, modifier: Modifier = Modifier) {
    var layout by remember(line.text) { mutableStateOf<TextLayoutResult?>(null) }
    val highlight = MaterialTheme.colorScheme.primary
    Text(line.text, style = MaterialTheme.typography.headlineMedium.copy(lineBreak = LineBreak.Heading),
        fontSize = 26.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .56f),
        onTextLayout = { layout = it },
        modifier = modifier.testTag("karaoke_line").drawWithCache {
            val measured = layout ?: return@drawWithCache onDrawWithContent { drawContent() }
            var offset = 0
            val words = line.words.map { word ->
                val end = (offset + word.text.length).coerceAtMost(line.text.length)
                val glyphs = (offset until end).map {
                    Glyph(measured.getBoundingBox(it), measured.getBidiRunDirection(it) == ResolvedTextDirection.Rtl)
                }
                offset = end
                glyphs to glyphs.sumOf { it.bounds.width.toDouble() }.toFloat()
            }
            val path = Path()
            onDrawWithContent {
                drawContent()
                val time = positionMs()
                path.reset()
                words.forEachIndexed { index, (glyphs, lineWidth) ->
                    var remaining = lineWidth * line.words[index].progressAt(time)
                    for (glyph in glyphs) {
                        if (remaining <= 0f) break
                        val box = glyph.bounds
                        val width = remaining.coerceAtMost(box.width)
                        if (width > 0f) {
                            path.addRect(if (glyph.rtl) Rect(box.right - width, box.top, box.right, box.bottom)
                                else Rect(box.left, box.top, box.left + width, box.bottom))
                            remaining -= width
                        }
                    }
                }
                clipPath(path) { drawText(measured, color = highlight) }
            }
        })
}
