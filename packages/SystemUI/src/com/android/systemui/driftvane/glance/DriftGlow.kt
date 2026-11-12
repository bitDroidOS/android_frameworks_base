/*
 * SPDX-FileCopyrightText: bitDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.driftvane.glance

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** bitDroid Glow colors (same as the default wallpaper and the setup screens). */
internal object Glow {
    val Ink = Color(0xFF0B0A10)
    val Violet = Color(0xFF5B3FC8)
    val Teal = Color(0xFF0F5C63)
    val Plum = Color(0xFF5A2346)
    val Lilac = Color(0xFFEADDFF)
    val OnLilac = Color(0xFF21005D)
}

/**
 * An always-moving Glow background: opaque ink with three soft color blobs that slowly orbit
 * and breathe. [tint] (e.g. the album art color) pulls the violet blob toward it. [energy]
 * speeds it up and brightens it (e.g. while music plays).
 */
@Composable
internal fun GlowBackground(
    modifier: Modifier = Modifier,
    tint: Color? = null,
    energy: Float = 1f,
) {
    val e by animateFloatAsState(energy, tween(900), label = "glowEnergy")
    val tr = rememberInfiniteTransition("glow")
    val a by tr.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(14000, easing = LinearEasing)), label = "a")
    val b by tr.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "b")
    val br by tr.animateFloat(0.85f, 1.15f, infiniteRepeatable(tween(3200), RepeatMode.Reverse), label = "breathe")
    val violet = if (tint != null) lerp(Glow.Violet, tint, 0.55f) else Glow.Violet
    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val r = max(w, h)
        drawRect(Glow.Ink)
        fun blob(cx: Float, cy: Float, rad: Float, c: Color, alpha: Float) {
            drawCircle(
                Brush.radialGradient(listOf(c.copy(alpha = alpha), c.copy(alpha = 0f)), Offset(cx, cy), rad),
                rad, Offset(cx, cy),
            )
        }
        val k = 0.75f + 0.25f * e
        blob(w * (0.22f + 0.16f * cos(a)), h * (0.25f + 0.35f * sin(a)), r * 0.75f * br, violet, 0.85f * k)
        blob(w * (0.82f + 0.12f * cos(b + 2f)), h * (0.75f + 0.3f * sin(b)), r * 0.65f * (2f - br), Glow.Teal, 0.9f * k)
        blob(w * (0.55f + 0.25f * sin(a * 2f)), h * (0.5f + 0.25f * cos(b)), r * 0.45f, Glow.Plum, 0.7f * k)
    }
}

/** Squishes when pressed, springs back with a little bounce, and ticks on tap. */
internal fun Modifier.bouncyClick(enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val s by animateFloatAsState(
        if (pressed) 0.84f else 1f,
        spring(dampingRatio = 0.42f, stiffness = 600f),
        label = "bouncy",
    )
    this.graphicsLayer { scaleX = s; scaleY = s }
        .clickable(source, indication = null, enabled = enabled) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }
}
