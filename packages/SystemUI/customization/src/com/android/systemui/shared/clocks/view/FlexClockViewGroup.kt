/*
 * Copyright (C) 2024 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.systemui.shared.clocks.view

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.icu.text.NumberFormat
import android.util.MathUtils.constrainedMap
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.util.lerp
import androidx.core.graphics.withSave
import androidx.core.view.children
import com.android.app.animation.Interpolators
import com.android.systemui.customization.clocks.R
import com.android.systemui.customization.clocks.utils.CanvasUtils.translate
import com.android.systemui.customization.clocks.utils.ViewUtils.measuredSize
import com.android.systemui.customization.clocks.utils.ViewUtils.position
import com.android.systemui.customization.clocks.view.DigitalClockViewGroup
import com.android.systemui.plugins.keyguard.VMeasurePoint
import com.android.systemui.plugins.keyguard.VPointF
import com.android.systemui.plugins.keyguard.VRectF
import com.android.systemui.plugins.keyguard.ui.clocks.ClockAxisStyle
import com.android.systemui.plugins.keyguard.ui.clocks.ClockPositionAnimationArgs
import com.android.systemui.plugins.keyguard.ui.clocks.ClockViewIds
import com.android.systemui.shared.clocks.FlexClockContext
import java.util.Locale
import kotlin.collections.map
import kotlin.collections.max

@SuppressLint("ViewConstructor")
class FlexClockViewGroup(clockCtx: FlexClockContext) :
    DigitalClockViewGroup<FlexClockTextView>(clockCtx) {
    override val children: Sequence<FlexClockTextView>
        get() = (this as ViewGroup).children.filterIsInstance<FlexClockTextView>()

    private var onAnimateDoze: (() -> Unit)? = null
    private var isDozeReadyToAnimate = false

    // Does the current language have mono vertical size when displaying numerals
    private var isMonoVerticalNumericLineSpacing = true
    private val digitOffsets = mutableMapOf<Int, Float>()

    init {
        setWillNotDraw(false)
        updateLocale(Locale.getDefault())
    }

    override fun calculateSize(measureSpec: VMeasurePoint): VPointF {
        val xScale = if (children.count() < 4) 1f else 2f
        val yBuffer = context.resources.getDimensionPixelSize(R.dimen.clock_vertical_digit_buffer)
        return maxChildSize * VPointF(xScale, 2f) + VPointF(0f, yBuffer)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        isDozeReadyToAnimate = true
        onAnimateDoze?.invoke()
        onAnimateDoze = null
    }

    override fun getChildFrame(child: FlexClockTextView): VRectF {
        val yBuffer = context.resources.getDimensionPixelSize(R.dimen.clock_vertical_digit_buffer)
        var offset =
            maxChildSize.run {
                when (child.id) {
                    ClockViewIds.HOUR_DIGIT_PAIR -> VPointF.ZERO
                    ClockViewIds.HOUR_FIRST_DIGIT -> VPointF.ZERO
                    ClockViewIds.HOUR_SECOND_DIGIT -> VPointF(x, 0f)
                    // Add a small vertical buffer for second line views
                    ClockViewIds.MINUTE_DIGIT_PAIR -> VPointF(0f, y + yBuffer)
                    ClockViewIds.MINUTE_FIRST_DIGIT -> VPointF(0f, y + yBuffer)
                    ClockViewIds.MINUTE_SECOND_DIGIT -> VPointF(x, y + yBuffer)
                    else -> VPointF.ZERO
                }
            }

        val childSize = child.measuredSize
        // Center the digit based on the actual size of the digit.
        val midY = (maxChildSize.y - childSize.y) / 2f

        val midX = if (children.count() < 4) measuredWidth / 2f else measuredWidth / 4f
        offset += VPointF(midX - childSize.x / 2f, midY)

        return VRectF.fromTopLeft(offset, childSize)
    }

    // bitDroid: the big lock screen clock sits on a Material You cookie that never stops turning
    // (it rests while the screen is in always-on display, so it costs nothing there)
    private var bloomDozing = false
    private val bloomPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val bloomPath = android.graphics.Path()

    // Settings › bitDroid enhancements › Lock screen clock: shape, spin speed, color
    private var bloomShape = 0
    private var bloomSpeed = 1
    private var bloomColor = 0
    private var bitClockStyle = 0
    // picked in Wallpaper & style › Clock (clock id BIT_CLOCK_n); otherwise the Enhancements setting
    private val pickedBitStyle: Int? = clockCtx.settings.clockId
        ?.takeIf { it.startsWith(com.android.systemui.shared.clocks.DefaultClockProvider.BIT_CLOCK_PREFIX) }
        ?.removePrefix(com.android.systemui.shared.clocks.DefaultClockProvider.BIT_CLOCK_PREFIX)?.toIntOrNull()
    private var bloomRead = 0L

    private fun readBloomPrefs() {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - bloomRead < 1500L) return
        bloomRead = now
        val cr = context.contentResolver
        fun g(k: String, d: Int) = runCatching { android.provider.Settings.System.getInt(cr, k, d) }.getOrDefault(d)
        bloomShape = g("bitdroid_clock_shape", 0)
        bloomSpeed = g("bitdroid_clock_speed", 1)
        bloomColor = g("bitdroid_clock_color", 0)
        bitClockStyle = (pickedBitStyle ?: g("bitdroid_clock_style", 7)).coerceIn(0, BitClockStyles.COUNT)
    }

    private fun drawBloomCookie(canvas: Canvas) {
        if (bloomDozing || width == 0 || height == 0) return
        readBloomPrefs()
        if (bloomShape == 4) { postInvalidateDelayed(1500L); return }
        val r = minOf(width, height) / 2f
        val cx = width / 2f
        val cy = height / 2f
        // 0 cookie, 1 clover, 2 flower, 3 gear-ish sunburst
        val lobes = when (bloomShape) { 1 -> 4; 2 -> 6; 3 -> 18; else -> 12 }
        val depth = when (bloomShape) { 1 -> 0.24f; 2 -> 0.16f; 3 -> 0.05f; else -> 0.075f }
        val period = when (bloomSpeed) { 0 -> 90000L; 2 -> 12000L; 3 -> 0L; else -> 40000L }
        val turn = if (period == 0L) 0f
            else (android.os.SystemClock.uptimeMillis() % period) / period.toFloat() * 2f * Math.PI.toFloat() *
                (if (bloomSpeed == 2) -1f else 1f)
        bloomPath.reset()
        val steps = lobes * 20
        for (i in 0..steps) {
            val t = i.toFloat() / steps * 2f * Math.PI.toFloat()
            val rr = r * (1f + depth * kotlin.math.cos(lobes * t)) / (1f + depth)
            val x = cx + rr * kotlin.math.cos(t + turn)
            val y = cy + rr * kotlin.math.sin(t + turn)
            if (i == 0) bloomPath.moveTo(x, y) else bloomPath.lineTo(x, y)
        }
        bloomPath.close()
        val cid = when (bloomColor) {
            1 -> android.R.color.system_accent2_600
            2 -> android.R.color.system_accent3_600
            3 -> android.R.color.system_neutral1_700
            else -> android.R.color.system_accent1_600
        }
        val c = runCatching { context.getColor(cid) }.getOrDefault(0xFF7F67BE.toInt())
        bloomPaint.color = (c and 0x00FFFFFF) or 0x8C000000.toInt()
        canvas.drawPath(bloomPath, bloomPaint)
        if (isAttachedToWindow && isShown) {
            if (period == 0L) postInvalidateDelayed(1500L) else postInvalidateOnAnimation()
        }
    }

    override fun onDraw(canvas: Canvas) {
        logger.onDraw()
        readBloomPrefs()
        // bitDroid clock styles: draw our own clock in place of the digits
        if (bitClockStyle != 0) {
            runCatching {
                BitClockStyles.draw(canvas, context, bitClockStyle, width.toFloat(), height.toFloat(),
                    bloomDozing, android.text.format.DateFormat.is24HourFormat(context))
            }
            if (isAttachedToWindow && isShown && !bloomDozing) {
                // the minute tick redraws us (refreshTime); this is, except for blinking styles; settings changes show within ~2s
                postInvalidateDelayed(if (BitClockStyles.animated(bitClockStyle)) 600L else 2000L)
            }
            return
        }
        drawBloomCookie(canvas)
        children.forEach { child ->
            canvas.withSave {
                translate(digitOffsets.getOrDefault(child.id, 0f), 0f)
                translate(child.position)
                child.draw(this)
            }
        }
    }

    override fun refreshTime() {
        logger.refreshTime()
        if (bitClockStyle != 0) invalidate()
        children.forEach { textView -> textView.refreshText() }
    }

    override fun onLocaleChanged(locale: Locale) {
        updateLocale(locale)
        requestLayout()
    }

    override fun updateColor(lockscreenColor: Int, aodColor: Int) {
        children.forEach { view -> view.updateColor(lockscreenColor, aodColor) }
        invalidate()
    }

    override fun updateAxes(axes: ClockAxisStyle, isAnimated: Boolean) {
        children.forEach { view -> view.updateAxes(axes, isAnimated) }
        requestLayout()
    }

    override fun onFontSettingChanged(fontSizePx: Float) {
        children.forEach { view -> view.applyTextSize(fontSizePx, constrainedByHeight = false) }
    }

    override fun animateDoze(isDozing: Boolean, isAnimated: Boolean) {
        bloomDozing = isDozing
        invalidate()
        fun executeDozeAnimation() {
            children.forEach { view -> view.animateDoze(isDozing, isAnimated) }
        }

        if (isDozeReadyToAnimate) executeDozeAnimation()
        else onAnimateDoze = { executeDozeAnimation() }
    }

    override fun animateCharge() {
        children.forEach { view -> view.animateCharge() }
    }

    override fun animateFidget(pt: VPointF, enforceBounds: Boolean): Boolean {
        if (enforceBounds) {
            if (visibility != View.VISIBLE) {
                logger.animateFidget(pt, isSuppressed = true)
                return false
            }

            val bounds = VRectF(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())
            if (!bounds.contains(pt)) {
                logger.animateFidget(pt, isSuppressed = true)
                return false
            }
        }

        children.forEach { it.animateFidget(pt, enforceBounds = false) }
        return true
    }

    private fun updateLocale(locale: Locale) {
        isMonoVerticalNumericLineSpacing =
            !NON_MONO_VERTICAL_NUMERIC_LINE_SPACING_LANGUAGES.any {
                val newLocaleNumberFormat =
                    NumberFormat.getInstance(locale).format(FORMAT_NUMBER.toLong())
                val nonMonoVerticalNumericLineSpaceNumberFormat =
                    NumberFormat.getInstance(Locale.forLanguageTag(it))
                        .format(FORMAT_NUMBER.toLong())
                newLocaleNumberFormat == nonMonoVerticalNumericLineSpaceNumberFormat
            }
    }

    /** Offsets the textViews of the clock for the step clock animation. */
    fun offsetGlyphsForStepClockAnimation(args: ClockPositionAnimationArgs) {
        val translation = left - args.fromLeft
        val isCentering = isLayoutRtl == (translation < 0)
        // A map of the delays for a given digit, keyed by digit index. Inverted for rtl motion.
        val delays = if (isLayoutRtl == isCentering) STEP_LEFT_DELAYS else STEP_RIGHT_DELAYS
        children.forEachIndexed { index, child ->
            val digitFraction =
                STEP_INTERPOLATOR.getInterpolation(
                    constrainedMap(
                        /* rangeMin= */ 0.0f,
                        /* rangeMax= */ 1.0f,
                        /* valueMin= */ delays[index],
                        /* valueMax= */ delays[index] + STEP_ANIMATION_TIME,
                        /* value= */ args.fraction,
                    )
                )
            digitOffsets[child.id] = translation * (digitFraction - 1)
        }
        invalidate()
    }

    fun resetGlyphsOffsets() {
        if (digitOffsets.isEmpty()) return
        digitOffsets.clear()
        invalidate()
    }

    /** Offsets the textViews of the clock for the compose version of the step clock animation. */
    fun offsetGlyphsForStepClockAnimation(startX: Float, endX: Float, progress: Float) {
        if (progress <= 0f || progress >= 1f) {
            resetGlyphsOffsets()
            return
        }

        val currentX = lerp(startX, endX, progress)
        val translation = endX - startX
        // A map of the delays for a given digit, keyed by digit index
        val delays = if (translation > 0) FLEXI_STEP_RIGHT_DELAYS else FLEXI_STEP_LEFT_DELAYS
        children.forEachIndexed { index, child ->
            val digitFraction =
                constrainedMap(
                    /* rangeMin= */ 0.0f,
                    /* rangeMax= */ 1.0f,
                    /* valueMin= */ delays[index],
                    /* valueMax= */ delays[index] + FLEXI_STEP_ANIMATION_TIME,
                    /* value= */ progress,
                )

            val digitX = translation * digitFraction + startX
            digitOffsets[child.id] = (digitX - currentX)
        }

        invalidate()
    }

    companion object {
        const val FORMAT_NUMBER = 1234567890
        const val AOD_TRANSITION_DURATION = 800L

        private val STEP_INTERPOLATOR = Interpolators.EMPHASIZED

        // Delay measured as fraction of total animation duration
        private fun stepAnimationDelays(digitOrder: List<Int>, scale: Float): List<Float> {
            return digitOrder.map { it * 0.033f * scale }
        }

        private val STEP_LEFT_DELAYS = stepAnimationDelays(listOf(0, 1, 2, 3), 1f)
        private val STEP_RIGHT_DELAYS = stepAnimationDelays(listOf(1, 0, 3, 2), 1f)
        private val STEP_ANIMATION_TIME = 1.0f - STEP_LEFT_DELAYS.max()

        private val FLEXI_STEP_LEFT_DELAYS = stepAnimationDelays(listOf(0, 1, 2, 3), 2f)
        private val FLEXI_STEP_RIGHT_DELAYS = stepAnimationDelays(listOf(1, 0, 3, 2), 2f)
        private val FLEXI_STEP_ANIMATION_TIME = 1.0f - FLEXI_STEP_LEFT_DELAYS.max()

        /** Languages that do not have vertically mono spaced numerals */
        private val NON_MONO_VERTICAL_NUMERIC_LINE_SPACING_LANGUAGES = setOf("my" /* Burmese */)
    }
}
