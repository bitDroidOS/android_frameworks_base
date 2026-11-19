/*
 * SPDX-FileCopyrightText: bitDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.keyguard.ui.view.layout.sections

import android.content.Context
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.constraintlayout.widget.ConstraintSet
import com.android.axion.compose.host.AxComposeView
import com.android.compose.theme.PlatformTheme
import com.android.systemui.driftvane.glance.BitArtBackdrop
import com.android.systemui.driftvane.glance.DriftGlanceRepository
import com.android.systemui.keyguard.shared.model.KeyguardSection
import com.android.systemui.res.R
import com.android.systemui.shade.ShadeDisplayAware
import javax.inject.Inject

/** bitDroid album art takeover: the playing song's art, blurred, fills the lock screen. */
class BitArtBackdropSection
@Inject
constructor(
    @ShadeDisplayAware private val context: Context,
    private val repo: DriftGlanceRepository,
) : KeyguardSection() {
    private val viewId = R.id.bitdroid_art_backdrop

    override fun addViews(constraintLayout: ConstraintLayout) {
        val view = AxComposeView(context).apply {
            id = viewId
            // behind the clock, notifications and everything else on the lock screen
            translationZ = -50f
            isClickable = false
            isFocusable = false
            importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        constraintLayout.addView(view, 0)
    }

    override fun bindData(constraintLayout: ConstraintLayout) {
        val view: AxComposeView = constraintLayout.requireViewById(viewId)
        view.setContent { PlatformTheme { BitArtBackdrop(repo) } }
    }

    override fun applyConstraints(constraintSet: ConstraintSet) {
        constraintSet.apply {
            constrainWidth(viewId, ConstraintSet.MATCH_CONSTRAINT)
            constrainHeight(viewId, ConstraintSet.MATCH_CONSTRAINT)
            connect(viewId, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START)
            connect(viewId, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END)
            connect(viewId, ConstraintSet.TOP, ConstraintSet.PARENT_ID, ConstraintSet.TOP)
            connect(viewId, ConstraintSet.BOTTOM, ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM)
        }
    }

    override fun removeViews(constraintLayout: ConstraintLayout) {
        constraintLayout.removeView(viewId)
    }
}
