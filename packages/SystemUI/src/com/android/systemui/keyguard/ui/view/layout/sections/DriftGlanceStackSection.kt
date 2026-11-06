/*
 * SPDX-FileCopyrightText: DriftVaneOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.keyguard.ui.view.layout.sections

import android.content.Context
import android.view.View
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.constraintlayout.widget.ConstraintSet
import com.android.axion.compose.host.AxComposeView
import com.android.compose.theme.PlatformTheme
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.driftvane.glance.DriftGlanceRepository
import com.android.systemui.driftvane.glance.DriftGlanceStack
import com.android.systemui.keyguard.domain.interactor.KeyguardBlueprintInteractor
import com.android.systemui.keyguard.shared.model.KeyguardSection
import com.android.systemui.res.R
import com.android.systemui.shade.ShadeDisplayAware
import dagger.Lazy
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * DriftVaneOS: the lock screen media surface. Docked it's a compact mini player that sits in the
 * bottom row between the two shortcut buttons (spinning vinyl art, title, play/pause). Tapping or
 * swiping it up opens a full-screen player (seek bar, controls) with a charging page you can swipe
 * to. Expanding to full screen only re-lays out this one view; it never touches the PIN,
 * fingerprint, or bouncer, so it can't lock anyone out.
 */
class DriftGlanceStackSection
@Inject
constructor(
    @ShadeDisplayAware private val context: Context,
    @Application private val scope: CoroutineScope,
    private val repo: DriftGlanceRepository,
    private val blueprintInteractor: Lazy<KeyguardBlueprintInteractor>,
) : KeyguardSection() {

    private val viewId = R.id.driftvane_glance_stack
    private var settingJob: Job? = null

    private fun dp(v: Float): Int = (v * context.resources.displayMetrics.density + 0.5f).toInt()

    override fun addViews(constraintLayout: ConstraintLayout) {
        val view = AxComposeView(context).apply {
            id = viewId
            // draw above the clock / notifications / shortcuts, so the full-screen player covers them
            translationZ = 200f
        }
        constraintLayout.addView(view)
    }

    override fun bindData(constraintLayout: ConstraintLayout) {
        val view: AxComposeView = constraintLayout.requireViewById(viewId)
        view.setContent { PlatformTheme { DriftGlanceStack(repo) } }

        // re-lay out when turned on/off or when the player opens/closes (docked <-> full screen)
        settingJob?.cancel()
        settingJob =
            scope.launch {
                combine(repo.enabled, repo.playerExpanded) { on, exp -> on to exp }
                    .drop(1)
                    .collect { blueprintInteractor.get().refreshBlueprint() }
            }
    }

    override fun applyConstraints(constraintSet: ConstraintSet) {
        val on = repo.enabled.value
        val expanded = repo.playerExpanded.value
        val gap = dp(10f)
        constraintSet.apply {
            constrainWidth(viewId, ConstraintSet.MATCH_CONSTRAINT)
            constrainHeight(viewId, ConstraintSet.MATCH_CONSTRAINT)

            if (on && expanded) {
                // full-screen player
                connect(viewId, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START)
                connect(viewId, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END)
                connect(viewId, ConstraintSet.TOP, ConstraintSet.PARENT_ID, ConstraintSet.TOP)
                connect(viewId, ConstraintSet.BOTTOM, ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM)
            } else {
                // docked mini player: in the bottom row, between the two shortcut buttons
                connect(viewId, ConstraintSet.START, R.id.start_button, ConstraintSet.END, gap)
                connect(viewId, ConstraintSet.END, R.id.end_button, ConstraintSet.START, gap)
                connect(viewId, ConstraintSet.TOP, R.id.start_button, ConstraintSet.TOP)
                connect(viewId, ConstraintSet.BOTTOM, R.id.start_button, ConstraintSet.BOTTOM)
            }

            setVisibility(viewId, if (on) View.VISIBLE else View.GONE)

            // DriftVaneOS: drop the lock/charging/"unlocked by face" indication text. Use alpha
            // (not GONE) because the indication controller re-asserts the view's visibility at
            // runtime, but never touches its alpha.
            if (on) {
                setAlpha(R.id.keyguard_indication_area, 0f)
                setVisibility(R.id.keyguard_indication_area, View.INVISIBLE)
            }
        }
    }

    override fun removeViews(constraintLayout: ConstraintLayout) {
        settingJob?.cancel()
        settingJob = null
        constraintLayout.removeView(viewId)
    }
}
