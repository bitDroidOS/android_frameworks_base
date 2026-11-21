/*
 * Copyright (C) 2026 bitDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.driftvane

import android.content.Context
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.sin

/**
 * bitDroid: plug in and a liquid wave rises up the screen to your battery level, with the
 * percentage and the time until full, then drains away. Green while charging, lilac when full.
 * Replaces the stock charging ripple (Settings: bitdroid_charge_wave, off by default).
 */
object BitChargeWave {
    private const val KEY = "bitdroid_charge_wave"
    private val main = Handler(Looper.getMainLooper())
    private var overlay: BitOverlay? = null

    @JvmStatic
    fun isEnabled(context: Context): Boolean =
        try {
            Settings.Secure.getInt(context.contentResolver, KEY, 0) == 1
        } catch (e: Exception) {
            false
        }

    @JvmStatic
    fun show(context: Context, level: Int) {
        main.post {
            if (overlay?.isShowing == true) return@post
            val o = BitOverlay(context, WindowManager.LayoutParams.TYPE_KEYGUARD_DIALOG, false, "bitDroid charging wave")
            overlay = o
            val bm = context.getSystemService(BatteryManager::class.java)
            val lvl = if (level in 0..100) level else (bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 0)
            val full = runCatching { bm?.computeChargeTimeRemaining() ?: -1L }.getOrDefault(-1L)
            o.show { Wave(lvl, full) { main.post { o.remove(); if (overlay === o) overlay = null } } }
        }
    }

    @Composable
    private fun Wave(level: Int, msToFull: Long, onDone: () -> Unit) {
        val context = LocalContext.current
        val isFull = level >= 100
        val top = if (isFull) sysColor(context, android.R.color.system_accent1_200, 0xFFD0BCFF) else sysColor(context, android.R.color.system_accent1_300, 0xFFB69DF8)
        val bottom = if (isFull) sysColor(context, android.R.color.system_accent1_600, 0xFF6750A4) else Color(0xFF19A7A0)
        val rise = remember { Animatable(0f) }
        val fade = remember { Animatable(0f) }
        val textIn = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            launch { fade.animateTo(1f, tween(250)) }
            launch { delay(250); textIn.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 300f)) }
            rise.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 40f))
            delay(1400)
            launch { textIn.animateTo(0f, tween(250)) }
            fade.animateTo(0f, tween(450))
            onDone()
        }
        val tr = rememberInfiniteTransition(label = "wave")
        val phase by tr.animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "ph")
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = fade.value }) {
            Canvas(Modifier.fillMaxSize()) {
                // dim the screen a little so the wave reads
                drawRect(Color.Black.copy(alpha = 0.55f))
                val target = level.coerceIn(4, 100) / 100f
                val surface = size.height * (1f - target * rise.value)
                val amp = size.width * 0.035f
                fun wave(shift: Float, a: Float): Path = Path().apply {
                    moveTo(0f, size.height)
                    lineTo(0f, surface)
                    var x = 0f
                    while (x <= size.width) {
                        lineTo(x, surface + a * sin(x / size.width * 2f * Math.PI.toFloat() * 1.3f + phase + shift))
                        x += 8f
                    }
                    lineTo(size.width, size.height)
                    close()
                }
                drawPath(wave(1.6f, amp * 0.8f), color = top.copy(alpha = 0.35f))
                drawPath(wave(0f, amp), brush = Brush.verticalGradient(listOf(top, bottom), startY = surface, endY = size.height))
                // a few bubbles rising inside the liquid
                for (i in 0 until 7) {
                    val bx = size.width * (0.12f + 0.13f * i)
                    val t = ((phase / (2 * Math.PI.toFloat())) + i * 0.17f) % 1f
                    val by = size.height - (size.height - surface) * t
                    if (by > surface + amp) drawCircle(Color.White.copy(alpha = 0.25f * (1f - t)), size.width * 0.012f, Offset(bx, by))
                }
                // bitDroid Bloom: a turning scalloped cookie blooms behind the percentage
                val bloomR = size.width * 0.34f * (0.6f + 0.4f * textIn.value.coerceIn(0f, 1f))
                val c0 = Offset(size.width / 2f, size.height / 2f)
                fun cookie(rad: Float, lobes: Int, turn: Float): Path = Path().apply {
                    val steps = lobes * 20
                    for (k in 0..steps) {
                        val tt = k.toFloat() / steps * 2f * Math.PI.toFloat()
                        val rr = rad * (1f + 0.08f * kotlin.math.cos(lobes * tt)) / 1.08f
                        val px = c0.x + rr * kotlin.math.cos(tt + turn)
                        val py = c0.y + rr * sin(tt + turn)
                        if (k == 0) moveTo(px, py) else lineTo(px, py)
                    }
                    close()
                }
                drawPath(cookie(bloomR * 1.12f, 12, -phase * 0.25f), color = top.copy(alpha = 0.28f * textIn.value.coerceIn(0f, 1f)))
                drawPath(cookie(bloomR, 9, phase * 0.4f), color = top.copy(alpha = 0.55f * textIn.value.coerceIn(0f, 1f)))
            }
            Column(
                Modifier.align(Alignment.Center).graphicsLayer {
                    alpha = textIn.value.coerceIn(0f, 1f)
                    val s = 0.8f + 0.2f * textIn.value
                    scaleX = s; scaleY = s
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("$level%", color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Light)
                Text(
                    when {
                        isFull -> "Fully charged"
                        msToFull > 0 -> "Charging · full in ${fmt(msToFull)}"
                        else -> "Charging"
                    },
                    color = Color.White.copy(alpha = 0.85f), fontSize = 16.sp, fontWeight = FontWeight.Medium,
                )
            }
        }
    }

    private fun fmt(ms: Long): String {
        val min = (ms / 60000L).coerceAtLeast(1L)
        return if (min >= 60) "${min / 60} h ${min % 60} min" else "$min min"
    }
}
