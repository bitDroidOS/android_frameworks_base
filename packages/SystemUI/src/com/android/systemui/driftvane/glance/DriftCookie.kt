/*
 * Copyright (C) 2026 bitDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.driftvane.glance

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * bitDroid: the "cookie" look for the glance bar, its mini player and the lock screen player.
 * Album art in a scalloped Material You cookie shape, light tonal surfaces and a button group
 * whose neighbors squish out of the way when you press one. Every color comes from the
 * wallpaper's Material You palette.
 */

/** Material You tones for the cookie look (light surface, dark accents). */
internal data class CookieTones(
    val container: Color,
    val onContainer: Color,
    val tonal: Color,
    val onTonal: Color,
    val primary: Color,
    val onPrimary: Color,
)

/** bitDroid: Settings › Glance bar › Dark style. When on, the pills and players use deep tones. */
internal const val GLANCE_DARK_SETTING = "bitdroid_glance_dark"

@Composable
internal fun rememberGlanceDark(): Boolean {
    val context = LocalContext.current
    fun read() = android.provider.Settings.Secure.getInt(context.contentResolver, GLANCE_DARK_SETTING, 0) == 1
    var dark by remember { androidx.compose.runtime.mutableStateOf(read()) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        val observer = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { dark = read() }
        }
        context.contentResolver.registerContentObserver(
            android.provider.Settings.Secure.getUriFor(GLANCE_DARK_SETTING), false, observer)
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return dark
}

@Composable
internal fun cookieTones(): CookieTones {
    val context = LocalContext.current
    val conf = LocalConfiguration.current
    val dark = rememberGlanceDark()
    return remember(conf, dark) {
        fun g(id: Int, fb: Long) = runCatching { Color(context.getColor(id)) }.getOrElse { Color(fb) }
        if (dark) return@remember CookieTones(
            container = g(android.R.color.system_accent2_800, 0xFF332D41),
            onContainer = g(android.R.color.system_accent1_100, 0xFFEADDFF),
            tonal = g(android.R.color.system_accent1_700, 0xFF4F378B),
            onTonal = g(android.R.color.system_accent1_100, 0xFFEADDFF),
            primary = g(android.R.color.system_accent1_200, 0xFFD0BCFF),
            onPrimary = g(android.R.color.system_accent1_900, 0xFF21005D),
        )
        CookieTones(
            container = g(android.R.color.system_accent1_100, 0xFFEADDFF),
            onContainer = g(android.R.color.system_accent1_900, 0xFF21005D),
            tonal = g(android.R.color.system_accent1_200, 0xFFD0BCFF),
            onTonal = g(android.R.color.system_accent1_900, 0xFF21005D),
            primary = g(android.R.color.system_accent1_800, 0xFF381E72),
            onPrimary = g(android.R.color.system_accent1_100, 0xFFEADDFF),
        )
    }
}

/** A scalloped circle: the Material You "cookie". */
internal fun cookieShape(lobes: Int = 9, amp: Float = 0.08f) = GenericShape { size, _ ->
    val cx = size.width / 2f
    val cy = size.height / 2f
    val r = min(cx, cy) / (1f + amp)
    val n = 120
    for (i in 0..n) {
        val t = (2.0 * PI * i / n).toFloat()
        val rr = r * (1f + amp * cos(lobes * t))
        val x = cx + rr * cos(t)
        val y = cy + rr * sin(t)
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

internal val CookieShape = cookieShape()

/** Album art in the cookie shape. It turns slowly while music plays and holds still when paused. */
@Composable
internal fun CookieArt(
    art: ImageBitmap?,
    size: Dp,
    playing: Boolean,
    tones: CookieTones,
    modifier: Modifier = Modifier,
    spin: Boolean = true,
) {
    val tr = rememberInfiniteTransition(label = "cookieSpin")
    val turn by tr.animateFloat(0f, 360f, infiniteRepeatable(tween(14000, easing = LinearEasing)), label = "cookieTurn")
    val held = remember { Animatable(0f) }
    LaunchedEffect(playing) { if (!playing) held.snapTo(turn) }
    Box(
        modifier.size(size)
            .graphicsLayer { if (spin) rotationZ = if (playing) turn else held.value }
            .clip(CookieShape)
            .background(tones.tonal),
        contentAlignment = Alignment.Center,
    ) {
        if (art != null) {
            Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Icon(Icons.Filled.MusicNote, null, tint = tones.onTonal, modifier = Modifier.size(size * 0.45f))
        }
    }
}

/** Live position of the song, 0..1, moving on its own between the app's updates. */
@Composable
internal fun liveProgress(m: com.android.systemui.axdynamicbar.model.IslandEvent.Media): Float {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(m.isPlaying) { while (m.isPlaying) { now = SystemClock.elapsedRealtime(); delay(500) } }
    val pos = if (m.isPlaying && m.positionUpdateTime > 0L) {
        m.position + ((now - m.positionUpdateTime) * m.playbackSpeed).toLong()
    } else m.position
    return if (m.duration > 0L) (pos.toFloat() / m.duration).coerceIn(0f, 1f) else m.progress.coerceIn(0f, 1f)
}

/** A thin wavy progress line (the played part waves, the rest is a faint straight line). */
@Composable
internal fun CookieWave(progress: Float, playing: Boolean, color: Color, modifier: Modifier = Modifier) {
    val tr = rememberInfiniteTransition(label = "cookieWave")
    val phase by tr.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "cwp")
    val amp by animateFloatAsState(if (playing) 1f else 0f, tween(400), label = "cwa")
    Canvas(modifier) {
        val mid = size.height / 2f
        val end = size.width * progress
        val a = size.height * 0.32f * amp
        val stroke = (size.height * 0.34f).coerceAtLeast(1.5f)
        val path = Path()
        path.moveTo(0f, mid)
        var x = 0f
        while (x <= end) {
            path.lineTo(x, mid + a * sin(x / (size.height * 0.9f) + phase))
            x += 1.5f
        }
        drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round))
        if (end < size.width - stroke * 2) {
            drawLine(color.copy(alpha = 0.25f), Offset(end + stroke * 2, mid), Offset(size.width, mid), stroke, StrokeCap.Round)
        }
    }
}

/**
 * Previous, play / pause and next as one Material You button group. The button you press grows
 * and squishes, and the buttons next to it squeeze in to make room, then everything springs back.
 */
@Composable
internal fun CookieButtonGroup(
    playing: Boolean,
    tones: CookieTones,
    onPrev: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    small: Dp = 52.dp,
    wide: Dp = 100.dp,
    height: Dp = 60.dp,
) {
    var pressed by remember { mutableIntStateOf(-1) }
    fun target(i: Int, base: Dp): Dp = when {
        pressed == i -> base * 1.18f
        pressed >= 0 && abs(pressed - i) == 1 -> base * 0.82f
        else -> base
    }
    val bouncy = spring<Dp>(dampingRatio = 0.42f, stiffness = 620f)
    val w0 by animateDpAsState(target(0, small), bouncy, label = "cb0")
    val w1 by animateDpAsState(target(1, wide), bouncy, label = "cb1")
    val w2 by animateDpAsState(target(2, small), bouncy, label = "cb2")
    val playCorner by animateDpAsState(if (playing) 20.dp else height / 2, spring(dampingRatio = 0.5f, stiffness = 500f), label = "cbc")
    Row(
        modifier.height(height),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GroupButton(0, w0, small, small / 2, tones.tonal, pressed, { pressed = it }, onPrev) {
            Icon(Icons.Filled.SkipPrevious, "Previous", tint = tones.onTonal, modifier = Modifier.size(24.dp))
        }
        GroupButton(1, w1, height, playCorner, tones.primary, pressed, { pressed = it }, onToggle) {
            PlayPauseIcon(playing, tones.onPrimary, 28.dp)
        }
        GroupButton(2, w2, small, small / 2, tones.tonal, pressed, { pressed = it }, onNext) {
            Icon(Icons.Filled.SkipNext, "Next", tint = tones.onTonal, modifier = Modifier.size(24.dp))
        }
    }
}

@Composable
private fun GroupButton(
    index: Int,
    width: Dp,
    height: Dp,
    corner: Dp,
    color: Color,
    pressed: Int,
    setPressed: (Int) -> Unit,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val squashY by animateFloatAsState(
        if (pressed == index) 0.88f else 1f,
        spring(dampingRatio = 0.4f, stiffness = 650f),
        label = "gbs$index",
    )
    Box(
        Modifier.width(width).height(height)
            .graphicsLayer { scaleY = squashY }
            .clip(RoundedCornerShape(corner))
            .background(color)
            .pointerInput(onClick) {
                detectTapGestures(
                    onPress = {
                        setPressed(index)
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        tryAwaitRelease()
                        setPressed(-1)
                    },
                    onTap = { onClick() },
                )
            },
        contentAlignment = Alignment.Center,
    ) { content() }
}

/**
 * True when an app's icon is a one-color logo on a see-through background (what music apps give
 * the media controls). Those get drawn in a dark tone so they show up on the light pill; full
 * color icons are left as they are.
 */
internal fun isLogoGlyph(img: ImageBitmap): Boolean = runCatching {
    val bmp = img.asAndroidBitmap()
    val w = bmp.width
    val h = bmp.height
    if (w <= 0 || h <= 0) return@runCatching false
    var clear = 0
    var total = 0
    val step = maxOf(1, minOf(w, h) / 24)
    var y = 0
    while (y < h) {
        var x = 0
        while (x < w) {
            if ((bmp.getPixel(x, y) ushr 24) < 40) clear++
            total++
            x += step
        }
        y += step
    }
    total > 0 && clear.toFloat() / total > 0.4f
}.getOrDefault(false)
