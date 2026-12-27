package io.github.nutea.anylisten.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.runtime.saveable.rememberSaveable
import io.github.nutea.anylisten.ui.ListenEase
import io.github.nutea.anylisten.ui.rememberMotionEnabled
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nutea.anylisten.R
import io.github.nutea.anylisten.core.model.SmartLibrary
import io.github.nutea.anylisten.core.model.Track
import io.github.nutea.anylisten.ui.pressFeedback
import io.github.nutea.anylisten.ui.theme.LocalDarkTheme

internal fun SmartLibrary.label() = when (this) {
    SmartLibrary.ALL -> R.string.smart_all
    SmartLibrary.FREQUENT -> R.string.smart_frequent
    SmartLibrary.REDISCOVER -> R.string.smart_rediscover
    SmartLibrary.RANDOM -> R.string.smart_random
}

@Composable
internal fun ListeningCard(summary: String, covers: List<Track>, artwork: (Track?) -> String?, onInfo: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val info = stringResource(R.string.smart_more)
    val colors = if (LocalDarkTheme.current) listOf(Color(0xFF202356), Color(0xFF454093), Color(0xFF735DAD))
        else listOf(Color(0xFF293982), Color(0xFF5553C8), Color(0xFF9A7CDF))
    BoxWithConstraints(Modifier.padding(horizontal = 20.dp, vertical = 6.dp).fillMaxWidth()
        .pressFeedback(source, .982f).clip(MaterialTheme.shapes.large)
        .background(Brush.linearGradient(colors)).clickable(source, indication = null, role = Role.Button,
            onClickLabel = info, onClick = onInfo).testTag("listening_card")) {
        val showArt = covers.isNotEmpty() && maxWidth >= 310.dp && LocalDensity.current.fontScale < 1.25f
        Spacer(Modifier.matchParentSize().soundLines(Color(0xFFBCF3FF), if (showArt) .68f else 1f))
        Column(Modifier.padding(start = 19.dp, end = if (showArt) 119.dp else 18.dp, top = 19.dp, bottom = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Icon(Icons.Rounded.GraphicEq, null, Modifier.size(18.dp), Color.White)
                Text(stringResource(R.string.listening_device), style = MaterialTheme.typography.labelLarge,
                    color = Color.White)
                Icon(Icons.Rounded.Info, null, Modifier.size(15.dp), Color.White.copy(.82f))
            }
            // Keep one localized, readable sentence for screen readers, even when the units move.
            val value = remember(summary) {
                buildAnnotatedString {
                    var p = 0
                    Regex("\\p{Nd}+").findAll(summary).forEach { group ->
                        append(summary.substring(p, group.range.first))
                        withStyle(SpanStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum")) { append(group.value) }
                        p = group.range.last + 1
                    }
                    append(summary.substring(p))
                }
            }
            Text(value, Modifier.padding(top = 11.dp), style = MaterialTheme.typography.labelLarge,
                lineHeight = 35.sp, color = Color.White)
        }
        var presented by rememberSaveable { mutableStateOf(false) }
        if (showArt) {
            val motion = rememberMotionEnabled()
            val reveal = remember { Animatable(if (presented || !motion) 1f else 0f) }
            LaunchedEffect(motion) {
                if (motion && !presented) reveal.animateTo(1f, tween(380, easing = ListenEase))
                else reveal.snapTo(1f)
                presented = true
            }
            Box(Modifier.align(Alignment.CenterEnd).padding(end = 24.dp).size(80.dp),
                contentAlignment = Alignment.Center) {
                covers.asReversed().forEachIndexed { index, track ->
                    val back = index != covers.lastIndex
                    key(track.cacheKey) {
                        Artwork(artwork(track), Modifier.size(if (back) 61.dp else 68.dp)
                            .graphicsLayer {
                                val fraction = reveal.value
                                alpha = fraction
                                rotationZ = (if (back) 14f else -7f) * fraction
                                translationX = (if (back) 14.dp else (-7).dp).toPx() * fraction
                                translationY = (if (back) (-4).dp else 1.dp).toPx() + 6.dp.toPx() * (1f - fraction)
                            }.shadow(7.dp, MaterialTheme.shapes.small), radius = 10.dp)
                    }
                }
            }
        }
    }
}

@Composable
internal fun SmartCollections(onSelect: (SmartLibrary) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val dark = LocalDarkTheme.current
    Column(Modifier.padding(horizontal = 20.dp)) {
        Text(stringResource(R.string.smart_picks),
            Modifier.padding(top = 15.dp, bottom = 10.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        Column(Modifier.clip(MaterialTheme.shapes.large).background(colors.surfaceContainer)) {
            SmartLibrary.entries.filter { it != SmartLibrary.ALL }.forEachIndexed { index, mode ->
                val (icon, detail, ink) = when (mode) {
                    SmartLibrary.FREQUENT -> Triple(Icons.Rounded.BarChart, R.string.smart_frequent_detail,
                        if (dark) Color(0xFFFF9DAB) else Color(0xFFD7375D))
                    SmartLibrary.REDISCOVER -> Triple(Icons.Rounded.History, R.string.smart_rediscover_detail,
                        if (dark) Color(0xFF79D5CC) else Color(0xFF027F79))
                    else -> Triple(Icons.Rounded.Shuffle, R.string.smart_random_detail, colors.primary)
                }
                if (index > 0) RowDivider(69.dp)
                val source = remember { MutableInteractionSource() }
                Row(Modifier.fillMaxWidth().testTag("smart_${mode.name}")
                    .clickable(source, indication = ripple(), role = Role.Button) { onSelect(mode) }
                    .padding(start = 15.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                    Box(Modifier.size(41.dp).pressFeedback(source, .92f)
                        .background(ink.copy(alpha = if (dark) .17f else .1f), MaterialTheme.shapes.medium),
                        contentAlignment = Alignment.Center) {
                        Icon(icon, null, Modifier.size(24.dp), ink)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(mode.label()), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(detail), Modifier.padding(top = 2.dp),
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp), colors.onSurfaceVariant)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SmartLibraryGuide(onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainer,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.smart_info), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, stringResource(R.string.close_panel)) }
            }
            listOf(R.string.listening_device to R.string.listening_since_install,
                R.string.smart_picks to R.string.smart_rediscover_hint).forEach { (title, body) ->
                Text(stringResource(title), Modifier.padding(top = 18.dp), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(body), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
