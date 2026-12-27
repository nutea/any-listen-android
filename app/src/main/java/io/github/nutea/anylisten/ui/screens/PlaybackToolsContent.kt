package io.github.nutea.anylisten.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.nutea.anylisten.R
import io.github.nutea.anylisten.core.model.AudioLocation
import io.github.nutea.anylisten.core.model.SleepTimerState
import io.github.nutea.anylisten.ui.PlayerUiState
import java.util.Locale

@Composable
internal fun sleepTimerLabel(timer: SleepTimerState, compact: Boolean = false): String = when {
    timer.endOfTrack -> stringResource(if (compact) R.string.sleep_after_track_short else R.string.sleep_after_track)
    timer.remainingMs != null -> if (compact) formatMs(timer.remainingMs ?: 0)
        else stringResource(R.string.sleep_remaining, formatMs(timer.remainingMs ?: 0))
    else -> stringResource(R.string.sleep_timer)
}

@Composable
internal fun PlayerSheetTitle(title: String, subtitle: String) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun SleepTimerContent(state: PlayerUiState, actions: PlayerActions, dismiss: () -> Unit) {
    var custom by rememberSaveable { mutableStateOf("30") }
    val minutes = custom.toLongOrNull()?.takeIf { it in 1..1440 }
    val ready = state.queueReady || state.isPlaying || state.playWhenReady
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
        .padding(bottom = 20.dp).testTag("sleep_timer_sheet"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PlayerSheetTitle(stringResource(R.string.sleep_timer),
            if (!ready) stringResource(R.string.sleep_start_playback) else if (state.sleepTimer.active)
                sleepTimerLabel(state.sleepTimer) else stringResource(R.string.sleep_timer_detail))
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(15L, 30L, 60L).forEach { value ->
                FilledTonalButton(onClick = { actions.sleepStart(value * 60_000); dismiss() }, enabled = ready,
                    modifier = Modifier.weight(1f).fillMaxHeight().testTag("sleep_preset_$value"),
                    shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 12.dp)) {
                    Text(stringResource(R.string.sleep_minutes, value.toInt()), textAlign = TextAlign.Center)
                }
            }
        }
        TextField(custom, { if (it.length <= 4 && it.all(Char::isDigit)) custom = it },
            label = { Text(stringResource(R.string.sleep_custom_minutes)) },
            supportingText = { Text(stringResource(R.string.sleep_custom_range)) },
            shape = MaterialTheme.shapes.medium,
            colors = TextFieldDefaults.colors(unfocusedContainerColor = colors.surfaceContainerLow,
                focusedContainerColor = colors.surfaceContainerLow, unfocusedIndicatorColor = Color.Transparent),
            isError = minutes == null, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth().testTag("sleep_custom_input"))
        Button(onClick = { minutes?.let { actions.sleepStart(it * 60_000); dismiss() } },
            enabled = ready && minutes != null, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .testTag("sleep_custom_start"), shape = MaterialTheme.shapes.medium) {
            Text(stringResource(R.string.sleep_start))
        }
        TextButton(onClick = { actions.sleepAfterTrack(); dismiss() }, enabled = ready,
            modifier = Modifier.fillMaxWidth().testTag("sleep_after_track")) { Text(stringResource(R.string.sleep_after_track)) }
        if (state.sleepTimer.active) TextButton(onClick = { actions.sleepCancel(); dismiss() },
            colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
            modifier = Modifier.fillMaxWidth().testTag("sleep_cancel")) { Text(stringResource(R.string.sleep_cancel)) }
    }
}

@Composable
internal fun AudioInfoContent(state: PlayerUiState, downloaded: Boolean) {
    val info = state.audioInfo.takeIf { it.trackKey == state.track?.cacheKey }
    val track = state.track
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
        .padding(bottom = 20.dp).testTag("audio_info_sheet"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PlayerSheetTitle(stringResource(R.string.audio_info), track?.title.orEmpty())
        val unknown = stringResource(R.string.audio_unavailable)
        val codec = info?.mimeType?.let { when (it) {
            "audio/raw" -> "PCM"; "audio/flac" -> "FLAC"; "audio/mpeg" -> "MP3"; "audio/mp4a-latm" -> "AAC"
            "audio/opus" -> "Opus"; "audio/vorbis" -> "Vorbis"; "audio/alac" -> "ALAC"; else -> it.removePrefix("audio/")
        } }
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(vertical = 4.dp)) {
                AudioInfoRow(R.string.audio_file_format, track?.extension?.takeIf(String::isNotBlank)?.uppercase(Locale.ROOT) ?: unknown)
                RowDivider(16.dp)
                AudioInfoRow(R.string.audio_codec, codec ?: unknown)
                RowDivider(16.dp)
                AudioInfoRow(R.string.audio_bitrate, info?.bitrate?.let { stringResource(R.string.audio_kbps, it / 1000) } ?: unknown)
                RowDivider(16.dp)
                AudioInfoRow(R.string.audio_sample_rate, info?.sampleRate?.let { stringResource(R.string.audio_hz, it) } ?: unknown)
                RowDivider(16.dp)
                AudioInfoRow(R.string.audio_channels, info?.channels?.let { pluralStringResource(R.plurals.audio_channel_count, it, it) } ?: unknown)
            }
        }
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(vertical = 4.dp)) {
                AudioInfoRow(R.string.audio_source, stringResource(when (info?.location) {
                    AudioLocation.DOWNLOAD -> R.string.audio_source_download
                    AudioLocation.CACHE -> R.string.audio_source_cache
                    AudioLocation.SERVER -> R.string.audio_source_server
                    else -> R.string.audio_unavailable
                }))
                RowDivider(16.dp)
                AudioInfoRow(R.string.audio_offline, stringResource(
                    if (downloaded || state.availableOffline) R.string.audio_offline_available else R.string.audio_offline_unavailable))
            }
        }
        Text(stringResource(R.string.audio_info_detail), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun AudioInfoRow(label: Int, value: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(1.35f), textAlign = TextAlign.End, style = MaterialTheme.typography.titleSmall)
    }
}
