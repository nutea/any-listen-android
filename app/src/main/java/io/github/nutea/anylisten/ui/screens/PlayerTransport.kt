package io.github.nutea.anylisten.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nutea.anylisten.R
import io.github.nutea.anylisten.core.model.PlaybackMode
import io.github.nutea.anylisten.ui.PlayerUiState
import io.github.nutea.anylisten.ui.pressFeedback
import io.github.nutea.anylisten.ui.rememberMotionEnabled
import io.github.nutea.anylisten.ui.tickHaptic

@Composable
internal fun PlayerTransport(
    state: PlayerUiState,
    downloaded: Boolean,
    actions: PlayerActions,
    scrub: MutableState<Float?>,
    compact: Boolean,
    short: Boolean,
    openSheet: (String) -> Unit,
) {
    val mode = PlaybackMode.from(state.repeat, state.shuffled)
    val spacing = when { short -> 0.dp; compact -> 4.dp; else -> 12.dp }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        state.error?.let { message ->
            Box(Modifier.heightIn(max = if (compact) 64.dp else 108.dp).verticalScroll(rememberScrollState())) {
                Notice(message, error = true)
            }
        }
        // Changing tracks during a drag should cancel that gesture, never seek the new song.
        key(state.track?.cacheKey) { PlaybackSlider(state, scrub, short, actions.seek) }
        Row(Modifier.padding(vertical = spacing).widthIn(max = 300.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            SkipButton(Icons.Rounded.SkipPrevious, stringResource(R.string.cd_previous), actions.previous)
            val interaction = remember { MutableInteractionSource() }
            FilledIconButton(
                onClick = actions.toggle,
                interactionSource = interaction,
                modifier = Modifier.size(when { short -> 56.dp; compact -> 60.dp; else -> 70.dp }).pressFeedback(interaction, .90f),
            ) { PlaybackToggleGlyph(state, large = true) }
            SkipButton(Icons.Rounded.SkipNext, stringResource(R.string.cd_next), actions.next)
        }
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { openSheet("mode") }) {
                    Icon(modeIcon(mode), stringResource(modeLabel(mode)))
                }
                IconButton(onClick = actions.download, enabled = !downloaded,
                    modifier = Modifier.testTag("player_download")) {
                    Icon(if (downloaded) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                        stringResource(if (downloaded) R.string.cd_downloaded else R.string.cd_download))
                }
                if (state.sleepTimer.active) {
                    val label = sleepTimerLabel(state.sleepTimer, compact = true)
                    TextButton(onClick = { openSheet("sleep") },
                        modifier = Modifier.weight(1f, fill = false).testTag("active_sleep_timer"),
                        contentPadding = PaddingValues(horizontal = 4.dp)) {
                        Icon(Icons.Rounded.Bedtime, stringResource(R.string.sleep_timer), Modifier.size(16.dp))
                        Text(label, modifier = Modifier.padding(start = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"))
                    }
                }
                IconButton(onClick = actions.comments, modifier = Modifier.testTag("player_comments")) {
                    Icon(Icons.Outlined.ChatBubbleOutline, stringResource(R.string.song_comments), Modifier.size(22.dp))
                }
                IconButton(onClick = { openSheet("queue") }) {
                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.open_queue), Modifier.size(26.dp))
                }
            }
        }
    }
}

@Composable
private fun SkipButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    IconButton(onClick = onClick, interactionSource = interaction,
        modifier = Modifier.size(56.dp).pressFeedback(interaction, .86f)) {
        Icon(icon, label, Modifier.size(38.dp))
    }
}

/** A single accessible action throughout the icon transition, including while buffering. */
@Composable
internal fun PlaybackToggleGlyph(state: PlayerUiState, large: Boolean = false) {
    val pause = state.isPlaying || state.playWhenReady
    val action = stringResource(if (pause) R.string.cd_pause else R.string.cd_play)
    val loading = stringResource(R.string.playback_loading)
    val motion = rememberMotionEnabled()
    Box(Modifier.size(if (large) 48.dp else 34.dp).semantics {
        contentDescription = action
        if (state.isBuffering) stateDescription = loading
    }, contentAlignment = Alignment.Center) {
        if (state.isBuffering) {
            val spinner = Modifier.fillMaxSize().testTag("playback_loading_spinner")
            if (motion) CircularProgressIndicator(spinner, color = LocalContentColor.current, strokeWidth = 2.dp)
            else {
                val ink = LocalContentColor.current
                Canvas(spinner.padding(1.dp)) {
                    drawArc(ink, -90f, 270f, useCenter = false, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                }
            }
        }
        Crossfade(pause, animationSpec = tween(if (motion) 125 else 0), label = "Play or pause") { pausedIcon ->
            Icon(if (pausedIcon) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null,
                Modifier.size(if (large) 38.dp else 24.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaybackSlider(state: PlayerUiState, scrub: MutableState<Float?>, short: Boolean, onSeek: (Long) -> Unit) {
    val duration = state.durationMs.coerceAtLeast(0L)
    var dragging by scrub
    val progress = dragging ?: if (duration == 0L) 0f else (state.positionMs.toFloat() / duration).coerceIn(0f, 1f)
    val scrubbing = dragging != null && duration > 0L
    val elapsed = formatMs(if (scrubbing) (progress * duration).toLong() else state.positionMs)
    val total = formatMs(duration)
    val motion = rememberMotionEnabled()
    val focus = animateFloatAsState(if (scrubbing) 1f else 0f, tween(if (motion) 150 else 0), label = "Scrub focus")
    val view = LocalView.current
    val ink = MaterialTheme.colorScheme.primary
    val text = MaterialTheme.colorScheme.onSurfaceVariant
    val thumb = if (duration > 0L) ink else text.copy(alpha = .4f)
    val colors = SliderDefaults.colors(activeTrackColor = ink,
        inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = .15f))
    val label = stringResource(R.string.player_progress)
    Box(Modifier.fillMaxWidth()) {
        Slider(value = progress, onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { fraction ->
                    if (duration > 0) {
                        view.tickHaptic()
                        onSeek((fraction * duration).toLong().coerceIn(0L, duration))
                    }
                }
                dragging = null
            },
            enabled = duration > 0,
            modifier = Modifier.fillMaxWidth().testTag("player_progress").semantics {
                contentDescription = label
                stateDescription = "$elapsed / $total"
            },
            colors = colors,
            // Keep the thumb's measured width fixed so enlarging it never changes seek mapping.
            thumb = {
                Box(Modifier.size(16.dp).drawBehind {
                    val expansion = focus.value
                    if (expansion > 0f) drawCircle(thumb.copy(alpha = .13f * expansion), 18.dp.toPx())
                    drawCircle(thumb, (6 + 3 * expansion).dp.toPx())
                })
            },
            track = {
                SliderDefaults.Track(sliderState = it,
                    modifier = Modifier.height(5.dp).graphicsLayer { scaleY = 1f + .65f * focus.value },
                    colors = colors, enabled = duration > 0, thumbTrackGapSize = 0.dp, drawStopIndicator = null)
            })
        val numerals = (if (short) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium)
            .copy(fontFeatureSettings = "tnum")
        Row(Modifier.fillMaxWidth().padding(start = 3.dp, end = 3.dp, top = if (short) 32.dp else 38.dp),
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text(elapsed, style = numerals, color = if (scrubbing) ink else text)
            Text(total, style = numerals, color = text)
        }
    }
}
