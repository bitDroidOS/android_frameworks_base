/*
 * SPDX-FileCopyrightText: bitDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.driftvane.bloom

import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.BatteryManager
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * bitDroid Mood Cookie: a little cookie in the status bar that wears your battery. Full charge is
 * a 12-scallop cookie; it loses scallops as the battery drops, spins slowly while charging and
 * wobbles nervously under 15%.
 */
class MoodCookieView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : View(context, attrs) {
    private var level = 100
    private var charging = false
    private var phase = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = update(i)
    }

    private fun update(i: Intent?) {
        i ?: return
        val l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 100)
        val s = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        level = l * 100 / s
        val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, 0)
        charging = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0 &&
            (st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL)
        val nervous = !charging && level <= 15
        val wantAnim = charging || nervous
        anim.duration = if (nervous) 900L else 6000L
        if (wantAnim && !anim.isStarted) anim.start()
        if (!wantAnim && anim.isStarted) { anim.cancel(); phase = 0f }
        contentDescription = "Battery $level percent"
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        update(context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED)))
    }

    override fun onDetachedFromWindow() {
        runCatching { context.unregisterReceiver(receiver) }
        anim.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f * 0.92f
        val lobes = 3 + ceil(level / 100f * 9f).toInt().coerceIn(1, 9)
        val nervous = !charging && level <= 15
        val turn = when {
            charging -> phase * 2f * PI.toFloat()
            nervous -> (sin(phase * 2f * PI.toFloat() * 2f) * 0.22f)
            else -> 0f
        }
        val depth = if (nervous) 0.16f else 0.11f
        path.reset()
        val steps = lobes * 16
        for (k in 0..steps) {
            val t = k.toFloat() / steps * 2f * PI.toFloat()
            val rr = r * (1f + depth * cos(lobes * t)) / (1f + depth)
            val x = cx + rr * cos(t + turn)
            val y = cy + rr * sin(t + turn)
            if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        paint.color = when {
            nervous -> 0xFFF2B8B5.toInt()
            charging -> context.getColor(android.R.color.system_accent3_200)
            else -> context.getColor(android.R.color.system_accent1_200)
        }
        canvas.drawPath(path, paint)
        // a bite out of the cookie that grows as the battery drains
        val bite = (1f - level / 100f) * r * 0.9f
        if (bite > r * 0.08f) {
            paint.color = context.getColor(android.R.color.system_accent1_800)
            canvas.drawCircle(cx + r * 0.62f, cy - r * 0.62f, bite * 0.6f, paint)
        }
    }
}
