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
import androidx.compose.ui.layout.layout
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

// Removing the bar during the player's slide enlarges the outgoing list. At the
// bottom that clamps the saved scroll offset before Navigation can save it.
// Measure its real size (including insets), but don't draw or hit-test it under
// the player or IME. imePadding consumes only the remaining keyboard height.
@Composable
internal fun LibraryBarSlot(playerVisible: Boolean, content: @Composable () -> Unit) {
    val ime = WindowInsets.ime
    Box(Modifier.layout { measurable, constraints ->
        val bar = measurable.measure(constraints)
        val visible = !playerVisible && ime.getBottom(this) == 0
        layout(bar.width, bar.height) {
            if (visible) bar.placeRelative(0, 0)
        }
    }) { content() }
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
    navigate(target) {
        popUpTo(graph.findStartDestination().id) { saveState = target != "library" }
        launchSingleTop = true
        restoreState = target != "library"
    }
}
