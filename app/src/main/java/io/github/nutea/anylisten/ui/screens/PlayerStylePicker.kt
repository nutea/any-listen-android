package io.github.nutea.anylisten.ui.screens

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.nutea.anylisten.R
import io.github.nutea.anylisten.core.model.PlayerStyle
import io.github.nutea.anylisten.ui.pressFeedback
import io.github.nutea.anylisten.ui.tickHaptic

/** A single choice list for both sheets. The host owns scrolling and dismissal. */
@Composable
internal fun PlayerStylePicker(style: PlayerStyle, image: Any? = null, onSelect: (PlayerStyle) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 16.dp)) {
        Text(
            stringResource(R.string.player_style),
            modifier = Modifier.padding(start = 8.dp, bottom = 12.dp).semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
        )
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            PlayerStyle.entries.forEach { option ->
                val selected = style == option
                val press = remember { MutableInteractionSource() }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                        .background(if (selected) colors.primary.copy(alpha = .09f) else Color.Transparent)
                        .selectable(
                            selected = selected, role = Role.RadioButton, interactionSource = press,
                            indication = LocalIndication.current,
                        ) {
                            if (!selected) view.tickHaptic()
                            onSelect(option)
                        }
                        .testTag("player_style_${option.name}").padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    StyleThumbnail(option, image, Modifier.size(60.dp).pressFeedback(press, .92f))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            stringResource(playerStyleName(option)), style = MaterialTheme.typography.titleMedium,
                            color = if (selected) colors.primary else colors.onSurface,
                        )
                        Text(
                            stringResource(playerStyleDetail(option)), style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    if (selected) Icon(Icons.Rounded.CheckCircle, null, tint = colors.primary)
                    else Spacer(Modifier.width(24.dp))
                }
            }
        }
    }
}

/** Use the current image when available, without starting another cover fetch or audio listener. */
@Composable
internal fun StyleThumbnail(style: PlayerStyle, image: Any?, modifier: Modifier) {
    val palette = PlayerPalette.Fallback
    Box(
        modifier.clip(RoundedCornerShape(12.dp))
            .background(if (style == PlayerStyle.CLASSIC) MaterialTheme.colorScheme.secondaryContainer else palette.top),
        contentAlignment = Alignment.Center,
    ) {
        when {
            style.hasWave -> WaveStylePreview(image, style, palette, Modifier.fillMaxSize())
            style == PlayerStyle.CLASSIC -> ArtworkImage(image, Modifier.fillMaxSize(.74f), radius = 6.dp)
            else -> {
                ArtworkImage(image, Modifier.fillMaxSize(), radius = 0.dp)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                    .4f to Color.Transparent, 1f to palette.bottom,
                )))
            }
        }
    }
}
