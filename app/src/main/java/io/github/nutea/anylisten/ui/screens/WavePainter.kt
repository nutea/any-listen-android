package io.github.nutea.anylisten.ui.screens

import android.graphics.Canvas
import androidx.core.graphics.withRotation
import androidx.core.graphics.withSave
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import io.github.nutea.anylisten.core.model.PlayerStyle
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

internal fun wavePainter(style: PlayerStyle, palette: PlayerPalette, preview: Boolean): WavePainter = when (style) {
    PlayerStyle.COSMIC_DUST -> Dust(palette, preview)
    PlayerStyle.PULSE_PARTICLES -> Particles(palette, preview)
    PlayerStyle.CRYSTAL_WAVE -> Crystal(palette, preview)
    PlayerStyle.SILK_RIBBON -> Silk(palette, preview)
    PlayerStyle.VINYL -> Record(palette, preview)
    PlayerStyle.ECHO_ARCS -> Echo(palette, preview)
    PlayerStyle.CLASSIC, PlayerStyle.IMMERSIVE -> error("No audio wave for $style")
}

/**
 * Native batched points/lines, in a 1000-unit square with its origin at the cover's center.
 * Each style owns just its own geometry. Paths, paint, shaders and point buffers are reused.
 */
internal abstract class WavePainter(
    palette: PlayerPalette,
    protected val preview: Boolean,
    val coverFraction: Float = .65f,
    val rotationDegrees: Float = 360f,
    val cornerPercent: Int = 50,
) {
    protected val pearl = lerp(palette.bottom, Color.White, .88f)
    protected val ice = lerp(palette.bottom, Color(0xFF8CECFF), .83f)
    protected val iris = lerp(palette.top, Color(0xFFB4A2FF), .82f)
    protected val peach = lerp(palette.bottom, Color(0xFFFFBD95), .88f)
    protected val rose = lerp(palette.bottom, Color(0xFFFF8ABD), .88f)
    protected val tint = lerp(palette.bottom, Color.White, .56f)
    protected val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val haze = RadialGradient(0f, 0f, 500f,
        intArrayOf(tint.toArgb(), tint.toArgb(), tint.copy(alpha = 0f).toArgb()),
        floatArrayOf(0f, .63f, 1f), Shader.TileMode.CLAMP)
    private val bevel = sweep(listOf(pearl, tint, palette.top, tint, pearl, palette.top, pearl))
    protected fun ink(shader: Shader, alpha: Float, width: Float = 0f): Paint {
        pen.shader = shader
        return paint(alpha, width)
    }

    protected fun ink(color: Color, alpha: Float, width: Float = 0f): Paint {
        pen.shader = null
        pen.color = color.toArgb()
        return paint(alpha, width)
    }

    private fun paint(alpha: Float, width: Float): Paint {
        pen.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
        pen.style = if (width == 0f) Paint.Style.FILL else Paint.Style.STROKE
        pen.strokeWidth = width
        return pen
    }

    protected fun sweep(colors: List<Color>) =
        SweepGradient(0f, 0f, IntArray(colors.size) { colors[it].toArgb() }, null)

    fun draw(canvas: Canvas, phase: Float, motion: WaveMotion) {
        canvas.drawCircle(0f, 0f, 500f, ink(haze, .16f + .17f * motion.level))
        render(canvas, phase, motion)
        val r = coverFraction * 500f + 1f
        val corner = r * cornerPercent / 50f
        canvas.drawRoundRect(-r, -r, r, r, corner, corner, ink(bevel, .7f, if (preview) 6f else 2f))
    }

    protected abstract fun render(canvas: Canvas, phase: Float, motion: WaveMotion)
}

/** Four sheets of stars with different angular velocities and radial inertia. */
private class Dust(palette: PlayerPalette, preview: Boolean) : WavePainter(palette, preview) {
    private val field = sweep(listOf(pearl, iris, ice, pearl, peach, tint, pearl))
    private val seed = Random(8471)
    private val layers = Array(4) { layer ->
        val count = (if (preview) 96 else 790) / (layer + 1)
        FloatArray(count * 2).also { points ->
            repeat(count) { i ->
                val a = seed.nextFloat() * TURN
                val drift = seed.nextFloat()
                val belt = .56f + .23f * cos(a * 3f + layer) + .20f * sin(a * 5f)
                val r = 326f + drift * drift * (32f + 78f * belt)
                points[2 * i] = cos(a) * r
                points[2 * i + 1] = sin(a) * r
            }
        }
    }

    override fun render(canvas: Canvas, phase: Float, motion: WaveMotion) {
        for (i in layers.indices) {
            canvas.withRotation(phase * (i + 1) * 360f / TURN * if (i % 2 == 0) 1f else -1f) {
                val spread = 1f + motion.level * .027f * (i + 1)
                canvas.scale(spread, spread)
                val alpha = .48f + i * .11f + .14f * sin(phase * (8 + i) + i * 2f)
                val width = if (preview) 5f + i * 2f else 1.7f + i * 1.27f
                // The smallest stars cover just one or two pixels. A square point avoids
                // tessellating thousands of tiny circles while the foreground stays round.
                pen.strokeCap = if (!preview && i < 2) Paint.Cap.BUTT else Paint.Cap.ROUND
                canvas.drawPoints(layers[i], ink(field, alpha, width))
                if (i == 3) {
                    repeat(10) { index ->
                        val x = layers[i][index * 2]
                        val y = layers[i][index * 2 + 1]
                        val glint = (.5f + .5f * sin(phase * 19f + index * 2f))
                        val radius = 3f + 11f * glint + motion.pulse * 6f
                        val light = ink(pearl, .25f + glint * .75f, if (preview) 5f else 2f)
                        canvas.drawLine(x - radius, y, x + radius, y, light)
                        canvas.drawLine(x, y - radius, x, y + radius, light)
                    }
                }
            }
        }
    }
}

/** Each row of points follows the lead row a little later, like ripples leaving the cover. */
private class Particles(palette: PlayerPalette, preview: Boolean) : WavePainter(palette, preview) {
    private val light = sweep(listOf(peach, pearl, tint, pearl, peach))
    private val count = if (preview) 44 else 96
    private val points = FloatArray(count * 2)
    private val x = FloatArray(count) { cos(it * TURN / count) }
    private val y = FloatArray(count) { sin(it * TURN / count) }
    private val spray = FloatArray(24 * 2)

    override fun render(canvas: Canvas, phase: Float, motion: WaveMotion) {
        repeat(4) { band ->
            val delay = band * .35f
            val energy = if (band == 0) motion.level else motion.echo(band * .13f)
            for (i in 0 until count) {
                val a = i * TURN / count
                val lobe = .5f + .27f * sin(a * 4f + phase * 16f - delay) +
                    .14f * sin(a * 9f - phase * 23f + delay) + .09f * cos(a * 15f + phase * 11f)
                val r = 349f + band * 19f + (32f + energy * 49f) * lobe + 9f * motion.pulse
                points[i * 2] = r * x[i]
                points[i * 2 + 1] = r * y[i]
            }
            val width = (if (preview) 24f else 12f) * (1f - band * .20f) + motion.peak * 2f
            canvas.drawPoints(points, ink(light, .98f - band * .27f, width))
        }
        if (preview || motion.peak < .01f) return
        // Transients send a handful of particles through and beyond the main dotted ring.
        repeat(3) { group ->
            val progress = (phase / TURN * 31f + group / 3f) % 1f
            repeat(spray.size / 2) { i ->
                val a = i * 2.4f + group + phase
                val radius = 373f + 85f * progress + 24f * sin(18f * a)
                spray[i * 2] = cos(a) * radius
                spray[i * 2 + 1] = sin(a) * radius
            }
            val spark = (motion.peak * .52f + motion.pulse * .4f) * (1f - progress)
            canvas.drawPoints(spray, ink(pearl, spark, 5f - progress * 2f))
        }
    }
}

private class Crystal(palette: PlayerPalette, preview: Boolean) : WavePainter(palette, preview) {
    private val glass = sweep(listOf(ice, pearl, iris, rose, peach, pearl, ice))
    private val count = if (preview) 24 else 56
    private val crowns = Path()
    private val faces = Path()
    private val shards = Path()

    override fun render(canvas: Canvas, phase: Float, motion: WaveMotion) {
        crowns.rewind()
        faces.rewind()
        shards.rewind()
        val step = TURN / count
        val turn = phase
        repeat(count) { i ->
            val a = i * step + turn
            val wave = .52f + .29f * sin(a * 5f + phase * 11f) + .18f * sin(a * 9f - phase * 18f)
            val r = 358f + (27f + 60f * motion.level) * wave
            val ax = cos(a) * 339f
            val ay = sin(a) * 339f
            val bx = cos(a + step * .64f) * r
            val by = sin(a + step * .64f) * r
            crowns.moveTo(ax, ay)
            crowns.lineTo(bx, by)
            crowns.lineTo(cos(a + step) * 339f, sin(a + step) * 339f)
            crowns.close()
            faces.moveTo(ax, ay)
            faces.lineTo(bx, by)
            faces.lineTo(cos(a + step * .47f) * 341f, sin(a + step * .47f) * 341f)
            faces.close()
            if (i % 4 == 1) {
                val distance = 422f + 28f * sin(i * 7f + phase * 6f) + motion.peak * 12f
                val x = cos(a) * distance
                val y = sin(a) * distance
                val dx = cos(i + phase * 3f) * (10f + wave * 13f)
                val dy = sin(i + phase * 3f) * (10f + wave * 13f)
                shards.moveTo(x + dx, y + dy)
                shards.lineTo(x - dy * .45f, y + dx * .45f)
                shards.lineTo(x - dx, y - dy)
                shards.close()
            }
        }
        canvas.drawPath(crowns, ink(glass, .21f + motion.level * .24f))
        canvas.drawPath(faces, ink(glass, .70f))
        canvas.drawPath(crowns, ink(glass, .8f, if (preview) 4f else 1.7f))
        canvas.drawPath(shards, ink(glass, .28f + motion.peak * .4f))
        canvas.drawPath(shards, ink(glass, .78f, if (preview) 3f else 1.5f))
    }
}

/** Two travelling edges form each translucent silk fold. Crossings reveal the layers below. */
private class Silk(palette: PlayerPalette, preview: Boolean) :
    WavePainter(palette, preview, coverFraction = .62f, rotationDegrees = 0f) {
    private val count = if (preview) 72 else 128
    private val x = FloatArray(count) { cos(it * TURN / count) }
    private val y = FloatArray(count) { sin(it * TURN / count) }
    private val ribbon = Path()
    private val edge = Path()
    private val radius = FloatArray(count)
    private val thread = Path()
    private val threads = arrayOf(
        sweep(listOf(iris, ice, pearl, iris, ice, iris)),
        sweep(listOf(rose, iris, ice, tint, iris, rose)),
        sweep(listOf(peach, rose, iris, ice, pearl, rose, peach)),
    )

    // Consecutive segments of these smooth curves meet at very shallow angles.
    // Miter joins avoid adding a round cap at each vertex of every changing thread.
    init { pen.strokeJoin = Paint.Join.MITER }

    override fun render(canvas: Canvas, phase: Float, motion: WaveMotion) {
        for (layer in threads.indices) {
            ribbon.rewind()
            edge.rewind()
            val t = phase * (8 + layer * 3) + layer * 2.1f
            val energy = if (layer == 0) motion.level else motion.echo(.12f * layer)
            for (i in 0 until count) {
                val a = i * TURN / count
                val billow = .55f + .27f * sin(3f * a + t) + .18f * sin(2f * a - phase * 7f + layer)
                val r = 350f + (79f + energy * 53f) * billow
                radius[i] = r
                if (i == 0) edge.moveTo(r, 0f) else edge.lineTo(x[i] * r, y[i] * r)
            }
            edge.close()
            ribbon.addPath(edge)
            for (i in count - 1 downTo 0) {
                val a = i * TURN / count
                val r = 334f + (26f + 18f * energy) * sin(4f * a - t) + 13f * cos(2f * a + t)
                if (i == count - 1) ribbon.moveTo(x[i] * r, y[i] * r)
                else ribbon.lineTo(x[i] * r, y[i] * r)
            }
            ribbon.close()
            canvas.withRotation(phase * (layer - 1) * 360f / TURN) {
                canvas.drawPath(ribbon, ink(threads[layer], .27f + .09f * motion.peak))
                if (!preview) {
                    // Fine threads converge at creases. Their increasing opacity rounds the fold.
                    repeat(3) { pass ->
                        thread.rewind()
                        val depth = .07f * (pass + 1) * (pass + 1)
                        repeat(count) { i ->
                            val r = radius[i] - (radius[i] - 329f) * depth
                            if (i == 0) thread.moveTo(r, 0f) else thread.lineTo(x[i] * r, y[i] * r)
                        }
                        thread.close()
                        canvas.drawPath(thread, ink(threads[layer], .54f - .16f * pass, 2.5f + pass))
                    }
                }
                canvas.drawPath(ribbon, ink(threads[layer], .27f, if (preview) 9f else 4f))
                canvas.drawPath(edge, ink(threads[layer], .9f, if (preview) 7f else 2f))
            }
        }
    }
}

private class Record(palette: PlayerPalette, preview: Boolean) :
    WavePainter(palette, preview, coverFraction = .53f, rotationDegrees = 720f) {
    private val vinyl = Color(0xFF0B0C10)
    private val grooves = Path().apply {
        val steps = if (preview) 9 else 35
        repeat(steps) { i ->
            if (i % 9 != 7) addCircle(0f, 0f, 300f + 135f * i / steps, Path.Direction.CW)
        }
    }
    private val clear = Color.Transparent.toArgb()
    private val reflection = SweepGradient(0f, 0f,
        intArrayOf(clear, clear, tint.toArgb(), pearl.toArgb(), ice.toArgb(), clear, clear,
            tint.toArgb(), pearl.toArgb(), peach.toArgb(), clear, clear),
        floatArrayOf(0f, .08f, .17f, .20f, .25f, .34f, .58f, .67f, .70f, .75f, .84f, 1f))
    private val rim = sweep(listOf(peach, tint, pearl, tint, pearl, peach))
    private val label = LinearGradient(-211f, -161f, 211f, 161f, iris.toArgb(), ice.toArgb(), Shader.TileMode.CLAMP)

    override fun render(canvas: Canvas, phase: Float, motion: WaveMotion) {
        canvas.drawCircle(0f, 0f, 461f, ink(Color.Black, .28f))
        canvas.drawCircle(0f, 0f, 452f, ink(vinyl, 1f))
        canvas.drawCircle(0f, 0f, 450f, ink(rim, .72f, if (preview) 6f else 2f))
        canvas.drawCircle(0f, 0f, 441f, ink(tint, .26f, 3f))
        canvas.drawPath(grooves, ink(tint, .18f, if (preview) 5f else 1.6f))
        canvas.withRotation(-20f + sin(phase * 5f) * 13f + motion.level * 7f) {
            canvas.drawCircle(0f, 0f, 363f, ink(reflection, .24f + motion.level * .25f, 155f))
            canvas.drawPath(grooves, ink(reflection, .45f + motion.peak * .25f, if (preview) 6f else 1.7f))
            canvas.drawCircle(0f, 0f, 280f, ink(reflection, .48f, 5f))
        }
        // Short specular streaks moving with the platter, with peaks catching the bevel.
        val spin = phase * rotationDegrees / TURN
        canvas.drawArc(-436f, -436f, 436f, 436f, spin, 23f, false, ink(pearl, .38f, 2f))
        canvas.drawArc(-295f, -295f, 295f, 295f, spin + 130f, 32f, false, ink(pearl, .38f, 3f))
        canvas.drawCircle(0f, 0f, 453f + 18f * motion.level,
            ink(rim, .18f + motion.pulse * .74f, if (preview) 8f else 3f))
        canvas.withRotation(spin) {
            canvas.drawCircle(0f, 0f, 265f, ink(label, 1f))
            canvas.drawCircle(0f, 0f, 243f, ink(vinyl, .32f, 2f))
            canvas.drawCircle(0f, 0f, 109f, ink(pearl, .47f, 3f))
            canvas.drawCircle(0f, 0f, 38f, ink(pearl, .82f))
            canvas.drawCircle(0f, 0f, 25f, ink(vinyl, 1f))
        }
    }
}

/** Amplitude history radiates in two directions along a rounded square. */
private class Echo(palette: PlayerPalette, preview: Boolean) :
    WavePainter(palette, preview, coverFraction = .59f, rotationDegrees = 0f, cornerPercent = 18) {
    private val count = if (preview) 48 else 106
    private val bars = FloatArray(count * 4)
    private val afterglow = FloatArray(count * 2)
    private val normalX = FloatArray(count)
    private val normalY = FloatArray(count)
    private val light = sweep(listOf(ice, pearl, iris, ice, pearl, tint, ice))

    init {
        // Walk the right half from top to bottom at constant spacing, including the two arcs.
        val corner = 78f
        val edge = 244f
        val arc = corner * TURN / 4f
        repeat(count) { i ->
            val d = (4f * edge + 2f * arc) * (i + .5f) / count
            val lower = d >= 2f * edge + arc
            val along = if (lower) 4f * edge + 2f * arc - d else d
            val a = ((along - edge) / arc).coerceIn(0f, 1f) * TURN / 4f
            val sign = if (lower) 1f else -1f
            normalX[i] = sin(a)
            normalY[i] = cos(a) * sign
            bars[i * 4] = minOf(along, edge) + corner * normalX[i]
            bars[i * 4 + 1] = minOf(edge, 2f * edge + arc - along) * sign + corner * normalY[i]
        }
    }

    override fun render(canvas: Canvas, phase: Float, motion: WaveMotion) {
        canvas.withSave {
            repeat(2) { side ->
                for (i in 0 until count) {
                    val t = (i + .5f) / count
                    val history = motion.echo(t)
                    val ripple = .5f + .5f * sin(t * TURN * 5f - phase * 19f + side)
                    val length = 20f + ripple * 22f + history * (48f + 38f * ripple) + 8f * motion.pulse
                    val x = bars[i * 4] + normalX[i] * length
                    val y = bars[i * 4 + 1] + normalY[i] * length
                    bars[i * 4 + 2] = x
                    bars[i * 4 + 3] = y
                    afterglow[2 * i] = x + normalX[i] * 22f
                    afterglow[2 * i + 1] = y + normalY[i] * 22f
                }
                canvas.drawLines(bars, ink(light, .82f + motion.peak * .16f, if (preview) 15f else 6.5f))
                canvas.drawPoints(afterglow, ink(light, .36f + motion.level * .3f, if (preview) 10f else 5f))
                canvas.scale(-1f, 1f)
            }
        }
    }
}
