/*
 * Copyright (C) 2026 bitDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.shared.clocks.view

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.util.Calendar
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * bitDroid lock screen clock styles (Settings.System "bitdroid_clock_style", 0 = the stock clock).
 * Each one is drawn straight onto the clock's canvas in your Material You colors, so they all
 * fit wherever the normal big clock sits. On the always-on display every style turns into a
 * thin white clock so nothing burns in.
 */
internal object BitClockStyles {
    const val COUNT = 22

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()

    private fun col(ctx: Context, id: Int, fallback: Int): Int =
        runCatching { ctx.getColor(id) }.getOrDefault(fallback)

    private fun face(weight: Int, family: Typeface = Typeface.DEFAULT, italic: Boolean = false): Typeface =
        runCatching { Typeface.create(family, weight, italic) }.getOrDefault(Typeface.DEFAULT_BOLD)

    /** Text size so [text] fits inside w × h. */
    private fun fit(text: String, w: Float, h: Float): Float {
        p.textSize = 100f
        val tw = p.measureText(text).coerceAtLeast(1f)
        return min(100f * w / tw, h * 0.9f)
    }

    private fun centerText(c: Canvas, text: String, cx: Float, cy: Float) {
        val fm = p.fontMetrics
        p.textAlign = Paint.Align.CENTER
        c.drawText(text, cx, cy - (fm.ascent + fm.descent) / 2f, p)
    }

    private val ones = arrayOf("", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine",
        "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen")
    private val tens = arrayOf("", "", "twenty", "thirty", "forty", "fifty")
    private fun words(n: Int): String = when {
        n == 0 -> "o'clock"
        n < 10 -> "oh " + ones[n]
        n < 20 -> ones[n]
        n % 10 == 0 -> tens[n / 10]
        else -> tens[n / 10] + "-" + ones[n % 10]
    }

    // 5×7 dot-matrix digits, one row per string
    private val dots = arrayOf(
        arrayOf("01110","10001","10011","10101","11001","10001","01110"),
        arrayOf("00100","01100","00100","00100","00100","00100","01110"),
        arrayOf("01110","10001","00001","00010","00100","01000","11111"),
        arrayOf("11110","00001","00001","01110","00001","00001","11110"),
        arrayOf("00010","00110","01010","10010","11111","00010","00010"),
        arrayOf("11111","10000","11110","00001","00001","10001","01110"),
        arrayOf("00110","01000","10000","11110","10001","10001","01110"),
        arrayOf("11111","00001","00010","00100","01000","01000","01000"),
        arrayOf("01110","10001","10001","01110","10001","10001","01110"),
        arrayOf("01110","10001","10001","01111","00001","00010","01100"),
    )

    fun draw(c: Canvas, ctx: Context, style: Int, w: Float, h: Float, dozing: Boolean, is24: Boolean) {
        if (w <= 0f || h <= 0f) return
        val cal = Calendar.getInstance()
        val hr24 = cal.get(Calendar.HOUR_OF_DAY)
        val hr = if (is24) hr24 else (cal.get(Calendar.HOUR).let { if (it == 0) 12 else it })
        val mn = cal.get(Calendar.MINUTE)
        val hs = if (is24) "%02d".format(hr) else hr.toString()
        val ms = "%02d".format(mn)
        val time = "$hs:$ms"
        val cx = w / 2f
        val cy = h / 2f

        val a1 = col(ctx, android.R.color.system_accent1_200, 0xFFC7BFFF.toInt())
        val a1d = col(ctx, android.R.color.system_accent1_900, 0xFF20185A.toInt())
        val a2 = col(ctx, android.R.color.system_accent2_200, 0xFFCCC2DC.toInt())
        val a3 = col(ctx, android.R.color.system_accent3_200, 0xFFEFB8C8.toInt())
        val a3d = col(ctx, android.R.color.system_accent3_900, 0xFF31111D.toInt())
        val n1 = col(ctx, android.R.color.system_neutral1_800, 0xFF303034.toInt())
        val white = 0xFFFFFFFF.toInt()

        p.reset(); p.isAntiAlias = true
        p.shader = null; p.maskFilter = null; p.clearShadowLayer()

        // always-on display: one thin white clock for every style
        if (dozing) {
            p.typeface = face(200); p.color = white
            p.textSize = fit(time, w * 0.9f, h); centerText(c, time, cx, cy); return
        }

        when (style) {
            1 -> { p.typeface = face(900); p.color = a1; p.textSize = fit(time, w * 0.95f, h); centerText(c, time, cx, cy) }
            2 -> { p.typeface = face(100); p.color = white; p.textSize = fit(time, w * 0.95f, h); centerText(c, time, cx, cy) }
            3 -> { // stacked
                p.typeface = face(850); val s = fit("00", w * 0.6f, h / 2f)
                p.textSize = s; p.color = white; centerText(c, hs.padStart(2, '0'), cx, cy - h * 0.22f)
                p.color = a3; centerText(c, ms, cx, cy + h * 0.22f)
            }
            4, 20 -> { // cookie / mood cookie
                val r = min(w, h) * (if (style == 4) 0.46f else 0.3f)
                val bx = if (style == 4) cx else cx - w * 0.28f
                path.reset()
                val lobes = if (style == 4) 9 else 5
                for (i in 0..lobes * 20) {
                    val t = i / (lobes * 20f) * 2f * Math.PI.toFloat()
                    val rr = r * (1f + 0.07f * cos(lobes * t))
                    val x = bx + rr * cos(t); val y = cy + rr * sin(t)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                p.color = if (style == 4) a1 else a3; c.drawPath(path, p)
                p.typeface = face(900)
                if (style == 4) { p.color = a1d; p.textSize = fit(time, r * 1.5f, r); centerText(c, time, cx, cy) }
                else { p.color = white; p.textSize = fit(time, w * 0.55f, h * 0.6f); centerText(c, time, cx + w * 0.18f, cy) }
            }
            5 -> { // pill
                p.typeface = face(900); p.textSize = fit(time, w * 0.7f, h * 0.55f)
                val tw = p.measureText(time); val th = p.textSize
                rect.set(cx - tw / 2 - th * 0.45f, cy - th * 0.68f, cx + tw / 2 + th * 0.45f, cy + th * 0.68f)
                p.color = a2; c.drawRoundRect(rect, rect.height() / 2, rect.height() / 2, p)
                p.color = n1; centerText(c, time, cx, cy)
            }
            6 -> { // analog
                val r = min(w, h) * 0.46f
                p.color = n1; c.drawCircle(cx, cy, r, p)
                p.strokeCap = Paint.Cap.ROUND; p.style = Paint.Style.STROKE
                val ha = ((hr24 % 12) + mn / 60f) / 12f * 2f * Math.PI.toFloat() - Math.PI.toFloat() / 2f
                val ma = mn / 60f * 2f * Math.PI.toFloat() - Math.PI.toFloat() / 2f
                p.strokeWidth = r * 0.09f; p.color = a3
                c.drawLine(cx, cy, cx + r * 0.5f * cos(ha), cy + r * 0.5f * sin(ha), p)
                p.strokeWidth = r * 0.06f; p.color = a1
                c.drawLine(cx, cy, cx + r * 0.78f * cos(ma), cy + r * 0.78f * sin(ma), p)
                p.style = Paint.Style.FILL; p.color = white; c.drawCircle(cx, cy, r * 0.06f, p)
            }
            7 -> { // words
                val h1 = if (is24 && hr24 == 0) "midnight" else ones.getOrElse(hr) { hr.toString() }.ifEmpty { "twelve" }
                val m1 = words(mn)
                p.typeface = face(300); p.color = white
                p.textSize = fit(m1, w * 0.9f, h / 2.2f).coerceAtMost(fit(h1, w * 0.9f, h / 2.2f))
                p.textAlign = Paint.Align.LEFT
                val x = w * 0.06f
                c.drawText(h1, x, cy - h * 0.04f, p)
                p.typeface = face(900); p.color = a3
                c.drawText(m1, x, cy + p.textSize * 0.95f, p)
            }
            8 -> { // neon
                p.typeface = Typeface.MONOSPACE; p.color = a1
                p.textSize = fit(time, w * 0.9f, h)
                p.setShadowLayer(p.textSize * 0.18f, 0f, 0f, a1); centerText(c, time, cx, cy); p.clearShadowLayer()
            }
            9 -> { p.typeface = face(400, Typeface.SERIF, true); p.color = white; p.textSize = fit(time, w * 0.9f, h); centerText(c, time, cx, cy) }
            10 -> { p.typeface = face(900); p.style = Paint.Style.STROKE; p.color = white
                p.textSize = fit(time, w * 0.95f, h); p.strokeWidth = p.textSize * 0.025f; centerText(c, time, cx, cy) }
            11 -> { p.typeface = face(900); p.textSize = fit(time, w * 0.95f, h)
                p.shader = LinearGradient(0f, 0f, w, 0f, intArrayOf(a3, a1, a2), null, Shader.TileMode.CLAMP)
                centerText(c, time, cx, cy); p.shader = null }
            12 -> { // flip cards
                val digits = time.replace(":", "")
                val n = digits.length
                val gap = w * 0.025f
                val cw = min((w * 0.92f - gap * (n - 1)) / n, h * 0.62f)
                val ch = cw * 1.42f
                var x = cx - (cw * n + gap * (n - 1)) / 2f
                p.typeface = face(800)
                for (d in digits) {
                    rect.set(x, cy - ch / 2, x + cw, cy + ch / 2)
                    p.color = n1; c.drawRoundRect(rect, cw * 0.18f, cw * 0.18f, p)
                    p.color = 0x33000000; c.drawRect(x, cy - 1.5f, x + cw, cy + 1.5f, p)
                    p.color = white; p.textSize = ch * 0.72f; centerText(c, d.toString(), x + cw / 2, cy)
                    x += cw + gap
                }
            }
            13 -> { // dot matrix
                val chars = time
                val cols = chars.sumOf { if (it == ':') 2 else 6 } - 1
                val cell = min(w * 0.92f / cols, h * 0.8f / 7f)
                var x = cx - cols * cell / 2f
                val top = cy - 3.5f * cell
                for (ch in chars) {
                    if (ch == ':') {
                        p.color = a1; c.drawCircle(x + cell / 2, top + cell * 2.5f, cell * 0.38f, p)
                        c.drawCircle(x + cell / 2, top + cell * 4.5f, cell * 0.38f, p); x += cell * 2; continue
                    }
                    val g = dots[ch - '0']
                    for (r in 0 until 7) for (k in 0 until 5) {
                        p.color = if (g[r][k] == '1') white else 0x22FFFFFF
                        c.drawCircle(x + k * cell + cell / 2, top + r * cell + cell / 2, cell * 0.38f, p)
                    }
                    x += cell * 6
                }
            }
            14 -> { // ring
                val r = min(w, h) * 0.44f
                p.style = Paint.Style.STROKE; p.strokeWidth = r * 0.12f; p.strokeCap = Paint.Cap.ROUND
                rect.set(cx - r, cy - r, cx + r, cy + r)
                p.color = 0x22FFFFFF; c.drawArc(rect, 0f, 360f, false, p)
                p.color = a1; c.drawArc(rect, -90f, 360f * (mn / 60f).coerceAtLeast(0.01f), false, p)
                p.style = Paint.Style.FILL; p.typeface = face(800); p.color = white
                p.textSize = fit(time, r * 1.3f, r); centerText(c, time, cx, cy)
            }
            15 -> { // big minute
                p.typeface = face(900); p.color = 0x24FFFFFF
                p.textSize = fit(ms, w * 0.8f, h * 1.1f); centerText(c, ms, cx + w * 0.08f, cy)
                p.color = white; p.textSize *= 0.5f; centerText(c, hs, cx - w * 0.25f, cy + h * 0.08f)
            }
            16 -> { // vertical
                c.save(); c.rotate(90f, cx, cy)
                p.typeface = face(850); p.color = a3; p.letterSpacing = 0.12f
                p.textSize = fit(time, h * 0.95f, w * 0.8f); centerText(c, time, cx, cy)
                p.letterSpacing = 0f; c.restore()
            }
            17 -> { // date clock
                p.typeface = face(700); p.color = white
                p.textSize = fit(time, w * 0.8f, h * 0.7f); centerText(c, time, cx, cy - h * 0.1f)
                val date = java.text.SimpleDateFormat("EEE, MMM d", java.util.Locale.getDefault()).format(cal.time)
                p.typeface = face(500); p.color = a1; p.textSize = p.textSize * 0.22f
                centerText(c, date, cx, cy + h * 0.32f)
            }
            18 -> { // glass
                p.typeface = face(300); p.textSize = fit(time, w * 0.72f, h * 0.6f)
                val tw = p.measureText(time); val th = p.textSize
                rect.set(cx - tw / 2 - th * 0.4f, cy - th * 0.7f, cx + tw / 2 + th * 0.4f, cy + th * 0.7f)
                p.color = 0x24FFFFFF; c.drawRoundRect(rect, th * 0.45f, th * 0.45f, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.color = 0x55FFFFFF
                c.drawRoundRect(rect, th * 0.45f, th * 0.45f, p)
                p.style = Paint.Style.FILL; p.color = white; centerText(c, time, cx, cy)
            }
            19 -> { // binary
                p.typeface = Typeface.MONOSPACE; p.color = a2
                val b1 = Integer.toBinaryString(hr); val b2 = Integer.toBinaryString(mn).padStart(6, '0')
                p.textSize = fit(b2, w * 0.8f, h * 0.42f)
                centerText(c, b1, cx, cy - p.textSize * 0.6f); centerText(c, b2, cx, cy + p.textSize * 0.6f)
            }
            21 -> { // split color
                p.typeface = face(900); p.textSize = fit(time, w * 0.95f, h)
                p.textAlign = Paint.Align.LEFT
                val total = p.measureText(time)
                var x = cx - total / 2f
                val fm = p.fontMetrics; val y = cy - (fm.ascent + fm.descent) / 2f
                p.color = a1; c.drawText(hs, x, y, p); x += p.measureText(hs)
                p.color = a3; c.drawText(":", x, y, p); x += p.measureText(":")
                p.color = a2; c.drawText(ms, x, y, p)
            }
            22 -> { // typewriter
                p.typeface = Typeface.MONOSPACE; p.color = white
                val t = if (is24) time else time.padStart(5, '0')
                p.textSize = fit("$t|", w * 0.9f, h)
                p.textAlign = Paint.Align.LEFT
                val tw = p.measureText(t)
                val x = cx - p.measureText("$t|") / 2f
                val fm = p.fontMetrics; val y = cy - (fm.ascent + fm.descent) / 2f
                c.drawText(t, x, y, p)
                if ((System.currentTimeMillis() / 600) % 2 == 0L) { p.color = a3; c.drawText("|", x + tw, y, p) }
            }
            else -> { p.typeface = face(900); p.color = white; p.textSize = fit(time, w * 0.95f, h); centerText(c, time, cx, cy) }
        }
    }

    /** Styles that need redrawing more often than once a minute. */
    fun animated(style: Int) = style == 22
}
