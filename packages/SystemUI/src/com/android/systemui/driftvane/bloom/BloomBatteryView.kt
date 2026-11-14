/*
 * SPDX-FileCopyrightText: bitDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.driftvane.bloom

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.BatteryManager
import android.util.AttributeSet
import android.view.View

/**
 * bitDroid's own battery: a soft pill that fills with your charge, the percentage written inside,
 * a little bolt while charging and a red fill when low. Colors are set by the Bloom status bar.
 */
class BloomBatteryView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : View(context, attrs) {
    private var level = 100
    private var charging = false
    var fg = 0xFFFFFFFF.toInt()
        set(v) { if (field != v) { field = v; invalidate() } }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val rect = RectF()
    private val bolt = Path()
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = update(i)
    }

    private fun update(i: Intent?) {
        i ?: return
        val s = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 100) * 100 / s
        val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, 0)
        charging = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0 &&
            (st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL)
        contentDescription = "Battery $level percent" + if (charging) ", charging" else ""
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        update(context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED)))
    }

    override fun onDetachedFromWindow() {
        runCatching { context.unregisterReceiver(receiver) }
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        val h = minOf(height.toFloat(), 13f * d)
        val w = width.toFloat()
        val top = (height - h) / 2
        val r = h / 2
        val low = !charging && level <= 15
        // the pill, a faint track of the foreground color
        track.color = (fg and 0x00FFFFFF) or 0x55000000
        rect.set(0f, top, w, top + h)
        canvas.drawRoundRect(rect, r, r, track)
        // the charge, filling from the left
        fill.color = if (low) 0xFFF2B8B5.toInt() else if (charging) context.getColor(android.R.color.system_accent3_200) else fg
        canvas.save()
        canvas.clipRect(0f, top, w * level.coerceIn(4, 100) / 100f, top + h)
        canvas.drawRoundRect(rect, r, r, fill)
        canvas.restore()
        // the percentage, cut out of the fill so it reads on both halves
        text.textSize = h * 0.72f
        val lum = (android.graphics.Color.red(fill.color) * 0.3 + android.graphics.Color.green(fill.color) * 0.59 +
            android.graphics.Color.blue(fill.color) * 0.11)
        text.color = if (level >= 55) (if (lum > 140) 0xFF1D1B20.toInt() else 0xFFFFFFFF.toInt()) else fg
        val label = if (charging) "$level" else "$level"
        val tx = if (charging) w / 2 - h * 0.2f else w / 2
        canvas.drawText(label, tx, top + h / 2 - (text.descent() + text.ascent()) / 2, text)
        if (charging) {
            val bx = w / 2 + text.measureText(label) / 2 - h * 0.05f
            bolt.reset()
            bolt.moveTo(bx + h * 0.28f, top + h * 0.12f)
            bolt.lineTo(bx + h * 0.05f, top + h * 0.56f)
            bolt.lineTo(bx + h * 0.24f, top + h * 0.56f)
            bolt.lineTo(bx + h * 0.12f, top + h * 0.9f)
            bolt.lineTo(bx + h * 0.42f, top + h * 0.42f)
            bolt.lineTo(bx + h * 0.23f, top + h * 0.42f)
            bolt.close()
            canvas.drawPath(bolt, text)
        }
    }
}
