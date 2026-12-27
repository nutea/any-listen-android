package io.github.nutea.anylisten.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/** The three built-in lists have permanent artwork, even before any songs have been saved. */
@Composable
internal fun CollectionArtwork(id: String, modifier: Modifier = Modifier) {
    val (start, end, glyph) = when (id) {
        "love" -> Triple(Color(0xFFFF938C), Color(0xFFE22360), Icons.Rounded.Favorite)
        "last_played" -> Triple(Color(0xFF5CCFD9), Color(0xFF1673BF), Icons.Rounded.History)
        else -> Triple(Color(0xFFA494FF), Color(0xFF5044CE), Icons.Rounded.LibraryMusic)
    }
    Box(modifier.aspectRatio(1f).clip(RoundedCornerShape(21))
        .background(Brush.linearGradient(listOf(start, end)))
        .drawWithCache {
            val origin = Offset(size.width * .72f, size.height * .92f)
            val stroke = Stroke(.65.dp.toPx())
            val sheen = Brush.radialGradient(listOf(Color.White.copy(.21f), Color.Transparent),
                Offset(size.width * .9f, 0f), size.width * .94f)
            onDrawBehind {
                drawRect(sheen)
                repeat(12) { i ->
                    drawCircle(Color.White.copy(alpha = .065f + i * .006f),
                        size.width * (.23f + i * .059f), origin, style = stroke)
                }
            }
        }, contentAlignment = Alignment.Center) {
        Icon(glyph, null, Modifier.fillMaxSize(if (id == "last_played") .48f else .43f), Color.White)
    }
}

/** A stack of curves catches the light like the edge of a record. Built once per size. */
internal fun Modifier.soundLines(ink: Color, strength: Float = 1f) = drawWithCache {
    val w = size.width
    val h = size.height
    val paths = List(24) { index ->
        val t = index / 23f
        Path().apply {
            moveTo(0f, h * (.78f - .16f * t))
            cubicTo(w * .27f, h * (1.08f - .92f * t), w * .4f, h * (.04f + .84f * t),
                w * .63f, h * (.6f - .13f * t))
            cubicTo(w * .8f, h * (1.06f - t), w * .88f, h * (.2f + .42f * t), w, h * (.11f + t * .55f))
        }
    }
    val stroke = Stroke(.9.dp.toPx())
    val brush = Brush.horizontalGradient(listOf(Color.Transparent, ink.copy(.22f), ink, ink.copy(.65f), ink.copy(0f)))
    onDrawBehind {
        paths.forEachIndexed { i, path ->
            drawPath(path, brush, alpha = (.15f + sin(PI * i / paths.size).toFloat() * .38f) * strength,
                style = stroke)
        }
    }
}
