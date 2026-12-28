package io.github.nutea.anylisten.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nutea.anylisten.R
import io.github.nutea.anylisten.ui.*

@Composable
fun MiniPlayer(vm: AppViewModel, onOpenPlayer: () -> Unit, onOpenQueue: () -> Unit = onOpenPlayer) {
    val state by vm.player.collectAsState()
    MiniPlayerContent(state, vm.artworkUrl(state.track), onOpenPlayer, vm::togglePlayPause, vm::skipNext, onOpenQueue)
}

@Composable
fun MiniPlayerContent(
    state: PlayerUiState, artwork: String?, onOpen: () -> Unit, onToggle: () -> Unit, onNext: () -> Unit,
    onQueue: () -> Unit = {},
) {
    val track = state.track ?: return
    val source = remember { MutableInteractionSource() }
    val colors = MaterialTheme.colorScheme
    val motion = rememberMotionEnabled()
    val raised by animateFloatAsState(if (state.isPlaying) 1f else .94f,
        tween(if (motion) 260 else 0, easing = ListenEase), label = "mini cover")
    val view = LocalView.current
    val progress = if (state.durationMs > 0) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
    Surface(onClick = onOpen, interactionSource = source, color = colors.surfaceContainer,
        contentColor = colors.onSurface, shape = RoundedCornerShape(19.dp), shadowElevation = 4.dp,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth().pressFeedback(source, .985f)) {
        Column {
            Row(Modifier.padding(start = 9.dp, end = 5.dp, top = 6.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Artwork(artwork, Modifier.size(44.dp).graphicsLayer { scaleX = raised; scaleY = raised },
                    seed = track.cacheKey, radius = 11.dp)
                TrackHeading(track.title, track.artist, Modifier.weight(1f).padding(start = 11.dp, end = 4.dp))
                IconButton(onClick = { view.tickHaptic(); onToggle() }) { PlaybackToggleGlyph(state) }
                IconButton(onClick = { view.tickHaptic(); onNext() }) {
                    Icon(Icons.Rounded.SkipNext, stringResource(R.string.cd_next), Modifier.size(25.dp))
                }
                IconButton(onClick = onQueue) {
                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.open_queue))
                }
            }
            // Keep the track away from the clipped corners, including at 0% and 100%.
            LinearProgressIndicator(progress = { progress }, color = colors.primary,
                modifier = Modifier.padding(horizontal = 17.dp).fillMaxWidth().height(2.dp),
                trackColor = colors.surfaceVariant, gapSize = 0.dp, drawStopIndicator = {})
        }
    }
}

private enum class MainTab(val route: String, val label: Int, val icon: ImageVector, val active: ImageVector) {
    Library("library", R.string.nav_library, Icons.Outlined.LibraryMusic, Icons.Rounded.LibraryMusic),
    Local("downloads", R.string.nav_downloads, Icons.Outlined.Folder, Icons.Rounded.Folder),
    Settings("settings", R.string.nav_settings, Icons.Outlined.Settings, Icons.Rounded.Settings),
}

/** Keep the active track, queue and three tabs reachable without covering short lists. */
@Composable
internal fun LibraryBottomBar(
    route: String?, hasTrack: Boolean, onSelect: (String) -> Unit, mini: @Composable () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        BoxWithConstraints(Modifier.navigationBarsPadding()
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))) {
            if (hasTrack && maxWidth >= 480.dp && maxHeight < 490.dp) {
                val tabsWidth = (maxWidth * .35f).coerceIn(174.dp, 300.dp)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { mini() }
                    Box(Modifier.width(tabsWidth)) {
                        ListenTabs(route, compact = true, onSelect = onSelect)
                    }
                }
            } else {
                Column {
                    if (hasTrack) mini()
                    ListenTabs(route, onSelect = onSelect)
                }
            }
        }
    }
}

@Composable
internal fun ListenTabs(route: String?, compact: Boolean = false, onSelect: (String) -> Unit) {
    val view = LocalView.current
    val colors = MaterialTheme.colorScheme
    val motion = rememberMotionEnabled()
    val current = MainTab.entries.firstOrNull { route == it.route } ?: MainTab.Library
    Row(Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        MainTab.entries.forEach { tab ->
            val active = current == tab
            val source = remember { MutableInteractionSource() }
            val scale by animateFloatAsState(if (active) 1f else .93f,
                tween(if (motion) 220 else 0, easing = ListenEase), label = "tab")
            val tint = if (active) colors.primary else colors.onSurfaceVariant
            Column(Modifier.weight(1f).heightIn(min = 56.dp)
                .selectable(active, interactionSource = source, indication = null, role = Role.Tab) {
                    if (route != tab.route) { view.tickHaptic(); onSelect(tab.route) }
                }
                .pressFeedback(source, .9f).padding(top = 5.dp, bottom = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                val label = stringResource(tab.label)
                Icon(if (active) tab.active else tab.icon, if (compact) label else null,
                    Modifier.size(25.dp).graphicsLayer { scaleX = scale; scaleY = scale }, tint)
                if (!compact) Text(label, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.labelSmall,
                    fontSize = 11.sp, color = tint)
            }
        }
    }
}
