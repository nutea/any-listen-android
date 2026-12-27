package io.github.nutea.anylisten.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nutea.anylisten.R
import io.github.nutea.anylisten.core.model.LyricLine
import io.github.nutea.anylisten.core.model.LyricTiming
import io.github.nutea.anylisten.ui.ListenEase
import io.github.nutea.anylisten.ui.PlayerUiState

/** Parser order is chronological. Preserve the last line when timestamps coincide. */
internal fun List<LyricLine>.indexAt(time: Long): Int {
    var left = 0
    var right = size
    while (left < right) {
        val center = (left + right) ushr 1
        if (this[center].timeMs <= time) left = center + 1 else right = center
    }
    return left - 1
}

private val lyricFade = Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithCache {
        val mask = Brush.verticalGradient(0f to Color.Transparent, .07f to Color.Black,
            .88f to Color.Black, 1f to Color.Transparent)
        onDrawWithContent {
            drawContent()
            drawRect(mask, blendMode = BlendMode.DstIn)
        }
    }

@Composable
internal fun LyricsPane(state: PlayerUiState, onSeek: (Long) -> Unit, scrub: State<Float?>, motion: Boolean, visible: Boolean) {
    val lines = state.lyrics?.displayLines(state.karaokeEnabled).orEmpty()
    if (lines.isEmpty()) {
        val plain = listOfNotNull(
            state.lyrics?.raw?.takeIf { it.isNotBlank() },
            state.lyrics?.romanizationRaw?.takeIf { state.showRomanization && it.isNotBlank() },
            state.lyrics?.translationRaw?.takeIf { state.showTranslation && it.isNotBlank() },
        ).joinToString("\n\n")
        if (plain.isNotBlank()) {
            Text(plain, fontSize = 24.sp, lineHeight = 38.sp, color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxSize().then(lyricFade).testTag("plain_lyrics")
                    .verticalScroll(rememberScrollState()).padding(vertical = 32.dp))
        } else Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
            EmptyContent(Icons.Rounded.Lyrics, stringResource(R.string.lyrics_empty), stringResource(R.string.lyrics_empty_detail))
        }
        return
    }

    val scrubbing by remember(scrub) { derivedStateOf { scrub.value != null } }
    val clock = rememberLyricPlaybackPosition(state,
        visible && motion && !scrubbing && state.karaokeEnabled && state.lyrics?.karaokeLines?.isNotEmpty() == true)
    val offset = state.lyricOffsetMs
    val duration = state.durationMs
    val lyricTime = remember(clock, offset, scrub, duration) {
        derivedStateOf { LyricTiming.position(scrub.value?.let { (it * duration).toLong() } ?: clock.value, offset) }
    }
    // Compose the list only when the active line changes. The timed glyph clip reads
    // interpolated position at draw time, independently of the rest of the page.
    val current by remember(lines, lyricTime) { derivedStateOf { lines.indexAt(lyricTime.value) } }
    val scroll = rememberLazyListState(initialFirstVisibleItemIndex = current.coerceAtLeast(0))
    var following by rememberSaveable { mutableStateOf(true) }
    val dragging by scroll.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragging) { if (dragging) following = false }
    LaunchedEffect(current, following, visible, motion, scrubbing) {
        if (visible && following) {
            val target = current.coerceAtLeast(0)
            if (motion && !scrubbing && kotlin.math.abs(scroll.firstVisibleItemIndex - target) <= 5) scroll.animateScrollToItem(target)
            else scroll.scrollToItem(target)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val top = if (maxHeight > 240.dp) maxHeight * .24f else maxHeight * .13f
        LazyColumn(Modifier.fillMaxSize().then(lyricFade).testTag("timed_lyrics"), state = scroll,
            contentPadding = PaddingValues(top = top, bottom = maxHeight * .59f)) {
            itemsIndexed(lines) { index, line ->
                LyricRow(line, active = index == current, past = index < current, motion = visible && motion && !scrubbing,
                    karaoke = state.karaokeEnabled, showRomanization = state.showRomanization,
                    showTranslation = state.showTranslation, lyricTime = lyricTime) {
                    onSeek(LyricTiming.seek(line.timeMs, offset))
                    following = true
                }
            }
        }
        if (!following) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 3.dp, modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = 8.dp)) {
                TextButton(onClick = { following = true }) { Text(stringResource(R.string.return_to_lyric)) }
            }
        }
    }
}

@Composable
private fun LyricRow(
    line: LyricLine, active: Boolean, past: Boolean, motion: Boolean,
    karaoke: Boolean, showRomanization: Boolean, showTranslation: Boolean,
    lyricTime: State<Long>, seek: () -> Unit,
) {
    val focus = animateFloatAsState(if (active) 1f else 0f, tween(if (motion) 330 else 0, easing = ListenEase),
        label = "Lyric focus")
    val anchor = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 0f else 1f
    Column(Modifier.fillMaxWidth().heightIn(min = 56.dp)
        .clip(MaterialTheme.shapes.medium).semantics { selected = active }
        .clickable(onClickLabel = stringResource(R.string.player_lyric_seek), onClick = seek)
        .padding(vertical = 13.dp)
        .graphicsLayer {
            val amount = focus.value
            val muted = if (past) .54f else .65f
            alpha = muted + (1f - muted) * amount
            transformOrigin = TransformOrigin(anchor, .5f)
            // Keep shaping and line breaks constant across focus changes.
            scaleX = .925f + .075f * amount
            scaleY = scaleX
        }) {
        if (active && karaoke && line.words.isNotEmpty()) {
            KaraokeLyricText(line, positionMs = { lyricTime.value })
        } else {
            Text(line.text.ifBlank { "♪" }, style = MaterialTheme.typography.headlineMedium.copy(lineBreak = LineBreak.Heading),
                fontSize = 26.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface)
        }
        if (showRomanization && !line.romanization.isNullOrBlank()) {
            Text(line.romanization.orEmpty(), fontSize = 15.sp, lineHeight = 23.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 5.dp))
        }
        if (showTranslation && !line.translation.isNullOrBlank()) {
            Text(line.translation.orEmpty(), fontSize = 18.sp, lineHeight = 27.sp,
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 4.dp))
        }
    }
}
