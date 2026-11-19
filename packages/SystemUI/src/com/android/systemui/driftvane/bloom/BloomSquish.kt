/*
 * SPDX-FileCopyrightText: bitDroid
 * SPDX-License-Identifier: Apache-2.0
 */

@file:JvmName("BloomSquish")

package com.android.systemui.driftvane.bloom

import android.annotation.SuppressLint
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView

/** bitDroid Squish Everything: squashes while pressed, springs back with a wobble and a tick. */
fun Modifier.bloomSquish(): Modifier = composed {
    var pressed by remember { mutableStateOf(false) }
    val view = LocalView.current
    val sx by animateFloatAsState(if (pressed) 0.93f else 1f,
        spring(dampingRatio = 0.38f, stiffness = Spring.StiffnessMediumLow), label = "squishX")
    val sy by animateFloatAsState(if (pressed) 0.88f else 1f,
        spring(dampingRatio = 0.38f, stiffness = Spring.StiffnessMediumLow), label = "squishY")
    this.graphicsLayer { scaleX = sx; scaleY = sy }
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                pressed = true
                bloomPressHaptic(view.context)
                val up = waitForUpOrCancellation(PointerEventPass.Initial)
                pressed = false
                if (up != null) bloomPopHaptic(view.context)
            }
        }
}

/** The same squish for classic views (power menu buttons). Clicks still go through. */
@SuppressLint("ClickableViewAccessibility")
fun attachBloomSquish(v: View) {
    v.setOnTouchListener { view, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                bloomPressHaptic(view.context)
                view.animate().scaleX(0.92f).scaleY(0.86f).setDuration(110)
                    .setInterpolator(DecelerateInterpolator()).start()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (e.actionMasked == MotionEvent.ACTION_UP) bloomPopHaptic(view.context)
                view.animate().scaleX(1f).scaleY(1f).setDuration(460)
                    .setInterpolator(OvershootInterpolator(3.2f)).start()
            }
        }
        false
    }
}
