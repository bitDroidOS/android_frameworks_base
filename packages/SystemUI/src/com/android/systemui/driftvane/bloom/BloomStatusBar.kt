/*
 * SPDX-FileCopyrightText: bitDroid
 * SPDX-License-Identifier: Apache-2.0
 */

@file:JvmName("BloomStatusBar")

package com.android.systemui.driftvane.bloom

import android.content.Context
import android.database.ContentObserver
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.TextView
import java.lang.ref.WeakReference
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * bitDroid Bloom status bar. Settings › bitDroid enhancements › Status bar:
 *   bitdroid_sb_style  0 Classic, 1 Bloom (clock cookie + icon capsule), 2 Bloom clock only
 *   bitdroid_sb_color  0 Lilac (primary), 1 Muted (secondary), 2 Petal (tertiary), 3 Glass
 *   bitdroid_sb_shape  0 Cookie (scalloped edge), 1 Pill
 *   bitdroid_sb_mood   1 shows the Mood Cookie battery, 0 hides it
 * Colors come from the Material You palette, so they follow Wallpaper & style. Over dark content
 * the shapes use a deep tone (light icons), over light content a pale tone (dark icons).
 */

const val SB_STYLE = "bitdroid_sb_style"
const val SB_COLOR = "bitdroid_sb_color"
const val SB_SHAPE = "bitdroid_sb_shape"
const val SB_MOOD = "bitdroid_sb_mood"
const val SB_BATTERY = "bitdroid_sb_battery"

private val clocks = mutableListOf<WeakReference<TextView>>()
private val lastDark = HashMap<Int, Float>()
private var observing = false
private val pads = java.util.WeakHashMap<View, IntArray>()

private fun sys(c: Context, k: String, d: Int) =
    runCatching { Settings.System.getInt(c.contentResolver, k, d) }.getOrDefault(d)

private fun tone(c: Context, color: Int, dark: Boolean): Int {
    val ids = when (color) {
        1 -> intArrayOf(android.R.color.system_accent2_700, android.R.color.system_accent2_100)
        2 -> intArrayOf(android.R.color.system_accent3_700, android.R.color.system_accent3_100)
        3 -> intArrayOf(android.R.color.system_neutral1_800, android.R.color.system_neutral1_50)
        else -> intArrayOf(android.R.color.system_accent1_700, android.R.color.system_accent1_100)
    }
    val base = c.getColor(if (dark) ids[0] else ids[1])
    val a = if (color == 3) 0x99 else 0xE6
    return (base and 0x00FFFFFF) or (a shl 24)
}

/** A capsule, optionally with a scalloped "cookie" edge, drawn at a fixed height, centered. */
class BloomCapsule(private val heightPx: Float, private val dp: Float) : Drawable() {
    var cookie = true
    /** If set, the capsule ends just before this child (the right-side clock). */
    var endBefore: View? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    fun setColor(c: Int) { if (paint.color != c) { paint.color = c; invalidateSelf() } }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val h = min(heightPx, b.height().toFloat())
        val top = b.exactCenterY() - h / 2
        val r = h / 2
        val l = b.left.toFloat()
        val stop = endBefore?.takeIf { it.visibility == View.VISIBLE && it.width > 0 }
        val w = if (stop != null) max(h, stop.left - 4 * dp - l) else b.width().toFloat()
        if (!cookie || w < h) {
            canvas.drawRoundRect(l, top, l + w, top + h, r, r, paint)
            return
        }
        // sample the stadium's outline and push it in and out a little: a cookie edge
        path.reset()
        val straight = max(0f, w - h)
        val perim = 2 * straight + 2 * PI.toFloat() * r
        val waves = max(6, (perim / (7f * dp)).roundToInt())
        val amp = 0.9f * dp
        val n = waves * 12
        val cxL = l + r
        val cxR = l + w - r
        val cy = top + r
        for (i in 0..n) {
            val s = i.toFloat() / n * perim
            var x: Float; var y: Float; var nx: Float; var ny: Float
            val arc = PI.toFloat() * r
            when {
                s < straight -> { x = cxL + s; y = top; nx = 0f; ny = -1f }
                s < straight + arc -> {
                    val a = -PI.toFloat() / 2 + (s - straight) / r
                    nx = cos(a); ny = sin(a); x = cxR + r * nx; y = cy + r * ny
                }
                s < 2 * straight + arc -> { x = cxR - (s - straight - arc); y = top + h; nx = 0f; ny = 1f }
                else -> {
                    val a = PI.toFloat() / 2 + (s - 2 * straight - arc) / r
                    nx = cos(a); ny = sin(a); x = cxL + r * nx; y = cy + r * ny
                }
            }
            val o = amp * (cos(2 * PI.toFloat() * waves * i / n) - 1f) / 2f
            x += nx * o; y += ny * o
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        canvas.drawPath(path, paint)
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

private fun observe(c: Context) {
    if (observing) return
    observing = true
    val o = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            clocks.removeAll { it.get() == null }
            clocks.forEach { r -> r.get()?.let { applyBloomStatusBar(it, lastDark[System.identityHashCode(it)] ?: 0f) } }
        }
    }
    for (k in listOf(SB_STYLE, SB_COLOR, SB_SHAPE, SB_MOOD, SB_BATTERY))
        c.contentResolver.registerContentObserver(Settings.System.getUriFor(k), false, o)
}

/** Called by the status bar clock whenever the content behind the bar turns light or dark. */
fun applyBloomStatusBar(clock: TextView, darkIntensity: Float) {
    val c = clock.context
    observe(c)
    if (clocks.none { it.get() === clock }) clocks.add(WeakReference(clock))
    lastDark[System.identityHashCode(clock)] = darkIntensity
    val dp = c.resources.displayMetrics.density
    val style = sys(c, SB_STYLE, 1)
    val color = sys(c, SB_COLOR, 0)
    val cookie = sys(c, SB_SHAPE, 0) == 0
    val darkContent = darkIntensity < 0.5f
    val bar = clock.rootView

    // the Mood Cookie can be switched off
    bar.findViewById<View>(c.resources.getIdentifier("bitdroid_mood_cookie", "id", c.packageName))
        ?.visibility = if (sys(c, SB_MOOD, 0) == 1) View.VISIBLE else View.GONE

    // bitDroid's own battery replaces the stock one (switchable)
    val ownBattery = sys(c, SB_BATTERY, 1) == 1
    (bar.findViewById<View>(c.resources.getIdentifier("bitdroid_bloom_battery", "id", c.packageName))
        as? BloomBatteryView)?.let { bb ->
        bb.visibility = if (ownBattery) View.VISIBLE else View.GONE
        bb.fg = if (darkIntensity < 0.5f) 0xFFFFFFFF.toInt() else 0xFF1D1B20.toInt()
    }
    hideStockBattery(bar, ownBattery)

    val sysIcons = bar.findViewById<View>(c.resources.getIdentifier("system_icons", "id", c.packageName))
    // with the clock on the right it lives inside the icon group: then only the status icons get
    // the capsule, so the clock cookie never sits inside another capsule
    var inside = false
    var p = clock.parent
    while (p is View) { if (p === sysIcons) { inside = true; break }; p = p.parent }
    (bar.findViewById<View>(c.resources.getIdentifier("statusIcons", "id", c.packageName)))
        ?.let { if (it.background is BloomCapsule) it.background = null }
    val icons = sysIcons
    val rightClock = if (inside) bar.findViewById<View>(c.resources.getIdentifier("right_clock_layout", "id", c.packageName)) else null
    if (style == 0) {
        if (clock.background is BloomCapsule) {
            clock.background = null
            pads[clock]?.let { clock.setPadding(it[0], it[1], it[2], it[3]) }
        }
        if (icons?.background is BloomCapsule) icons.background = null
        return
    }
    if (pads[clock] == null)
        pads[clock] = (intArrayOf(clock.paddingLeft, clock.paddingTop, clock.paddingRight, clock.paddingBottom))
    val fill = tone(c, color, darkContent)
    val cb = (clock.background as? BloomCapsule) ?: BloomCapsule(24 * dp, dp).also {
        clock.background = it
        val p = pads[clock]!!
        clock.setPadding((11 * dp).toInt(), p[1], (11 * dp).toInt(), p[3])
    }
    cb.cookie = cookie
    cb.setColor(fill)
    if (icons != null) {
        if (style == 1) {
            val ib = (icons.background as? BloomCapsule) ?: BloomCapsule(24 * dp, dp).also {
                icons.background = it
                icons.setPadding((10 * dp).toInt(), icons.paddingTop, (8 * dp).toInt(), icons.paddingBottom)
            }
            ib.cookie = false
            ib.endBefore = rightClock
            ib.setColor(fill)
            ib.invalidateSelf()
        } else if (icons.background is BloomCapsule) {
            icons.background = null
        }
    }
}

private fun hideStockBattery(root: View, hide: Boolean) {
    val id = root.resources.getIdentifier("battery_composable_view", "id", root.context.packageName)
    if (id != 0) root.findViewById<View>(id)?.let { it.visibility = if (hide) View.GONE else View.VISIBLE }
    hideStockBatteryViews(root, hide)
}

private fun hideStockBatteryViews(root: View, hide: Boolean) {
    if (root is BloomBatteryView || root is MoodCookieView) return
    val n = root.javaClass.name
    if (n.contains("BatteryMeterView") || n.endsWith("BatteryView")) {
        root.visibility = if (hide) View.GONE else View.VISIBLE
        return
    }
    if (root is android.view.ViewGroup) for (i in 0 until root.childCount) hideStockBatteryViews(root.getChildAt(i), hide)
}
