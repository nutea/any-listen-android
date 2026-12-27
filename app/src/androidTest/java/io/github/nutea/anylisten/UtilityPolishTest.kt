package io.github.nutea.anylisten

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import io.github.nutea.anylisten.core.model.*
import io.github.nutea.anylisten.core.playback.AudioWaveSignal
import io.github.nutea.anylisten.ui.ConnectUiState
import io.github.nutea.anylisten.ui.screens.*
import io.github.nutea.anylisten.ui.theme.AnyListenTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import java.io.File

/** All fixtures stay local. No credentials, media or preferences are loaded from the app. */
class UtilityPolishTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun label(id: Int, vararg args: Any) = context.getString(id, *args)
    private val storage = StorageSummary(1_020_000_000L, 280_000_000L, 18_000_000_000L, 4_000_000L)

    private fun capture(name: String) {
        compose.waitForIdle()
        val folder = File(context.getExternalFilesDir(null), "ui-review").apply { mkdirs() }
        // A ModalBottomSheet has its own window. The activity root would only show the screen under it.
        val image = when {
            name.startsWith("picker") -> {
                compose.onNodeWithTag("player_style_CLASSIC").assertExists()
                checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
            }
            name.endsWith("-large-font") -> compose.onNodeWithTag("compact_fixture").captureToImage().asAndroidBitmap()
            else -> compose.onRoot().captureToImage().asAndroidBitmap()
        }
        File(folder, "utility-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        image.recycle()
    }

    @Test fun changingTheAddressHidesOldTestResultsAndSubmissionMasksThePassword() {
        var state by mutableStateOf(ConnectUiState())
        var submissions = 0
        compose.setContent {
            AnyListenTheme(false) {
                ConnectScreen(
                    state, { state = state.copy(url = it) }, { state = state.copy(password = it) },
                    onTest = { state = state.copy(helloOk = true) }, onLogin = { submissions++ },
                )
            }
        }
        capture("connect")
        val url = compose.onNodeWithContentDescription("Server URL")
        val password = compose.onNodeWithContentDescription("Password")
        val masked = SemanticsMatcher.keyIsDefined(SemanticsProperties.Password)
        url.performTextInput("https://music.example.test")
        compose.onNodeWithText(label(R.string.connect_test)).performScrollTo().performClick()
        compose.onNodeWithText(label(R.string.hello_ok)).assertExists()
        url.performTextReplacement("https://music.example.invalid")
        compose.onNodeWithText(label(R.string.hello_ok)).assertDoesNotExist()
        password.performTextInput("test-only")
        password.assert(masked)
        compose.onNodeWithContentDescription(label(R.string.show_password)).performClick()
        password.assert(!masked)
        password.performImeAction()
        password.assert(masked)
        compose.runOnIdle { assertEquals(1, submissions) }
    }

    @Test fun settingsShowsAllPlayerPreviewsAndRemembersTheChoiceWithoutAudioCapture() {
        var style by mutableStateOf(PlayerStyle.CLASSIC)
        var cleared = false
        compose.setContent {
            AnyListenTheme(true) {
                Surface(Modifier.fillMaxSize().safeDrawingPadding()) {
                    SettingsContent(
                        ServerProfile("demo", "https://music.example.test", serverName = "我的音乐空间", reportedVersion = "0.11.0-beta.1"),
                        storage, PlaybackMode.LIST_LOOP, "—", { cleared = true }, {}, {},
                        themeMode = ThemeMode.DARK, playerStyle = style, onPlayerStyle = { style = it },
                    )
                }
            }
        }
        capture("settings")
        val entry = compose.onNodeWithTag("settings_player_style")
        entry.performScrollTo().performClick()
        for (option in PlayerStyle.entries) compose.onNodeWithTag("player_style_${option.name}").assertIsEnabled()
        compose.onNodeWithTag("player_style_CLASSIC").assertIsSelected()
        compose.runOnIdle { assertFalse(AudioWaveSignal.enabled) }
        capture("picker")
        val last = PlayerStyle.entries.last()
        val target = compose.onNodeWithTag("player_style_${last.name}")
        target.performScrollTo().performClick()
        compose.runOnIdle { assertEquals(last, style); assertFalse(AudioWaveSignal.enabled) }
        entry.performClick()
        target.performScrollTo().assertIsSelected()
        capture("picker-last")
        androidx.test.espresso.Espresso.pressBack()
        compose.onNodeWithText(label(R.string.settings_clear_cache)).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(true, cleared) }
        capture("storage")
    }

    @Composable
    private fun CompactFixture(content: @Composable () -> Unit) {
        AnyListenTheme(false) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1.3f)) {
                Surface(Modifier.widthIn(max = 340.dp).fillMaxSize().safeDrawingPadding().testTag("compact_fixture"), content = content)
            }
        }
    }

    @Test fun longServerAddressAndLargeTextLeaveAllSettingsReachable() {
        var signOuts = 0
        var exports = 0
        val url = "https://music.example.test/my-library/extended/"
        compose.setContent {
            CompactFixture {
                SettingsContent(
                    ServerProfile("demo", url, serverName = "我的家庭音乐空间", reportedVersion = "0.11.0-beta.1"),
                    storage, PlaybackMode.LIST_LOOP, "2026年12月17日 18:26", {}, { exports++ }, { signOuts++ },
                )
            }
        }
        compose.onNodeWithText(url).assertIsDisplayed()
        capture("settings-large-font")
        compose.onNodeWithText(label(R.string.settings_sign_out)).performClick()
        compose.onNodeWithTag("settings_player_style").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(label(R.string.settings_export_diagnostics)).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, signOuts); assertEquals(1, exports) }
    }

    @Test fun compactLayoutKeepsLocalTabsIndependentAndSelectionAccessible() {
        fun assets(count: Int, origin: LocalOrigin) = (0 until count).map { i ->
            val track = Track(TrackIdentity("demo", "${origin.name}-$i"), "夜里的第一束微光 $i", "风屿", "沿途的风景", 210_000)
            LocalAssetItem(
                track.cacheKey, track.title, track.artist, track.album, track, origin,
                AssetCompleteness(true, SidecarState.READY, SidecarState.READY),
            )
        }
        val downloaded = assets(38, LocalOrigin.DOWNLOAD)
        val cached = assets(32, LocalOrigin.CACHE)
        compose.setContent {
            CompactFixture {
                DownloadsContent(
                    downloaded, cached, emptyList(), storage,
                    onPlay = {}, onDeleteDownload = {}, onDeleteCache = {}, onRetry = {}, onCancel = {},
                )
            }
        }
        capture("local-large-font")
        compose.onNodeWithTag("local_inventory").performScrollToIndex(18)
        compose.onNodeWithText(label(R.string.cached_tab, cached.size)).performClick().assertIsSelected()
        compose.onNodeWithContentDescription(label(R.string.track_options, cached.first().title)).performClick()
        compose.onNodeWithText(label(R.string.delete_cache)).assertExists()
        compose.onNodeWithContentDescription(label(R.string.close_panel)).assertIsDisplayed().performClick()
        compose.onNodeWithText(label(R.string.delete_cache)).assertDoesNotExist()
        val first = compose.onNodeWithTag("local_${cached.first().cacheKey}")
        first.assertIsDisplayed().performTouchInput { longClick() }
        first.assertIsOn().performClick().assertIsOff()
        compose.onNodeWithText(label(R.string.downloaded_tab, downloaded.size)).performClick().assertIsSelected()
        compose.onNodeWithTag("local_${downloaded[18].cacheKey}").assertIsDisplayed()
        compose.onNodeWithText(label(R.string.local_select_all)).assertDoesNotExist()
    }
}
