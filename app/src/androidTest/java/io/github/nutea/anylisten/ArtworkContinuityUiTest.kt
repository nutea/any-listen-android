package io.github.nutea.anylisten

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import io.github.nutea.anylisten.core.model.*
import io.github.nutea.anylisten.ui.PlayerUiState
import io.github.nutea.anylisten.ui.screens.*
import io.github.nutea.anylisten.ui.theme.AnyListenTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class ArtworkContinuityUiTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val track = Track(TrackIdentity("fixture", "continuity"), "封面连续性", "测试歌手", "测试专辑", 60000)
    private val actions = PlayerActions({}, {}, {}, {}, {}, {}, {}, {}, {})
    private fun uri(file: File) = android.net.Uri.fromFile(file).toString()
    private fun picture(file: File, color: Int) {
        Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            eraseColor(color)
            file.outputStream().use { compress(Bitmap.CompressFormat.PNG, 100, it) }
            recycle()
        }
    }
    private fun pixel(tag: String): Int {
        val bitmap = compose.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
        return bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
    }
    private fun blue(tag: String): Boolean = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() &&
        pixel(tag).let { Color.blue(it) > 180 && Color.red(it) < 40 && Color.green(it) < 40 }
    private fun fixture(test: (File) -> Unit) {
        val directory = File(context.cacheDir, "cover-continuity-${System.nanoTime()}").apply { mkdirs() }
        try { test(directory) } finally { directory.deleteRecursively() }
    }

    @Test fun loadedImmersiveCoverDoesNotDisappearWhenItsUrlIsResolvedAgain() = checkPlayer(PlayerStyle.IMMERSIVE)
    @Test fun loadedDustCoverDoesNotDisappearWhenItsUrlIsResolvedAgain() = checkPlayer(PlayerStyle.COSMIC_DUST)
    @Test fun loadedParticlesCoverDoesNotDisappearWhenItsUrlIsResolvedAgain() = checkPlayer(PlayerStyle.PULSE_PARTICLES)
    @Test fun loadedCrystalCoverDoesNotDisappearWhenItsUrlIsResolvedAgain() = checkPlayer(PlayerStyle.CRYSTAL_WAVE)

    private fun checkPlayer(style: PlayerStyle) = fixture { directory ->
        val original = File(directory, "original.png").apply { picture(this, Color.RED) }
        val next = File(directory, "next.png").apply { picture(this, Color.BLUE) }
        val resolved = File(directory, "resolved.png")
        val state = mutableStateOf(PlayerUiState(track = track))
        val url = mutableStateOf<String?>(uri(original))
        val tag = if (style == PlayerStyle.IMMERSIVE) "immersive_artwork" else "audio_wave_${style.name}"
        compose.setContent { AnyListenTheme {
            PlayerContent(state.value, { url.value }, false, false, actions, style = style)
        } }
        compose.waitUntil(5000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() && Color.red(pixel(tag)) > 180 }
        compose.runOnIdle {
            state.value = state.value.copy(track = track.copy(identity = TrackIdentity("fixture", "next")))
            url.value = uri(next)
        }
        compose.waitUntil(5000) { blue(tag) }
        // The new song's image is already decoded. Its metadata/cache URL is then resolved
        // again, before the equivalent replacement file becomes readable.
        compose.runOnIdle { url.value = uri(resolved) }
        repeat(4) { assertTrue("Loaded $style cover must not fall back to a placeholder", blue(tag)) }
        next.copyTo(resolved)
        compose.waitForIdle()
        assertTrue(blue(tag))
        // A genuinely missing cover on a different song must still clear the old artwork.
        compose.runOnIdle { state.value = state.value.copy(track = track.copy(identity = TrackIdentity("fixture", "missing"))); url.value = null }
        if (style == PlayerStyle.IMMERSIVE) compose.waitUntil(5000) { compose.onAllNodesWithTag("immersive_artwork").fetchSemanticsNodes().isEmpty() }
        else compose.waitUntil(5000) { !blue(tag) }
    }

    @Test fun returningRowHasItsCachedCoverOnTheFirstComposition() = fixture { directory ->
        val file = File(directory, "row.png").apply { picture(this, Color.BLUE) }
        val visible = mutableStateOf(true)
        val frames = java.util.concurrent.CopyOnWriteArrayList<Any?>()
        compose.setContent { AnyListenTheme {
            if (visible.value) {
                val image = rememberArtwork(uri(file))
                SideEffect { frames.add(image) }
                ArtworkImage(image, Modifier.size(64.dp).testTag("row"))
            }
        } }
        compose.waitUntil(5000) { blue("row") }
        compose.runOnIdle { visible.value = false }
        compose.onNodeWithTag("row").assertDoesNotExist()
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnIdle { frames.clear(); visible.value = true }
            compose.mainClock.advanceTimeByFrame()
            assertTrue("A cached row must be blue on its first frame", blue("row"))
        } finally { compose.mainClock.autoAdvance = true }
        assertTrue("A warm row must never paint the default image", frames.isNotEmpty() && null !in frames)
    }

    @Test fun warmPlayerAndAlbumColorsDoNotRestartFromTheFallback() = fixture { directory ->
        val file = File(directory, "palette.png").apply { picture(this, Color.BLUE) }
        val visible = mutableStateOf(true)
        val colors = java.util.concurrent.CopyOnWriteArrayList<Pair<PlayerPalette, androidx.compose.ui.graphics.Color>>()
        val expected = samplePlayerPalette(file) to CoverAccent.wash(file, false)
        compose.setContent { AnyListenTheme {
            if (visible.value) {
                val image = rememberArtwork(uri(file))
                val palette = rememberPlayerPalette(image)
                val wash = rememberCoverAccent(image, false)
                SideEffect { colors.add(palette to wash) }
            }
        } }
        compose.waitUntil(5000) { colors.lastOrNull() == expected }
        compose.runOnIdle { visible.value = false }
        compose.waitForIdle()
        compose.runOnIdle { colors.clear(); visible.value = true }
        compose.waitUntil(5000) { colors.lastOrNull() == expected }
        assertEquals(listOf(expected), colors.distinct())
    }

    @Test fun switchingBackToAnAlreadyDecodedTrackUsesItsCoverImmediately() = fixture { directory ->
        val first = File(directory, "first.png").apply { picture(this, Color.BLUE) }
        val second = File(directory, "second.png").apply { picture(this, Color.RED) }
        val showFirst = mutableStateOf(true)
        val state = PlayerUiState(track = track)
        val other = state.copy(track = track.copy(identity = TrackIdentity("fixture", "second")))
        compose.setContent { AnyListenTheme {
            val selected = showFirst.value
            PlayerContent(if (selected) state else other, { uri(if (selected) first else second) },
                false, false, actions, style = PlayerStyle.IMMERSIVE)
        } }
        val tag = "immersive_artwork"
        compose.waitUntil(5000) { blue(tag) }
        compose.runOnIdle { showFirst.value = false }
        compose.waitUntil(5000) { Color.red(pixel(tag)) > 180 }
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnIdle { showFirst.value = true }
            compose.mainClock.advanceTimeByFrame()
            assertTrue("The preceding track should not flash in a warm player", blue(tag))
        } finally { compose.mainClock.autoAdvance = true }
    }

    @Test fun failedNewSongCannotKeepThePreviousSongsCover() = fixture { directory ->
        val first = File(directory, "first.png").apply { picture(this, Color.BLUE) }
        val missing = File(directory, "unavailable.png")
        val current = mutableStateOf(track)
        compose.setContent { AnyListenTheme {
            PlayerContent(PlayerUiState(track = current.value), { uri(if (it == track) first else missing) },
                false, false, actions, style = PlayerStyle.IMMERSIVE)
        } }
        val tag = "immersive_artwork"
        compose.waitUntil(5000) { blue(tag) }
        compose.runOnIdle { current.value = track.copy(identity = TrackIdentity("fixture", "missing-url")) }
        compose.waitUntil(1800) { !blue(tag) }
        picture(missing, Color.RED)
        compose.waitUntil(7000) {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() && Color.red(pixel(tag)) > 180
        }
    }

    @Test fun sharedCoverUsedByMiniPlayerListsAndDetailsRetainsDecodedImageWhileResolving() = fixture { directory ->
        val original = File(directory, "original.png").apply { picture(this, Color.BLUE) }
        val delayed = File(directory, "delayed.png")
        val url = mutableStateOf<String?>(uri(original))
        compose.setContent { AnyListenTheme {
            Box(Modifier.size(120.dp).testTag("shared_cover")) { Artwork(url.value, Modifier.fillMaxSize()) }
        } }
        compose.waitUntil(5000) { pixel("shared_cover") == Color.BLUE }
        compose.runOnIdle { url.value = uri(delayed) }
        repeat(4) { assertEquals(Color.BLUE, pixel("shared_cover")) }
        picture(delayed, Color.RED)
        try {
            compose.waitUntil(15000) { pixel("shared_cover") == Color.RED }
        } catch (error: AssertionError) {
            fail("New readable cover was not displayed: pixel=${Integer.toHexString(pixel("shared_cover"))}; $error")
        }
        compose.runOnIdle { url.value = null }
        compose.waitUntil(5000) { pixel("shared_cover") != Color.RED }
    }

    @Test fun classicBackgroundDoesNotFallBackAfterCoverHasLoadedAndUrlChanges() = fixture { directory ->
        val original = File(directory, "original.png").apply { picture(this, Color.BLUE) }
        val delayed = File(directory, "delayed.png")
        val url = mutableStateOf(uri(original))
        var observed = androidx.compose.ui.graphics.Color.Unspecified
        compose.setContent { AnyListenTheme {
            val image = rememberArtwork(url.value)
            val accent = rememberCoverAccent(image, false)
            SideEffect { observed = accent }
        } }
        val expected = CoverAccent.wash(original, false)
        compose.waitUntil(5000) { observed == expected }
        compose.runOnIdle { url.value = uri(delayed) }
        // Await an IO pass so this asserts the completed fallback, not merely the prior frame.
        Thread.sleep(150)
        compose.waitForIdle()
        assertEquals("Already displayed artwork must keep its background during URL resolution", expected, observed)
    }

    @Test fun lateOldUrlResolutionCannotReplaceTheNewSongCover() = fixture { directory ->
        val delayed = File(directory, "old.png")
        val next = File(directory, "next.png").apply { picture(this, Color.BLUE) }
        val url = mutableStateOf(uri(delayed))
        compose.setContent { AnyListenTheme {
            Box(Modifier.size(120.dp).testTag("shared_cover")) { Artwork(url.value, Modifier.fillMaxSize()) }
        } }
        compose.waitForIdle()
        compose.runOnIdle { url.value = uri(next) }
        compose.waitUntil(5000) { pixel("shared_cover") == Color.BLUE }
        picture(delayed, Color.RED)
        Thread.sleep(2200) // Past the old URL's first retry delay.
        compose.waitForIdle()
        assertEquals(Color.BLUE, pixel("shared_cover"))
    }
}
