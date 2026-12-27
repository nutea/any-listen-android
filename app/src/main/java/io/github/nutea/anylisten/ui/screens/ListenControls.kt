package io.github.nutea.anylisten.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.semantics.contentDescription
import io.github.nutea.anylisten.ui.theme.LocalDarkTheme
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.nutea.anylisten.R
import io.github.nutea.anylisten.ui.ListenEase
import io.github.nutea.anylisten.ui.pressFeedback
import io.github.nutea.anylisten.ui.rememberMotionEnabled
import io.github.nutea.anylisten.ui.tickHaptic
import kotlin.math.roundToInt

@Composable
internal fun isShortLandscape(): Boolean = with(LocalConfiguration.current) {
    screenWidthDp >= 480 && screenHeightDp < 490
}

@Composable
internal fun PageHeading(
    title: String, modifier: Modifier = Modifier, subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val compact = isShortLandscape()
    val vertical = if (compact) 4.dp else 14.dp
    Row(modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = vertical, bottom = vertical)
        .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, Modifier.semantics { heading() }, style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineLarge)
            if (!subtitle.isNullOrBlank()) Text(subtitle, Modifier.padding(top = 3.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        actions()
    }
}

@Composable
internal fun DetailHeading(
    title: String, onBack: () -> Unit, backLabel: String = stringResource(R.string.back_to_library),
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, backLabel)
        }
        Text(title, Modifier.weight(1f).padding(horizontal = 4.dp).semantics { heading() },
            style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

/** The indicator slides independently of the label widths. Each option retains a full 48dp target. */
@Composable
internal fun ListenSegmentedControl(
    labels: List<String>, selected: Int, onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier, tags: List<String> = emptyList(), enabled: Boolean = true,
) {
    if (labels.isEmpty()) return
    val view = LocalView.current
    val colors = MaterialTheme.colorScheme
    val motion = rememberMotionEnabled()
    val thumb by animateFloatAsState(selected.toFloat(), tween(if (motion) 235 else 0, easing = ListenEase),
        label = "selected segment")
    val shape = RoundedCornerShape(13.dp)
    Box(modifier.fillMaxWidth()) {
        Box(Modifier.matchParentSize().padding(vertical = 4.dp).background(colors.surfaceVariant, shape))
        BoxWithConstraints(Modifier.matchParentSize().padding(horizontal = 3.dp, vertical = 7.dp)) {
            val step = constraints.maxWidth.toFloat() / labels.size
            Box(Modifier.offset { IntOffset((step * thumb).roundToInt(), 0) }
                .fillMaxHeight().fillMaxWidth(1f / labels.size)
                .shadow(2.dp, MaterialTheme.shapes.small)
                .background(if (LocalDarkTheme.current) colors.surfaceContainerHighest else colors.surfaceContainer))
        }
        Row(Modifier.fillMaxWidth().selectableGroup().height(IntrinsicSize.Min).padding(horizontal = 3.dp)) {
            labels.forEachIndexed { i, label ->
                val source = remember { MutableInteractionSource() }
                val tag = tags.getOrNull(i)
                val selectedOption = i == selected
                val ink by animateColorAsState(
                    when {
                        !enabled -> colors.onSurface.copy(alpha = .45f)
                        selectedOption -> colors.onSurface
                        else -> colors.onSurfaceVariant
                    }, tween(if (motion) 160 else 0), label = "segment ink",
                )
                Box(Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp)
                    .then(if (tag == null) Modifier else Modifier.testTag(tag))
                    .selectable(selectedOption, interactionSource = source, indication = null, enabled = enabled,
                        role = Role.Tab, onClick = { view.tickHaptic(); onSelect(i) })
                    .padding(horizontal = 3.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
                    Text(label, Modifier.pressFeedback(source), color = ink, textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelLarge.copy(lineBreak = LineBreak.Heading), fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
internal fun ListenSearchField(
    value: String, onChange: (String) -> Unit, hint: String,
    modifier: Modifier = Modifier, enabled: Boolean = true, onSubmit: () -> Unit = {},
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val colors = MaterialTheme.colorScheme
    val tint by animateColorAsState(if (focused) colors.primary else colors.onSurfaceVariant,
        tween(if (rememberMotionEnabled()) 165 else 0), label = "search focus")
    BasicTextField(
        value = value, onValueChange = onChange, enabled = enabled, singleLine = true,
        interactionSource = source, cursorBrush = SolidColor(colors.primary),
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit(); keyboard?.hide() }),
        modifier = modifier.fillMaxWidth().semantics { contentDescription = hint }
            .clip(MaterialTheme.shapes.medium).background(colors.surfaceVariant),
    ) { field ->
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Search, null, Modifier.size(21.dp), tint)
            Box(Modifier.weight(1f).padding(start = 9.dp, end = 8.dp, top = 9.dp, bottom = 9.dp)) {
                if (value.isEmpty()) Text(hint, color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                field()
            }
            if (value.isNotEmpty()) IconButton({ onChange("") }, enabled = enabled) {
                Box(Modifier.size(18.dp).background(colors.onSurfaceVariant, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.clear_search), Modifier.size(13.dp), colors.surface)
                }
            }
        }
    }
}

@Composable
internal fun RowDivider(inset: androidx.compose.ui.unit.Dp = 80.dp) {
    HorizontalDivider(Modifier.padding(start = inset, end = 20.dp), thickness = .5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .7f))
}
