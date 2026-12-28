package io.github.nutea.anylisten.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.nutea.anylisten.BuildConfig
import io.github.nutea.anylisten.R
import io.github.nutea.anylisten.core.model.*
import io.github.nutea.anylisten.ui.AppViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun SettingsScreen(vm: AppViewModel) {
    val autoCacheAudio by vm.autoCacheAudio.collectAsState()
    val profile by vm.profile.collectAsState()
    val themeMode by vm.themeMode.collectAsState()
    val storage by vm.storage.collectAsState()
    val player = vm.player.collectAsState()
    val playMode by remember(player) {
        derivedStateOf { PlaybackMode.from(player.value.repeat, player.value.shuffled) }
    }
    val library = vm.library.collectAsState()
    val refreshedAt by remember(library) { derivedStateOf { library.value.snapshot.refreshedAtEpochMs } }
    val playerStyle by vm.playerStyle.collectAsState()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(vm, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                vm.refreshStorage()
                delay(2_000L)
            }
        }
    }
    var signOut by remember { mutableStateOf(false) }
    SettingsContent(
        profile = profile,
        storage = storage,
        playMode = playMode,
        lastRefresh = remember(vm, refreshedAt) { vm.lastRefreshLabel() },
        onClearCache = vm::clearPlaybackCache,
        onExport = { vm.shareDiagnostics(context) },
        onSignOut = { signOut = true },
        themeMode = themeMode, onThemeMode = vm::setThemeMode,
        playerStyle = playerStyle, onPlayerStyle = vm::setPlayerStyle,
        autoCacheAudio = autoCacheAudio, onAutoCacheAudio = vm::setAutoCacheAudio,
    )
    if (signOut) AlertDialog(
        onDismissRequest = { signOut = false },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = { Text(stringResource(R.string.settings_sign_out)) },
        text = { Text(stringResource(R.string.sign_out_confirm)) },
        confirmButton = {
            TextButton(onClick = { signOut = false; vm.logout() }) {
                Text(stringResource(R.string.settings_sign_out), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = { signOut = false }) { Text(stringResource(R.string.dialog_cancel)) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsContent(
    profile: ServerProfile?,
    storage: StorageSummary,
    playMode: PlaybackMode,
    lastRefresh: String,
    onClearCache: () -> Unit,
    onExport: () -> Unit,
    onSignOut: () -> Unit,
    autoCacheAudio: Boolean = true,
    onAutoCacheAudio: (Boolean) -> Unit = {},
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onThemeMode: (ThemeMode) -> Unit = {},
    playerStyle: PlayerStyle = PlayerStyle.CLASSIC,
    onPlayerStyle: (PlayerStyle) -> Unit = {},
) {
    var showStyles by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeading(stringResource(R.string.settings_title))
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            SettingsGroup(stringResource(R.string.settings_connection)) {
                ServerSummary(profile, lastRefresh, onSignOut)
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GroupHeading(stringResource(R.string.settings_theme))
                ListenSegmentedControl(
                    labels = ThemeMode.entries.map { mode ->
                        stringResource(when (mode) {
                            ThemeMode.LIGHT -> R.string.theme_light
                            ThemeMode.DARK -> R.string.theme_dark
                            ThemeMode.SYSTEM -> R.string.theme_system
                        })
                    },
                    selected = themeMode.ordinal,
                    onSelect = { onThemeMode(ThemeMode.entries[it]) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            SettingsGroup(stringResource(R.string.settings_playback)) {
                Row(
                    Modifier.fillMaxWidth().testTag("settings_player_style")
                        .clickable(role = Role.Button) { showStyles = true }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    StyleThumbnail(playerStyle, null, Modifier.size(56.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(stringResource(R.string.player_style), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(playerStyleName(playerStyle)), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
                }
                HorizontalDivider(Modifier.padding(start = 86.dp), thickness = .5.dp)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(Modifier.width(56.dp), contentAlignment = Alignment.Center) {
                        Icon(modeIcon(playMode), null, Modifier.size(24.dp), tint = colors.primary)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(stringResource(modeLabel(playMode)), style = MaterialTheme.typography.titleMedium)
                        SettingsNote(stringResource(R.string.settings_playback_resume))
                    }
                }
            }
            SettingsGroup(stringResource(R.string.settings_storage)) {
                CacheSettings(storage, autoCacheAudio, onAutoCacheAudio, onClearCache)
            }
            SettingsGroup(stringResource(R.string.settings_about)) {
                ActionLine(stringResource(R.string.settings_export_diagnostics), Icons.Outlined.Description, onExport)
                HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = .5.dp)
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SettingsNote(stringResource(R.string.settings_client_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE))
                    SettingsNote(stringResource(R.string.settings_compatible_server, ProtocolConstants.TARGET_SERVER_VERSION))
                }
            }
        }
    }
    if (showStyles) {
        ModalBottomSheet(
            onDismissRequest = { showStyles = false },
            containerColor = colors.surfaceContainer,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PlayerStylePicker(playerStyle) {
                    onPlayerStyle(it)
                    showStyles = false
                }
            }
        }
    }
}

@Composable
private fun ServerSummary(profile: ServerProfile?, lastRefresh: String, onSignOut: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val url = profile?.baseUrl?.takeIf(String::isNotBlank)
    BoxWithConstraints {
        val compact = maxWidth < 312.dp * LocalDensity.current.fontScale
        Column {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(if (compact) 36.dp else 44.dp).background(colors.primaryContainer, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Dns, null, Modifier.size(if (compact) 20.dp else 24.dp), tint = colors.primary)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        profile?.serverName?.takeIf(String::isNotBlank) ?: stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium.copy(lineBreak = LineBreak.Heading),
                    )
                    if (!compact && url != null) SettingsNote(url)
                }
                TextButton(onClick = onSignOut) {
                    Text(stringResource(R.string.settings_sign_out), color = colors.error)
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = .5.dp)
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (compact && url != null) SettingsNote(url)
                SettingsNote(stringResource(R.string.settings_server_version, profile?.reportedVersion?.ifBlank { "—" } ?: "—"))
                SettingsNote(stringResource(R.string.last_refresh, lastRefresh))
            }
        }
    }
}

@Composable
private fun CacheSettings(
    storage: StorageSummary,
    autoCacheAudio: Boolean,
    onAutoCacheAudio: (Boolean) -> Unit,
    onClearCache: () -> Unit,
) {
    val label = stringResource(R.string.settings_auto_cache_audio)
    Row(
        Modifier.fillMaxWidth().semantics { contentDescription = label }
            .toggleable(value = autoCacheAudio, role = Role.Switch, onValueChange = onAutoCacheAudio)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            SettingsNote(stringResource(R.string.settings_auto_cache_audio_hint))
        }
        Switch(checked = autoCacheAudio, onCheckedChange = null)
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = .5.dp)
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StorageLine(stringResource(R.string.storage_downloads), humanBytes(storage.downloadBytes))
        StorageLine(stringResource(R.string.storage_cache), humanBytes(storage.cacheBytes))
        StorageLine(stringResource(R.string.utility_storage_resources), humanBytes(storage.resourceBytes))
        StorageLine(stringResource(R.string.storage_available), humanBytes(storage.usableBytes))
        SettingsNote(stringResource(R.string.utility_storage_hint))
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = .5.dp)
    ActionLine(stringResource(R.string.settings_clear_cache), Icons.Outlined.CleaningServices, onClearCache, destructive = true)
}

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GroupHeading(title)
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(content = content)
        }
    }
}

@Composable
private fun GroupHeading(title: String) {
    Text(title, modifier = Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun SettingsNote(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun StorageLine(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
    }
}
