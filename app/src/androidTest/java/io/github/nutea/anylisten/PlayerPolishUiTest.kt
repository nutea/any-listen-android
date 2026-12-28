package io.github.nutea.anylisten

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import io.github.nutea.anylisten.core.model.*
import io.github.nutea.anylisten.core.playback.AudioWaveSignal
import io.github.nutea.anylisten.ui.LocalMotionEnabled
import io.github.nutea.anylisten.ui.PlayerUiState
import io.github.nutea.anylisten.ui.screens.*
import io.github.nutea.anylisten.ui.theme.AnyListenTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class PlayerPolishUiTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val track = Track(TrackIdentity("layout", "song"), "雨停以后，带上耳机去散步", "林间来信 · 夏日电台", "", 120000)
    private val state = PlayerUiState(track = track, durationMs = 120000, positionMs = 15000,
        lyrics = LrcParser.parse("[00:03]穿过夜色的风\n[00:12]把云朵装进行囊\n[00:24]去远方"))
    private val actions = PlayerActions({}, {}, {}, {}, {}, {}, {}, {}, {})

    @Test fun progressSeeksOnceOnReleaseAndSupportsAccessibility() {
        val seeks = mutableListOf<Long>()
        compose.setContent { AnyListenTheme {
            PlayerContent(state, { null }, false, false, actions.copy(seek = { seeks.add(it) }))
        } }
        val progress = compose.onNodeWithTag("player_progress")
        progress.assertIsDisplayed().performTouchInput {
            down(Offset(width * .15f, centerY))
            moveTo(Offset(width * .55f, centerY), 120L)
            moveTo(Offset(width * .76f, centerY), 120L)
        }
        compose.runOnIdle { assertTrue(seeks.isEmpty()) }
        compose.onNodeWithTag("cover_lyric_preview").assertTextEquals("去远方")
        progress.performTouchInput { up() }
        compose.runOnIdle {
            assertEquals(1, seeks.size)
            assertTrue(seeks.single() in 80_000L..101_000L)
        }
        progress.performSemanticsAction(SemanticsActions.SetProgress) { it(.5f) }
        compose.runOnIdle {
            assertEquals(2, seeks.size)
            assertEquals(60_000L, seeks.last())
        }
    }

    @Test fun scrubIntoATimedInterludeDoesNotRepeatTheOpeningLyric() {
        val song = state.copy(lyrics = LrcParser.parse("[00:01]First\n[00:45]\n[01:15]Next"))
        compose.setContent { AnyListenTheme {
            PlayerContent(song, { null }, false, false, actions)
        } }
        compose.onNodeWithTag("cover_lyric_preview").assertTextEquals("First")
        val progress = compose.onNodeWithTag("player_progress")
        progress.performTouchInput {
            down(Offset(width * .2f, centerY))
            moveTo(Offset(width * .5f, centerY), 120L)
        }
        compose.onNodeWithTag("cover_lyric_preview").assertTextEquals("♪")
        progress.performTouchInput { up() }
    }

    @Test fun changingSongMidScrubCancelsOldGesture() {
        var current by mutableStateOf(state)
        var seeks = 0
        compose.setContent { AnyListenTheme {
            PlayerContent(current, { null }, false, false, actions.copy(seek = { seeks++ }))
        } }
        val progress = compose.onNodeWithTag("player_progress")
        progress.performTouchInput {
            down(Offset(width * .15f, centerY))
            moveTo(Offset(width * .6f, centerY), 100L)
        }
        compose.runOnIdle {
            current = state.copy(track = track.copy(identity = TrackIdentity("layout", "next")), positionMs = 4000)
        }
        progress.performTouchInput { up() }
        compose.runOnIdle { assertEquals(0, seeks) }
        compose.onNodeWithText("0:04").assertIsDisplayed()
    }

    @Test fun compactLargeTextRetainsSongToolsAndFullLyrics() = checkLayout(320, 568, 1.3f)
    @Test fun shortLandscapeAfterCutoutRetainsTransport() = checkLayout(520, 272, 1.3f)
    @Test fun widePlayerKeepsControlsBesideLyrics() = checkLayout(740, 340, 1f)

    private fun checkLayout(width: Int, height: Int, fontScale: Float) {
        val song = state.copy(sleepTimer = SleepTimerState(remainingMs = 90_000), availableOffline = true)
        compose.setContent { AnyListenTheme {
            BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
                val scale = minOf(maxWidth / width.dp, maxHeight / height.dp, 1f)
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density * scale, fontScale)) {
                    Box(Modifier.size(width.dp, height.dp).testTag("player_frame")) {
                        PlayerContent(song, { null }, false, false, actions)
                    }
                }
            }
        } }
        fun capture(page: String) {
            val bitmap = compose.onNodeWithTag("player_frame").captureToImage().asAndroidBitmap()
            val folder = File(context.getExternalFilesDir(null), "ui-review").apply { mkdirs() }
            File(folder, "player-$width-$page.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        compose.onNodeWithTag("cover_page").assertIsDisplayed()
        compose.onNodeWithTag("player_more").assertIsDisplayed()
        compose.onNodeWithTag("player_artist").assertIsDisplayed()
        compose.onNodeWithTag("active_sleep_timer").assertIsDisplayed()
        val progress = compose.onNodeWithTag("player_progress").assertIsEnabled().assertIsDisplayed()
        val position = progress.fetchSemanticsNode().boundsInRoot
        capture("cover")
        compose.onNodeWithTag("cover_lyric_preview").performClick()
        val lyrics = compose.onNodeWithTag("timed_lyrics").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(position, progress.fetchSemanticsNode().boundsInRoot)
        if (width > height) assertTrue(lyrics.right <= position.left)
        else assertTrue(lyrics.bottom <= position.top)
        compose.onNodeWithContentDescription(context.getString(R.string.cd_play)).assertIsDisplayed()
        compose.onNodeWithTag("player_comments").assertIsDisplayed()
        capture("lyrics")
    }

    @Test fun wavesSuspendBehindPanelsAndRespectMotionChange() {
        var motion by mutableStateOf(true)
        var external by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { AnyListenTheme {
            CompositionLocalProvider(LocalMotionEnabled provides motion) {
                PlayerContent(state.copy(isPlaying = true), { null }, false, false, actions,
                    style = PlayerStyle.COSMIC_DUST, overlayVisible = external)
            }
        } }
        fun checkSignal(active: Boolean) {
            compose.mainClock.advanceTimeBy(600)
            compose.runOnIdle { assertEquals(active, AudioWaveSignal.enabled) }
        }
        checkSignal(true)
        compose.onNodeWithTag("player_more").performClick()
        checkSignal(false)
        compose.onNodeWithTag("player_add_to_playlist").performClick()
        checkSignal(true)
        compose.runOnIdle { external = true }
        checkSignal(false)
        compose.runOnIdle { external = false; motion = false }
        checkSignal(false)
        compose.runOnIdle { motion = true }
        checkSignal(true)
    }
}
