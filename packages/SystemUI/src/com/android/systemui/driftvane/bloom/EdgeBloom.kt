/*
 * SPDX-FileCopyrightText: bitDroid
 * SPDX-License-Identifier: Apache-2.0
 */

@file:JvmName("EdgeBloom")

package com.android.systemui.driftvane.bloom

import android.animation.ValueAnimator
import android.app.Notification
import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.StatusBarNotification
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * bitDroid Edge Bloom: when a new notification arrives while the screen is on, the screen's edges
 * glow in the app's color with a soft scalloped "petal" edge that blooms in and fades out.
 * Settings › bitDroid enhancements › Feel › Edge Bloom (System "bitdroid_edge_bloom", on).
 */

private val main = Handler(Looper.getMainLooper())
private val seen = HashMap<String, Long>()
private var showing: View? = null

fun edgeBloomOnPosted(context: Context, sbn: StatusBarNotification?) {
    sbn ?: return
    val n = sbn.notification ?: return
    // Edge Lighting 2.0: incoming calls glow too (they're "ongoing", but they're news)
    val isCall = n.category == Notification.CATEGORY_CALL && n.fullScreenIntent != null
    if (!isCall && n.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE or
            Notification.FLAG_GROUP_SUMMARY) != 0) return
    if (n.category == Notification.CATEGORY_PROGRESS || n.category == Notification.CATEGORY_TRANSPORT) return
    // only brand new notifications, not updates of the same one
    val prev = seen.put(sbn.key, n.`when`)
    if (prev != null) return
    if (seen.size > 300) seen.clear()
    val on = runCatching { Settings.System.getInt(context.contentResolver, "bitdroid_edge_bloom", 1) == 1 }.getOrDefault(true)
    if (!on) return
    // Do Not Disturb (or any mode that filters interruptions) keeps the edges dark
    val nm = context.getSystemService(android.app.NotificationManager::class.java)
    if (nm != null && nm.currentInterruptionFilter != android.app.NotificationManager.INTERRUPTION_FILTER_ALL &&
        nm.currentInterruptionFilter != android.app.NotificationManager.INTERRUPTION_FILTER_UNKNOWN) return
    val pm = context.getSystemService(PowerManager::class.java)
    if (pm?.isInteractive != true) return
    // the app's own color: its icon's strongest color first (WhatsApp green, Snapchat yellow),
    // then the notification's accent, then Material You
    val color = appIconColor(context, sbn.packageName)
        ?: n.color.takeIf { it != Notification.COLOR_DEFAULT && Color.alpha(it) > 0 }
        ?: runCatching { context.getColor(android.R.color.system_accent1_300) }.getOrDefault(0xFFB69DF8.toInt())
    main.post { show(context, color) }
}

private fun show(context: Context, color: Int) {
    if (showing != null) return
    val wm = context.getSystemService(WindowManager::class.java) ?: return
    val v = EdgeView(context, color)
    val lp = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_SECURE_SYSTEM_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT,
    ).apply {
        title = "bitDroidEdgeBloom"
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        fitInsetsTypes = 0
    }
    runCatching { wm.addView(v, lp); showing = v }.onFailure { return }
    ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1500
        interpolator = DecelerateInterpolator()
        addUpdateListener { v.t = it.animatedValue as Float; v.invalidate() }
        addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(a: android.animation.Animator) {
                runCatching { wm.removeView(v) }
                showing = null
            }
        })
        start()
    }
}

private class EdgeView(context: Context, private val color: Int) : View(context) {
    var t = 0f
    private val d = resources.displayMetrics.density
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        maskFilter = BlurMaskFilter(14 * d, BlurMaskFilter.Blur.NORMAL)
    }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val path = Path()

    override fun onDraw(c: Canvas) {
        // in quickly, hold, then fade
        val a = when {
            t < 0.18f -> t / 0.18f
            t < 0.55f -> 1f
            else -> 1f - (t - 0.55f) / 0.45f
        }.coerceIn(0f, 1f)
        val w = width.toFloat()
        val h = height.toFloat()
        val inset = 2 * d
        val r = 42 * d // matches the rounded screen corners
        val rect = RectF(inset, inset, w - inset, h - inset)
        // a scalloped outline that travels around the screen
        path.reset()
        val per = 2 * (rect.width() + rect.height())
        val waves = max(24, (per / (26 * d)).roundToInt())
        val amp = 3 * d * a
        val n = waves * 10
        val phase = t * 2f * PI.toFloat() * 1.5f
        for (i in 0..n) {
            val s = i.toFloat() / n
            val (x, y, nx, ny) = pointOn(rect, r, s)
            val o = amp * (cos(2 * PI.toFloat() * waves * s + phase) - 1f) / 2f
            val px = x + nx * o
            val py = y + ny * o
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        glow.color = color
        glow.alpha = (200 * a).toInt()
        glow.strokeWidth = (10 + 14 * a) * d
        c.drawPath(path, glow)
        line.color = color
        line.alpha = (255 * a).toInt()
        line.strokeWidth = 3 * d
        c.drawPath(path, line)
    }

    private data class P(val x: Float, val y: Float, val nx: Float, val ny: Float)

    /** A point [s] (0..1) along a rounded rectangle, with its outward normal. */
    private fun pointOn(rc: RectF, r: Float, s: Float): P {
        val sw = rc.width() - 2 * r
        val sh = rc.height() - 2 * r
        val arc = (PI / 2).toFloat() * r
        val per = 2 * sw + 2 * sh + 4 * arc
        var d = s * per
        // top edge
        if (d < sw) return P(rc.left + r + d, rc.top, 0f, -1f); d -= sw
        if (d < arc) { val a = -PI.toFloat() / 2 + d / r; return P(rc.right - r + r * cos(a), rc.top + r + r * sin(a), cos(a), sin(a)) }; d -= arc
        if (d < sh) return P(rc.right, rc.top + r + d, 1f, 0f); d -= sh
        if (d < arc) { val a = d / r; return P(rc.right - r + r * cos(a), rc.bottom - r + r * sin(a), cos(a), sin(a)) }; d -= arc
        if (d < sw) return P(rc.right - r - d, rc.bottom, 0f, 1f); d -= sw
        if (d < arc) { val a = PI.toFloat() / 2 + d / r; return P(rc.left + r + r * cos(a), rc.bottom - r + r * sin(a), cos(a), sin(a)) }; d -= arc
        if (d < sh) return P(rc.left, rc.bottom - r - d, -1f, 0f); d -= sh
        val a = PI.toFloat() + d / r
        return P(rc.left + r + r * cos(a), rc.top + r + r * sin(a), cos(a), sin(a))
    }
}


private val iconColors = HashMap<String, Int?>()

/** The most colorful pixel of the app's icon (cached per app). */
private fun appIconColor(context: Context, pkg: String): Int? = iconColors.getOrPut(pkg) {
    runCatching {
        val d = context.packageManager.getApplicationIcon(pkg)
        val b = android.graphics.Bitmap.createBitmap(24, 24, android.graphics.Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, 24, 24); d.draw(android.graphics.Canvas(b))
        val hsv = FloatArray(3); var best = 0; var score = -1f
        for (y in 0 until 24) for (x in 0 until 24) {
            val p = b.getPixel(x, y)
            if (Color.alpha(p) < 200) continue
            Color.colorToHSV(p, hsv)
            val sc = hsv[1] * hsv[2]
            if (sc > score) { score = sc; best = p }
        }
        if (score < 0.2f) null else best
    }.getOrNull()
}
