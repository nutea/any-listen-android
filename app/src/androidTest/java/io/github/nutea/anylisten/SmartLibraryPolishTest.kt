package io.github.nutea.anylisten

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import io.github.nutea.anylisten.core.model.*
import io.github.nutea.anylisten.ui.LibraryUiState
import io.github.nutea.anylisten.ui.PlayerUiState
import io.github.nutea.anylisten.ui.screens.CatalogIndexContent
import io.github.nutea.anylisten.ui.screens.LibraryBottomBar
import io.github.nutea.anylisten.ui.screens.MiniPlayerContent
import io.github.nutea.anylisten.ui.screens.LibraryOverviewContent
import io.github.nutea.anylisten.ui.screens.LibrarySearchContent
import io.github.nutea.anylisten.ui.theme.AnyListenTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class SmartLibraryPolishTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val songs = List(66) { i -> Track(TrackIdentity("preview", "id$i"), "Track $i", "Artist", "Album $i", 200000) }
    private val list = Playlist("default", "List", "default", songs.size)
    private val snapshot = LibrarySnapshot(listOf(list), mapOf(list.id to songs), 0, false)
    private val stats = listOf(ListeningStat(songs.first().cacheKey, 90000, 4, System.currentTimeMillis()))

    @Composable
    private fun Screen(focus: Boolean = false, play: (List<Track>, Track) -> Unit = { _, _ -> }) {
        AnyListenTheme {
            Surface(Modifier.fillMaxSize()) {
                LibrarySearchContent(snapshot, null, { null }, { false }, { true }, {}, play,
                    stats = stats, focusInput = focus) { _, _ -> }
            }
        }
    }

    private fun awaitText(value: String) {
        compose.waitUntil(5000) { compose.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun overviewDistinguishesTypingFromBrowsing() {
        var typed = 0
        var browsed = 0
        compose.setContent { AnyListenTheme {
            LibraryOverviewContent(LibraryUiState(snapshot = snapshot), { null }, {}, { typed++ },
                onSmartLibrary = { browsed++ })
        } }
        compose.onNodeWithTag("smart_library_entry").performClick()
        compose.runOnIdle { assertEquals(1, browsed); assertEquals(0, typed) }
        compose.onNodeWithContentDescription(context.getString(R.string.show_search)).performClick()
        compose.runOnIdle { assertEquals(1, typed); assertEquals(1, browsed) }
    }

    @Test fun historyAndGuideRemainReachableOnSmallScreens() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.3f)) {
                Box(Modifier.width(320.dp).height(535.dp)) { Screen() }
            }
        }
        compose.onNodeWithTag("library_search_input").assertIsNotFocused()
        compose.onNodeWithTag("listening_card").performClick()
        compose.onNodeWithText(context.getString(R.string.smart_rediscover_hint)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.close_panel)).performClick()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(context.getString(R.string.library_search_start)))
        compose.onNodeWithText(context.getString(R.string.library_search_start)).performClick()
        compose.onNodeWithTag("library_search_input").assertIsFocused()
    }

    @Test fun discoverRefreshKeepsOnlyTheVisibleBatchInQueue() {
        var queue = emptyList<Track>()
        compose.setContent { Screen { batch, _ -> queue = batch } }
        compose.onNodeWithTag("smart_RANDOM").performClick()
        fun playFirst(seed: Int) {
            val expected = SmartTracks.select(songs, stats, SmartLibrary.RANDOM, 0L, seed)
            awaitText(expected.first().title)
            compose.onNodeWithText(expected.first().title).performClick()
            compose.runOnIdle { assertEquals(30, queue.size); assertEquals(expected, queue) }
        }
        playFirst(1)
        compose.onNodeWithTag("smart_shuffle_again").performClick()
        playFirst(2)
        compose.onNodeWithTag("smart_REDISCOVER").performClick()
        awaitText(context.getString(R.string.smart_empty_rediscover))
        compose.onNodeWithTag("smart_ALL").performClick()
        compose.onNodeWithTag("listening_card").assertIsDisplayed()
    }

    @Test fun restoredSearchKeepsPositionAndFiltersCanAlwaysBeReached() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { Screen(focus = true) }
        compose.onNodeWithTag("library_search_input").assertIsFocused().performTextInput("track")
        awaitText(songs.first().title)
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(33)
        val anchor = songs[33].title
        compose.onNodeWithText(anchor).assertIsDisplayed()
        compose.onNodeWithTag("smart_FREQUENT").assertIsDisplayed()
        restoration.emulateSavedInstanceStateRestore()
        compose.waitUntil(5000) { compose.onAllNodesWithText(anchor).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(anchor).assertIsDisplayed()
        compose.onNodeWithTag("smart_FREQUENT").performClick()
        awaitText(songs.first().title)
        compose.onNodeWithText(songs.first().title).assertIsDisplayed()
        compose.onNodeWithText(anchor).assertDoesNotExist()
    }

    @Test fun downloadResultsAndQueueFollowChangesInTheSamePlaylist() {
        val library = mutableStateOf(snapshot)
        val downloads = mutableStateOf(setOf(songs[0].cacheKey))
        var queue = emptyList<Track>()
        compose.setContent { AnyListenTheme {
            LibrarySearchContent(library.value, null, { null }, { false }, { true }, {}, { items, _ -> queue = items },
                playlistId = list.id, downloadedKeys = downloads.value) { _, _ -> }
        } }
        compose.onNodeWithTag("search_downloaded").performClick()
        awaitText(songs[0].title)
        compose.runOnIdle { downloads.value = setOf(songs[1].cacheKey, songs[2].cacheKey) }
        awaitText(songs[1].title)
        compose.onNodeWithText(songs[0].title).assertDoesNotExist()
        val updated = songs[2].copy(title = "New title")
        compose.runOnIdle { library.value = snapshot.copy(tracksByPlaylist = mapOf(list.id to listOf(updated))) }
        awaitText(updated.title)
        compose.onNodeWithText(songs[1].title).assertDoesNotExist()
        compose.onNodeWithText(updated.title).performClick()
        compose.runOnIdle { assertEquals(listOf(updated), queue) }
    }

    @Test fun shortCatalogKeepsSearchAndResultsVisibleAtLargeFontScale() {
        val artists = mutableStateOf(true)
        val index = MusicCatalog.build(snapshot)
        var artist: MusicCatalog.ArtistKey? = null
        var album: MusicCatalog.AlbumKey? = null
        compose.setContent { AnyListenTheme {
            CompositionLocalProvider(LocalDensity provides Density(1.5f, 1.3f)) {
                Box(Modifier.width(550.dp).height(140.dp)) {
                    CatalogIndexContent(index, artists.value, { null }, {}, { artist = it }, { album = it })
                }
            }
        } }
        compose.onNodeWithTag("catalog_search").performTextInput("art")
        compose.onNodeWithTag("catalog_index").assertHeightIsAtLeast(72.dp)
        compose.onNodeWithText("Artist").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(index.artists.single().key, artist)
            artists.value = false
        }
        compose.onNodeWithTag("catalog_search").performTextInput("bum 13")
        compose.onNodeWithTag("catalog_index").assertHeightIsAtLeast(72.dp)
        compose.onNodeWithText("Album 13").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(index.albums.single { it.name == "Album 13" }.key, album) }
    }

    @Test fun shortWindowKeepsTabsAndMiniPlayerInASingleRow() {
        var selected = ""
        compose.setContent { AnyListenTheme {
            CompositionLocalProvider(LocalDensity provides Density(1.5f, 1.3f)) {
                Box(Modifier.width(550.dp).height(280.dp)) {
                    LibraryBottomBar("library", true, { selected = it }) {
                        MiniPlayerContent(PlayerUiState(track = songs[0]), null, {}, {}, {})
                    }
                }
            }
        } }
        val title = compose.onNodeWithText(songs[0].title).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val local = compose.onNodeWithContentDescription(context.getString(R.string.nav_downloads))
        local.assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        val tab = local.fetchSemanticsNode().boundsInRoot
        assertTrue(tab.left > title.right && title.center.y in tab.top..tab.bottom)
        local.performClick()
        compose.runOnIdle { assertEquals("downloads", selected) }
    }
}
