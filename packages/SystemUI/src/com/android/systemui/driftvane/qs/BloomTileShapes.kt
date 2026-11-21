package com.android.systemui.driftvane.qs

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/**
 * bitDroid Bloom Quick Settings: every tile gets its own Bloom shape. Small (icon) tiles are
 * cookies, clovers, flowers, suns, scallops and squircles; wide tiles get leaf, petal, drop and
 * tab corners. Off, a tile rests as a soft calm shape; switching it on blooms it open (the
 * lobes grow and the shape turns a little) on a bouncy spring.
 */
private val ORDER = listOf(
    "internet", "bt", "cast", "dnd", "flashlight", "airplane", "rotation", "battery",
    "location", "hotspot", "dark", "night", "alarm", "screenrecord", "nfc", "qr_code_scanner",
    "color_correction", "inversion", "saver", "mictoggle", "cameratoggle", "wifi", "cell",
    "work", "controls", "wallet", "font_scaling", "reduce_brightness", "onehanded", "dream",
)

private fun familyOf(spec: String): Int {
    val i = ORDER.indexOf(spec)
    return if (i >= 0) i % 6 else (spec.hashCode() and 0x7fffffff) % 6
}

@Composable
fun rememberBloomTileShape(spec: String, active: Boolean, iconOnly: Boolean): Shape {
    val t by animateFloatAsState(
        if (active) 1f else 0f,
        spring(dampingRatio = 0.52f, stiffness = 360f),
        label = "bloomTileShape",
    )
    val family = remember(spec) { familyOf(spec) }
    // quantized so a spring frame only rebuilds the shape when it visibly changes
    val q = (t * 60f).toInt() / 60f
    return remember(family, iconOnly, q) { if (iconOnly) bloomIcon(family, q) else bloomWide(family, q) }
}

/** n lobes, depth a, plus how far the shape turns as it blooms. */
private data class Polar(val n: Int, val a: Float, val turn: Float)

private val POLARS = listOf(
    Polar(9, 0.11f, 20f),   // cookie
    Polar(4, 0.30f, 45f),   // clover
    Polar(12, 0.075f, 15f), // sun
    Polar(6, 0.19f, 30f),   // flower
    Polar(16, 0.05f, 11f),  // scallop
    Polar(0, 0f, 0f),       // squircle (superellipse)
)

private fun bloomIcon(family: Int, t: Float) = GenericShape { size, _ ->
    val cx = size.width / 2f
    val cy = size.height / 2f
    val r0 = min(size.width, size.height) / 2f
    val p = POLARS[family]
    val steps = 144
    if (p.n == 0) {
        // squircle: a soft circle off, a bold squircle on, turned 45 degrees halfway through
        val e = 2f + 2.6f * t
        val rot = (PI / 4 * (1f - t)).toFloat()
        for (i in 0..steps) {
            val th = (2 * PI * i / steps).toFloat()
            val c = cos(th); val s = sin(th)
            val x = r0 * sign(c) * abs(c).pow(2f / e)
            val y = r0 * sign(s) * abs(s).pow(2f / e)
            val rx = x * cos(rot) - y * sin(rot)
            val ry = x * sin(rot) + y * cos(rot)
            if (i == 0) moveTo(cx + rx, cy + ry) else lineTo(cx + rx, cy + ry)
        }
        close()
        return@GenericShape
    }
    // off: the lobes are a quarter deep (still clearly its own shape); on: full depth
    val a = p.a * (0.28f + 0.72f * t)
    val rot = (p.turn * t * PI / 180f).toFloat()
    for (i in 0..steps) {
        val th = (2 * PI * i / steps).toFloat()
        val r = r0 * (1f - a * (0.5f - 0.5f * cos(p.n * (th + rot))))
        val x = cx + r * cos(th)
        val y = cy + r * sin(th)
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/** Corner sizes (as a share of the tile's height) for wide tiles when on: tl, tr, br, bl. */
private val WIDE = listOf(
    floatArrayOf(0.50f, 0.16f, 0.50f, 0.16f), // leaf
    floatArrayOf(0.16f, 0.50f, 0.16f, 0.50f), // other leaf
    floatArrayOf(0.50f, 0.50f, 0.50f, 0.50f), // pill
    floatArrayOf(0.50f, 0.50f, 0.20f, 0.20f), // tab
    floatArrayOf(0.50f, 0.20f, 0.50f, 0.50f), // drop
    floatArrayOf(0.20f, 0.50f, 0.50f, 0.20f), // petal
)

private fun bloomWide(family: Int, t: Float) = GenericShape { size, _ ->
    val h = size.height
    val off = 0.30f
    val on = WIDE[family]
    fun c(i: Int) = CornerRadius(h * (off + (on[i] - off) * t).coerceAtMost(0.5f))
    addRoundRect(RoundRect(0f, 0f, size.width, h, c(0), c(1), c(2), c(3)))
}

private val TINTS = intArrayOf(
    android.R.color.system_accent1_200, android.R.color.system_accent3_200,
    android.R.color.system_accent2_200, android.R.color.system_accent1_100,
    android.R.color.system_accent3_100, android.R.color.system_accent2_100,
)

/** A switched-on tile's fill: one of six light tones of the wallpaper's palette, by tile. */
@Composable
fun bloomTileTint(spec: String): Color {
    val ctx = LocalContext.current
    val id = TINTS[familyOf(spec)]
    return remember(id, ctx.resources.configuration) {
        runCatching { Color(ctx.getColor(id)) }.getOrElse { Color(0xFFD0BCFF) }
    }
}
