package io.github.nutea.anylisten.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.nutea.anylisten.R
import io.github.nutea.anylisten.core.model.*
import kotlin.math.roundToInt

@Composable
internal fun AudioEffectsContent(config: AudioEffectsSettings, state: AudioEffectsState,
    update: (AudioEffectsSettings) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
        .testTag("audio_effects_sheet")) {
        PlayerSheetTitle(stringResource(R.string.audio_effects_title), stringResource(R.string.audio_effects_local))
        Text(stringResource(R.string.playback_speed), Modifier.padding(top = 20.dp, bottom = 8.dp),
            style = MaterialTheme.typography.titleMedium)
        val speeds = listOf(.5f, .75f, 1f, 1.25f, 1.5f, 2f)
        EffectChoices(speeds.map { "${it}×" }, speeds.map { "speed_$it" }, speeds.indexOf(config.speed),
            cellWidth = 54.dp) { update(config.copy(speed = speeds[it])) }
        Text(stringResource(R.string.speed_pitch_preserved), Modifier.padding(top = 6.dp),
            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        HorizontalDivider(Modifier.padding(vertical = 14.dp), thickness = .5.dp)
        Row(Modifier.fillMaxWidth().testTag("equalizer_enable").heightIn(min = 48.dp)
            .toggleable(config.enabled, enabled = state.available, role = Role.Switch) { update(config.copy(enabled = it)) },
            verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.equalizer), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Switch(config.enabled, onCheckedChange = null, enabled = state.available)
        }
        if (!state.available) Text(stringResource(R.string.equalizer_unavailable), Modifier.padding(vertical = 8.dp),
            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        val presets = AudioEffectsSettings.PRESETS
        val labels = presets.map { preset ->
            stringResource(when (preset) {
                "pop" -> R.string.eq_pop
                "rock" -> R.string.eq_rock
                "bass" -> R.string.eq_bass
                "vocal" -> R.string.eq_vocal
                "custom" -> R.string.eq_custom
                else -> R.string.eq_flat
            })
        }
        EffectChoices(labels, presets.map { "eq_preset_$it" }, presets.indexOf(config.preset),
            cellWidth = 74.dp, enabled = state.available) { update(config.copy(preset = presets[it])) }
        if (state.bands.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    state.bands.forEach { band -> EqualizerSlider(band, config, state, update) }
                }
            }
        }
        TextButton({ update(AudioEffectsSettings()) }, modifier = Modifier.align(Alignment.CenterHorizontally)
            .padding(top = 12.dp, bottom = 20.dp).testTag("effects_reset")) {
            Text(stringResource(R.string.effects_reset))
        }
    }
}

/** All six choices stay visible, including the custom preset at the end. */
@Composable
private fun EffectChoices(
    labels: List<String>, tags: List<String>, selected: Int, cellWidth: Dp, enabled: Boolean = true,
    choose: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= maxOf(48.dp, cellWidth * LocalDensity.current.fontScale) * labels.size && selected >= 0) {
            ListenSegmentedControl(labels, selected, choose, tags = tags, enabled = enabled)
        } else {
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                labels.indices.chunked(3).forEach { choices ->
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        choices.forEach { index ->
                            val on = selected == index
                            Box(Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp).testTag(tags[index])
                                .clip(MaterialTheme.shapes.small)
                                .background(if (on && enabled) colors.primaryContainer else colors.surfaceContainerLow)
                                .selectable(on, enabled = enabled, role = Role.RadioButton) { choose(index) }
                                .padding(horizontal = 4.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                                Text(labels[index], style = MaterialTheme.typography.labelLarge,
                                    textAlign = TextAlign.Center, color = when {
                                        !enabled -> colors.onSurface.copy(alpha = .46f)
                                        on -> colors.onPrimaryContainer
                                        else -> colors.onSurfaceVariant
                                    })
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EqualizerSlider(
    band: EqualizerBand, config: AudioEffectsSettings, state: AudioEffectsState,
    update: (AudioEffectsSettings) -> Unit,
) {
    fun gainAt(hz: Int) = if (config.preset == "custom") config.gains[hz] ?: 0 else presetGain(config.preset, hz)
    val gain = gainAt(band.frequencyHz)
    var draft by remember(gain, band.frequencyHz, state.minGain, state.maxGain) {
        mutableFloatStateOf(gain.coerceIn(state.minGain, state.maxGain).toFloat())
    }
    val enabled = state.available && config.enabled && state.minGain < state.maxGain
    val hz = if (band.frequencyHz < 1000) "${band.frequencyHz} Hz" else "${band.frequencyHz / 1000f} kHz"
    val db = "%.1f dB".format(draft / 100)
    val tint = MaterialTheme.colorScheme.primary
    val neutral = MaterialTheme.colorScheme.onSurfaceVariant
    val numeral = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(hz, Modifier.weight(.9f), style = numeral)
        Slider(draft, { draft = it }, Modifier.weight(2.4f).testTag("eq_band_${band.frequencyHz}")
            .semantics { contentDescription = hz; stateDescription = db },
            enabled = enabled, valueRange = state.minGain.toFloat()..state.maxGain.toFloat(),
            thumb = { Box(Modifier.size(14.dp).background(if (enabled) tint else neutral, CircleShape)) },
            track = { SliderDefaults.Track(it, Modifier.height(4.dp), enabled = enabled,
                thumbTrackGapSize = 0.dp, drawStopIndicator = null) },
            onValueChangeFinished = {
                val gains = state.bands.associate { it.frequencyHz to gainAt(it.frequencyHz) }.toMutableMap()
                gains[band.frequencyHz] = draft.roundToInt()
                update(config.copy(preset = "custom", gains = gains))
            })
        Text(db, Modifier.weight(.9f), style = numeral, textAlign = TextAlign.End,
            color = if (enabled && draft != 0f) tint else neutral)
    }
}
