package io.github.nutea.anylisten

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.navigation.NavHostController
import androidx.navigation.compose.*
import io.github.nutea.anylisten.ui.*
import io.github.nutea.anylisten.ui.screens.LibraryContent
import io.github.nutea.anylisten.ui.screens.DownloadsContent
import io.github.nutea.anylisten.ui.screens.PlaylistPositions
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.unit.dp
import io.github.nutea.anylisten.core.model.*
import io.github.nutea.anylisten.ui.screens.LibrarySearchContent
import io.github.nutea.anylisten.ui.theme.AnyListenTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ListContinuityTest {
    @get:Rule val compose = createComposeRule()
    private val songs = List(112) { i -> Track(TrackIdentity("fixture", "$i"), "Song $i", "Artist", "Album $i", 100000) }
    private val playlist = Playlist("default", "List", "default", songs.size)
    private val snapshot = LibrarySnapshot(listOf(playlist), mapOf(playlist.id to songs), 1, false)
    private val library = mutableStateOf(snapshot)
    private val downloads = mutableStateOf(songs.map { it.cacheKey }.toSet())
    private var queue = emptyList<Track>()

    private fun search(downloaded: Boolean = false, scoped: Boolean = false) {
        compose.setContent { AnyListenTheme {
            Box(Modifier.fillMaxWidth().height(650.dp)) {
                LibrarySearchContent(library.value, null, { null }, { false }, { true }, {},
                    { tracks, _ -> queue = tracks }, playlistId = if (scoped) playlist.id else null,
                    downloadedKeys = downloads.value) { _, _ -> }
            }
        } }
        if (downloaded) compose.onNodeWithTag("search_downloaded").performClick()
        else compose.onNodeWithTag("library_search_input").performTextInput("song")
        awaitVisible(songs.first().title)
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(45)
    }

    private fun awaitVisible(text: String) {
        compose.waitUntil(5000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun top(title: String = songs[46].title) =
        compose.onNodeWithText(title).assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top

    @Test fun connectionAndTimestampUpdatesKeepScrolledResults() {
        search(scoped = true)
        val y = top()
        compose.runOnIdle { library.value = snapshot.copy(refreshedAtEpochMs = 2, offline = true) }
        compose.waitForIdle()
        assertEquals(y, top(), 1f)
    }

    @Test fun songEditsAndInsertedRowsKeepVisibleSongWithUpdatedQueue() {
        search()
        val y = top()
        val updated = songs[46].copy(title = "Song renamed")
        val tracks = listOf(songs.last()) + songs.dropLast(1).map { if (it == songs[46]) updated else it }
        compose.runOnIdle { library.value = snapshot.copy(tracksByPlaylist = mapOf(playlist.id to tracks)) }
        awaitVisible(updated.title)
        assertEquals(y, top(updated.title), 1f)
        compose.onNodeWithText(updated.title).performClick()
        compose.runOnIdle { assertEquals(tracks, queue) }
    }

    @Test fun backgroundDownloadChangesKeepPositionAndReplaceTheQueue() {
        search(downloaded = true)
        val y = top()
        compose.runOnIdle { downloads.value = downloads.value - songs.first().cacheKey - songs[47].cacheKey }
        compose.waitUntil(5000) { compose.onAllNodesWithText(songs[47].title).fetchSemanticsNodes().isEmpty() }
        assertEquals(y, top(), 1f)
        compose.onNodeWithText(songs[46].title).performClick()
        compose.runOnIdle { assertEquals(songs.filter { it.cacheKey in downloads.value }, queue) }
    }

    private lateinit var nav: NavHostController

    private fun showPlaylist() {
        compose.setContent { AnyListenTheme {
            nav = rememberNavController()
            val entry by nav.currentBackStackEntryAsState()
            androidx.compose.material3.Scaffold(bottomBar = {
                LibraryBarSlot(entry?.destination?.route == "player") { Spacer(Modifier.height(130.dp)) }
            }) { padding ->
                CompositionLocalProvider(LocalLibraryPadding provides padding) {
                    LibraryNavHost(nav) {
                        libraryPage("library") {
                            LibraryContent(LibraryUiState(snapshot, selected = playlist, filtered = songs),
                                null, { null }, { false }, {}, {}, {}, {}) { _, _ -> }
                        }
                        libraryPage("settings") { Spacer(Modifier.fillMaxSize()) }
                        composable("player", enterTransition = { playerEnter(true) }, popExitTransition = { playerExit(true) }) {
                            Spacer(Modifier.fillMaxSize())
                        }
                    }
                }
            }
        } }
        compose.onNodeWithTag("song_list").performScrollToIndex(songs.lastIndex + 2)
    }

    @Test fun playerRoundTripDoesNotNudgeTheEndOfThePlaylist() {
        showPlaylist()
        val y = top(songs.last().title)
        repeat(2) {
            compose.runOnIdle { nav.navigate("player") }
            compose.onNodeWithTag("song_list").assertDoesNotExist()
            compose.runOnIdle { nav.popBackStack() }
            assertEquals(y, top(songs.last().title), 1f)
        }
    }

    @Test fun returningFromSettingsKeepsMusicTabAtTheSamePosition() {
        showPlaylist()
        val y = top(songs.last().title)
        compose.runOnIdle { nav.selectMainTab("settings") }
        compose.onNodeWithTag("song_list").assertDoesNotExist()
        compose.runOnIdle { nav.selectMainTab("library") }
        assertEquals(y, top(songs.last().title), 1f)
    }

    @Test fun reopenedPlaylistsHaveIndependentAnchorsEvenAfterInsertion() {
        val open = mutableStateOf<String?>("a")
        val rows = mutableStateOf(songs)
        compose.setContent { AnyListenTheme {
            val positions = remember { PlaylistPositions() }
            open.value?.let { id ->
                LibraryContent(LibraryUiState(snapshot, selected = playlist.copy(id = id), filtered = rows.value),
                    null, { null }, { false }, {}, {}, {}, {},
                    listState = positions.stateFor(id, rows.value)) { _, _ -> }
            }
        } }
        val list = compose.onNodeWithTag("song_list")
        list.performScrollToIndex(46)
        list.performTouchInput { swipeUp(startY = 400f, endY = 338f, durationMillis = 700) }
        val y = top()
        compose.runOnIdle { open.value = null }
        list.assertDoesNotExist()
        compose.runOnIdle { open.value = "b" }
        compose.onNodeWithText(songs.first().title).assertIsDisplayed()
        list.performScrollToIndex(72)
        compose.runOnIdle { open.value = null }
        list.assertDoesNotExist()
        compose.runOnIdle {
            rows.value = listOf(songs.last()) + songs.dropLast(1)
            open.value = "a"
        }
        assertEquals(y, top(), 1f)
    }

    private fun localSongs() = songs.map { LocalAssetItem(it.cacheKey, it.title, it.artist, it.album, it, LocalOrigin.DOWNLOAD,
        AssetCompleteness(true, SidecarState.READY, SidecarState.READY)) }

    @Test fun localTabsAndDownloadCompletionKeepSeparateScrollPositions() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val assets = localSongs()
        val downloaded = mutableStateOf(assets)
        val cached = assets.map { it.copy(origin = LocalOrigin.CACHE) }
        compose.setContent { AnyListenTheme {
            DownloadsContent(downloaded.value, cached, emptyList(), StorageSummary(0, 0, 0),
                onPlay = {}, onDeleteDownload = {}, onDeleteCache = {}, onRetry = {}, onCancel = {})
        } }
        val list = compose.onNodeWithTag("local_inventory")
        list.performScrollToIndex(46)
        val y = top()
        compose.onNodeWithText(context.getString(R.string.cached_tab, cached.size)).performClick()
        compose.onNodeWithText(songs.first().title).assertIsDisplayed()
        list.performScrollToIndex(71)
        val other = top(songs[72].title)
        compose.onNodeWithText(context.getString(R.string.downloaded_tab, assets.size)).performClick()
        assertEquals(y, top(), 1f)
        compose.runOnIdle { downloaded.value = listOf(assets.last()) + assets.dropLast(1) }
        assertEquals(y, top(), 1f)
        compose.onNodeWithText(context.getString(R.string.cached_tab, cached.size)).performClick()
        assertEquals(other, top(songs[72].title), 1f)
    }

    @Test fun visibleResultSurvivesCoverAndPlayingStateChanges() {
        val current = mutableStateOf<Track?>(null)
        compose.setContent { AnyListenTheme {
            LibrarySearchContent(library.value, current.value?.cacheKey, { null }, { false }, { true }, {},
                { tracks, _ -> queue = tracks }, isPlaying = current.value != null) { _, _ -> }
        } }
        compose.onNodeWithTag("library_search_input").performTextInput("song")
        awaitVisible(songs.first().title)
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(45)
        val y = top()
        val refreshed = songs.map { it.copy(coverUrl = "file:///art/" + it.title) }
        compose.runOnIdle {
            library.value = snapshot.copy(tracksByPlaylist = mapOf(playlist.id to refreshed))
            current.value = songs[46]
        }
        compose.waitUntil(5000) { compose.onAllNodes(hasText(songs[46].title) and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(y, top(), 1f)
        compose.onNodeWithText(songs[46].title).performClick()
        compose.runOnIdle { assertEquals(refreshed, queue) }
    }

    @Test fun pendingDownloadScanDoesNotActLikeAnEmptyInventoryOnRestore() {
        val tester = StateRestorationTester(compose)
        val scanning = mutableStateOf(false)
        tester.setContent { AnyListenTheme {
            LibrarySearchContent(snapshot, null, { null }, { false }, { true }, {}, { tracks, _ -> queue = tracks },
                downloadedKeys = if (scanning.value) null else downloads.value) { _, _ -> }
        } }
        compose.onNodeWithTag("search_downloaded").performClick()
        awaitVisible(songs.first().title)
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(45)
        val y = top()
        compose.runOnIdle { scanning.value = true }
        tester.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        compose.runOnIdle { scanning.value = false }
        compose.waitUntil(5000) { compose.onAllNodes(hasText(songs[46].title) and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(y, top(), 1f)
    }

    @Test fun musicTabRoundTripKeepsActiveLocalTabAndScroll() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val cached = localSongs().map { it.copy(origin = LocalOrigin.CACHE) }
        compose.setContent { AnyListenTheme {
            nav = rememberNavController()
            LibraryNavHost(nav, motion = false) {
                libraryPage("library") { Spacer(Modifier.fillMaxSize()) }
                libraryPage("downloads") {
                    DownloadsContent(emptyList(), cached, emptyList(), StorageSummary(0, 0, 0),
                        onPlay = {}, onDeleteDownload = {}, onDeleteCache = {}, onRetry = {}, onCancel = {})
                }
            }
        } }
        compose.runOnIdle { nav.selectMainTab("downloads") }
        compose.onNodeWithText(context.getString(R.string.cached_tab, cached.size)).performClick()
        compose.onNodeWithTag("local_inventory").performScrollToIndex(46)
        val y = top()
        compose.runOnIdle { nav.selectMainTab("library") }
        compose.onNodeWithTag("local_inventory").assertDoesNotExist()
        compose.runOnIdle { nav.selectMainTab("downloads") }
        assertEquals(y, top(), 1f)
    }

    @Test fun offlineResultsPreserveCurrentSongAndExcludeMissingFilesFromPlayback() {
        val available = setOf(songs[0], songs[3])
        var opened = false
        compose.setContent { AnyListenTheme {
            LibrarySearchContent(snapshot.copy(offline = true), songs[1].cacheKey, { null }, { false },
                { it in available }, {}, { tracks, track ->
                    if (track == songs[1]) opened = true else queue = tracks
                }) { _, _ -> }
        } }
        compose.onNodeWithTag("library_search_input").performTextInput("song")
        awaitVisible(songs[0].title)
        compose.onNodeWithText(songs[2].title).assertIsNotEnabled()
        compose.onNodeWithText(songs[1].title).performClick()
        compose.runOnIdle { assertTrue(opened); assertTrue(queue.isEmpty()) }
        compose.onNodeWithText(songs[0].title).performClick()
        compose.runOnIdle { assertEquals(available.toList(), queue) }
    }
}
