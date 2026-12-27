package io.github.nutea.anylisten.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.MaterialTheme
import androidx.core.graphics.get
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import io.github.nutea.anylisten.core.model.PlayerStyle
import io.github.nutea.anylisten.ui.rememberMotionEnabled
import io.github.nutea.anylisten.ui.theme.LocalDarkTheme
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class PlayerPalette(val top: Color, val bottom: Color) {
    companion object {
        val Fallback = PlayerPalette(Color(0xFF252936), Color(0xFF26374C))
    }
}

/** Sample a tiny software bitmap off the UI thread; prefer the lower cover's chromatic tones. */
internal fun samplePlayerPalette(file: File): PlayerPalette {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 64) sample *= 2
    val bitmap = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
        ?: return PlayerPalette.Fallback
    try {
        val weights = FloatArray(24)
        val hues = FloatArray(24)
        val saturations = FloatArray(24)
        var red = 0L; var green = 0L; var blue = 0L; var count = 0
        val hsv = FloatArray(3)
        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
            val pixel = bitmap[x, y]
            if (android.graphics.Color.alpha(pixel) < 128) continue
            red += android.graphics.Color.red(pixel); green += android.graphics.Color.green(pixel)
            blue += android.graphics.Color.blue(pixel); count++
            android.graphics.Color.colorToHSV(pixel, hsv)
            if (hsv[1] < .18f || hsv[2] < .15f) continue
            val bin = (hsv[0] / 15f).toInt().coerceIn(0, 23)
            val locationWeight = when {
                y > bitmap.height * .85f -> 15f
                y > bitmap.height * .55f -> 1f
                else -> .1f
            }
            val weight = hsv[1] * hsv[1] * hsv[2] * locationWeight
            weights[bin] += weight; hues[bin] += hsv[0] * weight; saturations[bin] += hsv[1] * weight
        }
        if (count == 0) return PlayerPalette.Fallback
        val average = Color((red / count).toInt(), (green / count).toInt(), (blue / count).toInt())
        val best = weights.indices.maxByOrNull { weights[it] } ?: 0
        val bottom = if (weights[best] > .5f) Color.hsv(hues[best] / weights[best],
            (saturations[best] / weights[best]).coerceIn(.3f, .78f), .36f)
        else lerp(average, Color.Black, .65f)
        return PlayerPalette(lerp(average, Color.Black, .58f), bottom)
    } finally { bitmap.recycle() }
}

@Composable
internal fun rememberPlayerPalette(image: Any?): PlayerPalette {
    val request = image as? ImageRequest
    val palette by produceState(PlayerPalette.Fallback, request?.memoryCacheKey?.key) {
        value = withContext(Dispatchers.IO) {
            (request?.data as? File)?.let { runCatching { samplePlayerPalette(it) }.getOrNull() }
                ?: PlayerPalette.Fallback
        }
    }
    return palette
}

@Composable
internal fun PlayerBackdrop(
    image: Any?, palette: PlayerPalette, style: PlayerStyle, pager: PagerState, wide: Boolean, onArtworkError: (Boolean) -> Unit,
) {
    val duration = if (rememberMotionEnabled()) 480 else 0
    val surface = MaterialTheme.colorScheme.surface
    val accent = if (style == PlayerStyle.CLASSIC) rememberCoverAccent(image, LocalDarkTheme.current) else palette.bottom
    val wash by animateColorAsState(accent, tween(duration), label = "Cover color")
    val top by animateColorAsState(palette.top, tween(duration), label = "Cover shadow")
    if (style == PlayerStyle.IMMERSIVE) {
        ImmersiveBackdrop(image, top, wash, pager, wide, onArtworkError)
        return
    }
    val dark = style.isDarkPlayer
    val base = if (dark) lerp(top, Color(0xFF090911), .74f) else surface
    // Keep the brightest area under the sleeve. Rebuild the gradient only when the
    // sampled color or viewport changes, independently of playback and waveform frames.
    Box(Modifier.fillMaxSize().drawWithCache {
        val focus = Offset(size.width * if (wide) .26f else .5f, size.height * if (wide) .48f else .32f)
        val light = Brush.radialGradient(
            0f to wash, .42f to lerp(wash, base, .18f), 1f to base,
            center = focus, radius = size.height * if (wide) 1.12f else .72f,
        )
        onDrawBehind { drawRect(light) }
    })
}

@Composable
private fun ImmersiveBackdrop(
    image: Any?, top: Color, bottom: Color, pager: PagerState, wide: Boolean, onArtworkError: (Boolean) -> Unit,
) {
    val shade = lerp(bottom, Color.Black, .36f)
    BoxWithConstraints(Modifier.fillMaxSize().testTag("immersive_background").background(bottom)) {
        val width = if (wide) minOf(maxWidth * .54f, maxWidth - 260.dp) else maxWidth
        // Reserve the lower controls on short phones too. Printed cover text should
        // dissolve before reaching the title or the lyric preview.
        val height = if (wide) maxHeight else minOf(maxWidth * 1.48f, maxHeight * .69f,
            (maxHeight - 266.dp).coerceAtLeast(maxHeight * .5f))
        Box(Modifier.width(width).height(height).graphicsLayer {
            // Darkness follows the user's finger, including an interrupted or reversed swipe.
            alpha = 1f - .93f * (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
        }) {
            if (image != null) AsyncImage(image, null, contentScale = ContentScale.Crop,
                onError = { onArtworkError(true) }, onSuccess = { onArtworkError(false) },
                modifier = Modifier.fillMaxSize().testTag("immersive_artwork"))
            if (wide) Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(
                .60f to Color.Transparent, 1f to bottom)))
        }
        // Share the top and bottom washes across both columns. The album's right edge
        // and the controls now meet at the exact same color in landscape.
        val header = lerp(top, Color.Black, .28f)
        val headerEnd = (90.dp / height).coerceIn(.14f, .26f)
        Box(Modifier.fillMaxWidth().height(height).background(Brush.verticalGradient(
            0f to header, headerEnd to header.copy(alpha = .87f), .4f to Color.Black.copy(alpha = .07f),
            .52f to Color.Black.copy(alpha = .07f), .84f to bottom.copy(alpha = .97f), 1f to bottom)))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(.72f to Color.Transparent, 1f to shade)))
    }
}
