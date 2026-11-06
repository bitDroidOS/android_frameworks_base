/*
 * SPDX-FileCopyrightText: DriftVaneOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.keyguard.ui.view.layout.sections

import android.content.Context
import android.database.ContentObserver
import android.graphics.Color
import android.graphics.Typeface
import android.os.UserHandle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.TextClock
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.constraintlayout.widget.ConstraintSet
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Main
import com.android.systemui.keyguard.domain.interactor.KeyguardBlueprintInteractor
import com.android.systemui.keyguard.shared.model.KeyguardSection
import com.android.systemui.plugins.keyguard.ui.clocks.ClockViewIds
import com.android.systemui.res.R
import com.android.systemui.shade.ShadeDisplayAware
import com.android.systemui.shared.R as sharedR
import com.android.systemui.util.settings.SecureSettings
import dagger.Lazy
import javax.inject.Inject

/**
 * DriftVaneOS: an optional tall lock screen clock (default OFF). When turned on it shows a
 * big, stretched, edge-to-edge hour+minute block (e.g. "2205") and hides the stock clock and
 * smartspace date. When off, nothing changes and the stock clock is used as normal.
 *
 * It only adds a view and hides two others via the blueprint; it never touches the device
 * entry, PIN, fingerprint, or bouncer, so turning it on cannot lock anyone out.
 */
class DriftTallClockSection
@Inject
constructor(
    @ShadeDisplayAware private val context: Context,
    @Main private val mainHandler: android.os.Handler,
    private val secureSettings: SecureSettings,
    private val blueprintInteractor: Lazy<KeyguardBlueprintInteractor>,
) : KeyguardSection() {

    companion object {
        /** Secure setting, 1 = use the tall clock. Default 0 (off). */
        const val KEY_ENABLED = "driftvane_tall_clock"
    }

    private val viewId = R.id.driftvane_tall_clock
    private var observer: ContentObserver? = null

    private fun enabled(): Boolean =
        try {
            secureSettings.getIntForUser(KEY_ENABLED, 0, UserHandle.USER_CURRENT) == 1
        } catch (e: Exception) {
            false
        }

    private fun sp(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, context.resources.displayMetrics)

    private fun dp(v: Float): Int =
        (v * context.resources.displayMetrics.density + 0.5f).toInt()

    override fun addViews(constraintLayout: ConstraintLayout) {
        val clock =
            TextClock(context).apply {
                id = viewId
                // tight, no colon: "2205"
                format24Hour = "HHmm"
                format12Hour = "hhmm"
                setTextColor(Color.WHITE)
                includeFontPadding = false
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
                setTextSize(TypedValue.COMPLEX_UNIT_PX, sp(150f))
                // narrow the glyphs so the four digits read tall-and-thin and reach edge to edge
                textScaleX = 0.82f
                letterSpacing = -0.06f
            }
        constraintLayout.addView(clock)
    }

    override fun bindData(constraintLayout: ConstraintLayout) {
        if (observer != null) return
        observer =
            object : ContentObserver(mainHandler) {
                override fun onChange(selfChange: Boolean) {
                    blueprintInteractor.get().refreshBlueprint()
                }
            }
        try {
            secureSettings.registerContentObserverForUserSync(
                KEY_ENABLED, false, observer!!, UserHandle.USER_ALL
            )
        } catch (e: Exception) {
            // best effort; the toggle still applies on the next blueprint refresh
        }
    }

    override fun applyConstraints(constraintSet: ConstraintSet) {
        val on = enabled()
        constraintSet.apply {
            constrainWidth(viewId, ConstraintSet.MATCH_CONSTRAINT)
            constrainHeight(viewId, ConstraintSet.MATCH_CONSTRAINT)
            connect(viewId, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START, dp(10f))
            connect(viewId, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END, dp(10f))
            connect(viewId, ConstraintSet.TOP, ConstraintSet.PARENT_ID, ConstraintSet.TOP, dp(54f))
            connect(viewId, ConstraintSet.BOTTOM, R.id.device_entry_icon_view, ConstraintSet.TOP, dp(8f))
            setVisibility(viewId, if (on) View.VISIBLE else View.GONE)

            if (on) {
                // hide the stock clock + smartspace date so the tall clock stands alone
                setVisibility(ClockViewIds.LOCKSCREEN_CLOCK_VIEW_LARGE, View.GONE)
                setVisibility(ClockViewIds.LOCKSCREEN_CLOCK_VIEW_SMALL, View.GONE)
                setAlpha(ClockViewIds.LOCKSCREEN_CLOCK_VIEW_LARGE, 0f)
                setAlpha(ClockViewIds.LOCKSCREEN_CLOCK_VIEW_SMALL, 0f)
                setVisibility(sharedR.id.bc_smartspace_view, View.GONE)
                setVisibility(sharedR.id.date_smartspace_view, View.GONE)
            }
        }
    }

    override fun removeViews(constraintLayout: ConstraintLayout) {
        observer?.let {
            try {
                secureSettings.unregisterContentObserverSync(it)
            } catch (e: Exception) {}
        }
        observer = null
        constraintLayout.removeView(viewId)
    }
}
