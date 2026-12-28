package io.github.nutea.anylisten.ui

import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.clipToBounds
import androidx.navigation.compose.composable
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost

private val PageEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

const val PLAYLIST_SEARCH_ROUTE = "search/playlist/{playlistId}"
fun librarySearchRoute(playlistId: String? = null): String =
    if (playlistId == null) "search" else "search/playlist/${android.net.Uri.encode(playlistId)}"
fun isLibrarySearchRoute(route: String?): Boolean = route == "search" || route == "smart" || route?.startsWith("search/playlist/") == true

/** Paired opaque pages move edge-to-edge, without fading text through each other. */
@Composable
fun LibraryNavHost(nav: NavHostController, modifier: Modifier = Modifier,
    motion: Boolean = rememberMotionEnabled(), builder: NavGraphBuilder.() -> Unit) {
    fun detail(route: String?) = isLibrarySearchRoute(route) || route?.startsWith("playlist/") == true || isCatalogRoute(route)
    NavHost(navController = nav, startDestination = "library", modifier = modifier.clipToBounds(),
        enterTransition = {
            if (motion && detail(targetState.destination.route) && initialState.destination.route != "player")
                slideInHorizontally(tween(320, easing = PageEasing)) { it } else EnterTransition.None
        },
        exitTransition = {
            if (motion && detail(targetState.destination.route) && initialState.destination.route != "player")
                slideOutHorizontally(tween(320, easing = PageEasing)) { -it } else ExitTransition.None
        },
        popEnterTransition = {
            if (motion && detail(initialState.destination.route))
                slideInHorizontally(tween(320, easing = PageEasing)) { -it } else EnterTransition.None
        },
        popExitTransition = {
            if (motion && detail(initialState.destination.route))
                slideOutHorizontally(tween(320, easing = PageEasing)) { it } else ExitTransition.None
        }, builder = builder)
}

// The player owns its safe area. Other destinations keep their page insets while it slides over them.
internal val LocalLibraryPadding = compositionLocalOf<PaddingValues> { PaddingValues(0.dp) }

// Removing the bar enlarges the outgoing list and clamps its last scroll
// offset before Navigation saves it. Reserve the measured height (with insets)
// without keeping a second player subscribed while the bar is hidden.
@Composable
internal fun LibraryBarSlot(playerVisible: Boolean, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val height = remember { mutableIntStateOf(0) }
    if (!playerVisible && WindowInsets.ime.getBottom(density) == 0) {
        Box(Modifier.onSizeChanged { height.intValue = it.height }) { content() }
    } else if (height.intValue > 0) {
        Spacer(Modifier.fillMaxWidth().height(with(density) { height.intValue.toDp() }))
    }
}

fun NavGraphBuilder.libraryPage(route: String, content: @Composable (NavBackStackEntry) -> Unit) {
    composable(route) { entry ->
        val padding = LocalLibraryPadding.current
        Surface(Modifier.fillMaxSize().graphicsLayer()) {
            Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) { content(entry) }
        }
    }
}

fun NavHostController.acceptsInput(entry: NavBackStackEntry): Boolean =
    currentBackStackEntry?.id == entry.id && entry.lifecycle.currentState == Lifecycle.State.RESUMED

/** Library always means its overview, never a restored child playlist. */
fun NavHostController.selectMainTab(target: String) {
    if (currentDestination?.route == target) return
    val leaving = currentDestination?.route
    navigate(target) {
        popUpTo(graph.findStartDestination().id) { saveState = leaving == "downloads" || leaving == "settings" }
        launchSingleTop = true
        restoreState = target != "library"
    }
}
