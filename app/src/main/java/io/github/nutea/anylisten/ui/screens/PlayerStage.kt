package io.github.nutea.anylisten.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.nutea.anylisten.R
import io.github.nutea.anylisten.core.model.*
import io.github.nutea.anylisten.ui.ListenEase
import io.github.nutea.anylisten.ui.PlayerUiState
import io.github.nutea.anylisten.ui.rememberMotionEnabled
import io.github.nutea.anylisten.ui.tickHaptic

@Composable
internal fun PlayerStage(
    state: PlayerUiState, image: Any?, style: PlayerStyle, palette: PlayerPalette,
    artworkFailed: Boolean, wide: Boolean, pager: PagerState, showPage: (Int) -> Unit,
    favorite: Boolean, offline: Boolean, downloaded: Boolean, source: String?,
    actions: PlayerActions, unobscured: Boolean, openSheet: (String) -> Unit,
) {
    val track = state.track
    val motion = rememberMotionEnabled()
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        val narrowSplit = wide && maxWidth < 580.dp
        val compact = maxHeight < 690.dp
        val short = wide && maxHeight < 310.dp
        val margin = when {
            narrowSplit -> 8.dp
            maxWidth < 360.dp || wide -> 16.dp
            else -> 20.dp
        }
        val inset = if (wide) 0.dp else margin
        // In a very short split window, retain a usable lyric viewport and scroll to controls.
        val minHeight = if (LocalDensity.current.fontScale > 1.4f) 550.dp else 460.dp
        val scrollable = !wide && maxHeight < minHeight
        val single = if (scrollable) {
            Modifier.verticalScroll(rememberScrollState()).height(minHeight)
        } else Modifier.fillMaxHeight()
        Column(Modifier.widthIn(max = if (wide) 1080.dp else 540.dp).fillMaxWidth().then(single)
            .padding(horizontal = if (wide) margin else 0.dp, vertical = if (compact) 0.dp else 8.dp)) {
            Box(Modifier.padding(horizontal = inset)) {
                PlayerHeader(pager, actions.back, showPage, track != null) { openSheet("details") }
            }
            if (track == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyContent(Icons.Rounded.MusicNote, stringResource(R.string.player_empty), stringResource(R.string.player_empty_detail))
                }
                return@Column
            }

            val scrub = remember(track.cacheKey) { mutableStateOf<Float?>(null) }
            // Apply margins inside the pager. Otherwise it cuts off the cover's shadow on either side.
            val pages = @Composable { modifier: Modifier ->
                HorizontalPager(state = pager, modifier = modifier.testTag("player_pages"),
                    verticalAlignment = Alignment.Top) { page ->
                    if (page == 0) {
                        Column(Modifier.fillMaxSize().testTag("cover_page").padding(horizontal = inset)) {
                            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                when {
                                    style.hasWave -> {
                                        var inView by remember(scrollable) { mutableStateOf(!scrollable) }
                                        val bounds = if (scrollable) Modifier.onGloballyPositioned {
                                            inView = !it.boundsInWindow().isEmpty
                                        } else Modifier
                                        AudioWaveArtwork(image, style, palette,
                                            active = unobscured && inView && motion && state.isPlaying &&
                                                !state.isBuffering && pager.currentPage == 0,
                                            modifier = bounds.size(minOf(maxWidth, maxHeight, 480.dp)), trackKey = track.cacheKey)
                                    }
                                    style == PlayerStyle.CLASSIC -> ClassicCover(image, state.isPlaying || state.playWhenReady,
                                        Modifier.size(minOf(maxWidth * .966f, maxHeight * .92f, 420.dp)))
                                    image == null || artworkFailed -> Icon(Icons.Rounded.MusicNote, null,
                                        Modifier.size(96.dp).testTag("immersive_artwork_placeholder"),
                                        tint = Color.White.copy(alpha = .25f))
                                }
                            }
                            LyricPreview(state, scrub, motion && unobscured) { showPage(1) }
                            if (!wide) {
                                if (!compact) Spacer(Modifier.height(14.dp))
                                TrackInfo(track, state.availableOffline, favorite, offline, actions,
                                    compact = compact, fallback = source)
                                if (!compact) Spacer(Modifier.height(6.dp))
                            }
                        }
                    } else {
                        Column(Modifier.fillMaxSize().testTag("lyrics_page").padding(horizontal = inset)) {
                            if (!wide) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    ArtworkImage(image, Modifier.size(48.dp), radius = 10.dp)
                                    Spacer(Modifier.width(12.dp))
                                    TrackInfo(track, state.availableOffline, favorite, offline, actions,
                                        compact = true, fallback = source)
                                }
                            }
                            key(track.cacheKey) { LyricsPane(state, actions.seek, scrub, motion, unobscured && pager.currentPage == 1) }
                        }
                    }
                }
            }
            if (wide) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(if (narrowSplit) 16.dp else 32.dp)) {
                    pages(Modifier.weight(1f).fillMaxHeight())
                    Column(Modifier.weight(if (narrowSplit) 1.2f else 1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.Center) {
                        TrackInfo(track, state.availableOffline, favorite, offline, actions, compact = compact, fallback = source)
                        PlayerTransport(state, downloaded, actions, scrub, compact, short, openSheet)
                    }
                }
            } else {
                pages(Modifier.weight(1f).fillMaxWidth())
                Box(Modifier.padding(horizontal = inset)) {
                    PlayerTransport(state, downloaded, actions, scrub, compact, short, openSheet)
                }
            }
        }
    }
}

@Composable
private fun PlayerHeader(
    pager: PagerState, back: () -> Unit, showPage: (Int) -> Unit, hasTrack: Boolean, more: () -> Unit,
) {
    val view = LocalView.current
    val accent = MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = back, modifier = Modifier.offset(x = (-8).dp)) {
            Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.back_to_library), Modifier.size(30.dp))
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Row(Modifier.widthIn(max = 160.dp).fillMaxWidth().selectableGroup().drawBehind {
                val page = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                val position = if (layoutDirection == LayoutDirection.Ltr) page else 1f - page
                val centerX = size.width * (.25f + .5f * position)
                val half = 8.dp.toPx() * (1f + 2f * page * (1f - page))
                val y = size.height - 5.dp.toPx()
                drawLine(accent, Offset(centerX - half, y), Offset(centerX + half, y),
                    strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
            }) {
                listOf(R.string.cover_tab, R.string.open_lyrics).forEachIndexed { index, label ->
                    val selected = pager.currentPage == index
                    Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium).selectable(selected, role = Role.Tab, onClick = {
                        if (!selected) view.tickHaptic()
                        showPage(index)
                    }).padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                        Text(stringResource(label), style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.graphicsLayer {
                                val distance = kotlin.math.abs(pager.currentPage + pager.currentPageOffsetFraction - index)
                                alpha = 1f - .38f * distance.coerceIn(0f, 1f)
                            })
                    }
                }
            }
        }
        if (hasTrack) IconButton(onClick = more, modifier = Modifier.offset(x = 8.dp).testTag("player_more")) {
            Icon(Icons.Rounded.MoreHoriz, stringResource(R.string.player_details), Modifier.size(26.dp))
        } else Spacer(Modifier.size(48.dp))
    }
}

@Composable
private fun ClassicCover(image: Any?, playing: Boolean, modifier: Modifier) {
    val motion = rememberMotionEnabled()
    val lift = animateFloatAsState(if (playing || !motion) 1f else 0f,
        tween(if (motion) 450 else 0, easing = ListenEase), label = "Album lift")
    val shape = RoundedCornerShape(18.dp)
    Box(modifier.graphicsLayer {
        val amount = lift.value
        scaleX = .935f + amount * .065f
        scaleY = scaleX
        shadowElevation = (6 + 13 * amount).dp.toPx()
        this.shape = shape
    }.clip(shape)) {
        // Some sources include a thin white scan border. Crop only the outermost 1%.
        ArtworkImage(image, Modifier.fillMaxSize().graphicsLayer { scaleX = 1.02f; scaleY = 1.02f }, radius = 0.dp)
    }
}

@Composable
private fun TrackInfo(
    track: Track, availableOffline: Boolean, favorite: Boolean, offline: Boolean, actions: PlayerActions,
    compact: Boolean, fallback: String?,
) {
    val hasArtist = track.artist.isNotBlank()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(track.title, style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold, maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis)
            if (hasArtist || !fallback.isNullOrBlank() || availableOffline) {
                val action = if (hasArtist) Modifier.testTag("player_artist").clickable(role = Role.Button, onClick = actions.artist)
                    else Modifier
                Row(action.heightIn(min = if (compact) 34.dp else 40.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (hasArtist || !fallback.isNullOrBlank()) {
                        Text(if (hasArtist) track.artist else fallback.orEmpty(),
                            modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyLarge,
                            color = if (hasArtist) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (hasArtist) Icon(Icons.Rounded.ChevronRight, null,
                        Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    if (availableOffline) Icon(Icons.Rounded.OfflinePin, stringResource(R.string.track_available_offline),
                        Modifier.padding(start = 6.dp).size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        PlayerFavorite(favorite, offline, actions.favorite)
    }
}

@Composable
private fun LyricPreview(state: PlayerUiState, scrub: State<Float?>, motion: Boolean, open: () -> Unit) {
    val lines = state.lyrics?.displayLines(state.karaokeEnabled).orEmpty()
    val position = scrub.value?.let { (it * state.durationMs).toLong() } ?: state.positionMs
    val current = lines.indexAt(LyricTiming.position(position, state.lyricOffsetMs))
    val preview = lines.getOrNull(current)?.text?.takeIf { it.isNotBlank() }
        ?: lines.firstOrNull { it.text.isNotBlank() }?.text
        ?: state.lyrics?.raw?.lineSequence()?.firstOrNull { it.isNotBlank() && !it.startsWith("[") }
        ?: stringResource(R.string.lyrics_empty)
    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("cover_lyric_preview").clickable(onClick = open),
        contentAlignment = Alignment.Center) {
        AnimatedContent(targetState = preview, label = "Current lyric", transitionSpec = {
            if (motion && scrub.value == null) (fadeIn(tween(190, 45)) + slideInVertically(tween(240, easing = ListenEase)) { it / 3 })
                .togetherWith(fadeOut(tween(115)) + slideOutVertically(tween(145)) { -it / 3 })
            else EnterTransition.None togetherWith ExitTransition.None
        }) { text ->
            Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
