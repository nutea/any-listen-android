package io.github.nutea.anylisten.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import io.github.nutea.anylisten.ui.screens.LibraryBottomBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.DisposableEffect
import io.github.nutea.anylisten.core.model.MusicCatalog
import io.github.nutea.anylisten.ui.screens.CatalogIndexContent
import io.github.nutea.anylisten.ui.screens.CatalogDetailContent
import io.github.nutea.anylisten.ui.screens.listPlayback
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.compose.animation.fadeIn
import androidx.compose.ui.platform.LocalView
import io.github.nutea.anylisten.core.data.AppContainer
import io.github.nutea.anylisten.ui.screens.ConnectScreen
import io.github.nutea.anylisten.ui.screens.DownloadsScreen
import io.github.nutea.anylisten.ui.screens.PlaylistScreen
import io.github.nutea.anylisten.ui.screens.PlaylistPositions
import androidx.compose.runtime.remember
import io.github.nutea.anylisten.ui.screens.LibrarySearchScreen
import io.github.nutea.anylisten.ui.screens.LibraryScreen
import io.github.nutea.anylisten.ui.screens.QueueBottomSheet
import io.github.nutea.anylisten.ui.screens.MiniPlayer
import io.github.nutea.anylisten.ui.screens.PlayerScreen
import io.github.nutea.anylisten.ui.screens.SettingsScreen

@Composable
fun AnyListenRoot(
    @Suppress("UNUSED_PARAMETER") container: AppContainer,
    playLast: Boolean = false,
    vm: AppViewModel = viewModel(),
    openPlayerRequest: Int = 0,
) {
    val signedIn by vm.signedIn.collectAsState()
    LaunchedEffect(playLast, signedIn) {
        if (playLast && signedIn) {
            delay(800)
            vm.playLast()
        }
    }
    if (!signedIn) {
        SystemBarAppearance(immersive = false)
        val connect by vm.connect.collectAsState()
        ConnectScreen(connect, vm::updateUrl, vm::updatePassword, vm::testHello, vm::login)
        return
    }
    io.github.nutea.anylisten.ui.screens.LibraryDialogs(vm)
    RequestNotificationPermission()
    val nav = rememberNavController()
    val playlistPositions = remember(nav) { PlaylistPositions() }
    LaunchedEffect(openPlayerRequest) {
        if (openPlayerRequest > 0) nav.navigate("player") { launchSingleTop = true }
    }
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val playerStyle by vm.playerStyle.collectAsState()
    val immersivePlayer = route == "player" && playerStyle.isDarkPlayer
    SystemBarAppearance(immersivePlayer)
    val player = listPlayback(vm)
    val library by vm.library.collectAsState()
    val requestedSheet by vm.playerSheet.collectAsState()
    val catalogState by vm.catalog.collectAsState()
    val inventory by vm.inventory.collectAsState()
    val downloadedKeys = inventory?.verifiedKeys.orEmpty()
    val motion = rememberMotionEnabled()
    val hapticView = LocalView.current
    if (requestedSheet == "queue" && route != "player") {
        QueueBottomSheet(vm.player.collectAsState().value, vm::artworkUrl, vm::playQueueItem, vm::removeQueueItem, vm::consumePlayerSheet, vm::moveQueueItem)
    }
    Box(Modifier.fillMaxSize()) {
        Scaffold(
            contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
            bottomBar = {
                LibraryBarSlot(playerVisible = route == "player") {
                    LibraryBottomBar(route, player.key != null, nav::selectMainTab) {
                        MiniPlayer(vm, {
                            hapticView.confirmHaptic()
                            nav.navigate("player") { launchSingleTop = true }
                        }, {
                            hapticView.tickHaptic()
                            vm.openQueueSheet()
                        })
                    }
                }
            },
        ) { padding ->
            CompositionLocalProvider(LocalLibraryPadding provides padding) {
                LibraryNavHost(nav, Modifier.fillMaxSize()) {
                    libraryPage("library") { entry ->
                        if (!library.loaded) return@libraryPage
                        LibraryScreen(vm, { playlist ->
                            if (nav.acceptsInput(entry)) {
                                vm.openPlaylist(playlist)
                                nav.navigate("playlist/${android.net.Uri.encode(playlist.id)}") { launchSingleTop = true }
                            }
                        }, { if (nav.acceptsInput(entry)) nav.navigate(librarySearchRoute()) { launchSingleTop = true } },
                            onArtists = { if (nav.acceptsInput(entry)) nav.navigate("catalog/artists") },
                            onAlbums = { if (nav.acceptsInput(entry)) nav.navigate("catalog/albums") },
                            onSmartLibrary = { if (nav.acceptsInput(entry)) nav.navigate("smart") })
                    }
                    libraryPage("playlist/{playlistId}") { entry ->
                        // An initial empty Room placeholder is not a deleted playlist.
                        if (!library.loaded) return@libraryPage
                        val id = entry.arguments?.getString("playlistId")
                        LaunchedEffect(id, library.snapshot.playlists, backStack?.id) {
                            if (nav.currentBackStackEntry?.id != entry.id) return@LaunchedEffect
                            val playlist = library.snapshot.playlists.firstOrNull { it.id == id }
                            if (playlist == null) nav.popBackStack()
                            else if (library.selected?.id != id) vm.openPlaylist(playlist)
                        }
                        if (id != null && library.selected?.id == id) {
                            androidx.compose.runtime.key(id) {
                                PlaylistScreen(vm,
                                    { if (nav.acceptsInput(entry)) nav.popBackStack() },
                                    { if (nav.acceptsInput(entry)) nav.navigate(librarySearchRoute(id)) },
                                    { if (nav.acceptsInput(entry)) nav.navigate("player") },
                                    listState = playlistPositions.stateFor(id, library.filtered),
                                    canInteract = { nav.acceptsInput(entry) })
                            }
                        }
                    }
                    listOf("smart", "search", PLAYLIST_SEARCH_ROUTE).forEach { destination ->
                        libraryPage(destination) { entry ->
                            if (!library.loaded) return@libraryPage
                            LibrarySearchScreen(
                                vm,
                                onBack = { if (nav.acceptsInput(entry)) nav.popBackStack() },
                                onOpenPlayer = { if (nav.acceptsInput(entry)) nav.navigate("player") },
                                playlistId = if (destination == PLAYLIST_SEARCH_ROUTE) entry.arguments?.getString("playlistId").orEmpty() else null,
                                focusInput = destination != "smart",
                            )
                        }
                    }
                    libraryPage("catalog/{kind}") { entry ->
                        CatalogIndexContent(catalogState ?: return@libraryPage, entry.arguments?.getString("kind") == "artists", vm::artworkUrl,
                            onBack = { if (nav.acceptsInput(entry)) nav.popBackStack() },
                            onArtist = { if (nav.acceptsInput(entry)) nav.navigate(artistRoute(it)) },
                            onAlbum = { if (nav.acceptsInput(entry)) nav.navigate(albumRoute(it)) })
                    }
                    listOf("artist/{server}/{name}", "album/{server}/{artist}/{name}").forEach { destination ->
                        libraryPage(destination) { entry ->
                            val catalog = catalogState ?: return@libraryPage
                            val server = entry.arguments?.getString("server").orEmpty()
                            val name = entry.arguments?.getString("name").orEmpty()
                            val isArtist = destination.startsWith("artist/")
                            CatalogDetailContent(
                                artist = if (isArtist) catalog.artist(MusicCatalog.ArtistKey(server, name)) else null,
                                album = if (!isArtist) catalog.album(MusicCatalog.AlbumKey(server, entry.arguments?.getString("artist").orEmpty().trim(), name)) else null,
                                artwork = vm::artworkUrl, currentKey = player.key, isPlaying = player.isPlaying,
                                artistPage = isArtist, error = library.error,
                                offline = library.snapshot.offline, downloaded = { it.cacheKey in downloadedKeys }, availableOffline = { it.cacheKey in inventory?.playableKeys.orEmpty() },
                                onBack = { if (nav.acceptsInput(entry)) nav.popBackStack() },
                                onArtist = { if (nav.acceptsInput(entry)) nav.navigate(artistRoute(it)) { launchSingleTop = true } },
                                onAlbum = { if (nav.acceptsInput(entry)) nav.navigate(albumRoute(it)) { launchSingleTop = true } },
                                onPlay = { tracks, start -> if (nav.acceptsInput(entry)) vm.play(tracks, start) },
                                onDownload = { tracks -> if (nav.acceptsInput(entry)) vm.requestDownload(tracks) },
                            )
                        }
                    }
                    libraryPage("downloads") { DownloadsScreen(vm) { nav.navigate("player") } }
                    libraryPage("settings") { SettingsScreen(vm) }
                    composable(
                        "player",
                        enterTransition = { playerEnter(motion) },
                        exitTransition = { playerExit(motion) },
                        popEnterTransition = { if (motion) fadeIn() else androidx.compose.animation.EnterTransition.None },
                        popExitTransition = { playerExit(motion) },
                    ) { entry ->
                        Surface(Modifier.fillMaxSize()) {
                            PlayerScreen(vm, onBack = { nav.popBackStack() },
                                onArtist = { track -> if (nav.acceptsInput(entry)) MusicCatalog.artistKey(track)?.let { nav.navigate(artistRoute(it)) } },
                                onAlbum = { track -> if (nav.acceptsInput(entry)) MusicCatalog.albumKey(track)?.let { nav.navigate(albumRoute(it)) } })
                        }
                    }
                }
            }
        }
        OperationNotice(library.status, vm::acknowledgeStatus, Modifier.align(androidx.compose.ui.Alignment.TopCenter))
    }
}

@Composable
private fun SystemBarAppearance(immersive: Boolean) {
    val dark = io.github.nutea.anylisten.ui.theme.LocalDarkTheme.current
    val view = LocalView.current
    DisposableEffect(immersive, dark, view) {
        val window = (view.context as? android.app.Activity)?.window
        val controller = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        controller?.isAppearanceLightStatusBars = !dark && !immersive
        controller?.isAppearanceLightNavigationBars = !dark && !immersive
        onDispose {
            controller?.isAppearanceLightStatusBars = !dark
            controller?.isAppearanceLightNavigationBars = !dark
        }
    }
}

@Composable
private fun RequestNotificationPermission() {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
