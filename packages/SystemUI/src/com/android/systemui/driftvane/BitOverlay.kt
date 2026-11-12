/*
 * Copyright (C) 2026 bitDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.driftvane

import android.content.Context
import android.graphics.PixelFormat
import android.view.WindowManager
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * bitDroid: a full-screen Compose window that SystemUI can pop up anywhere (over apps and the
 * lock screen), used by the Bloom power menu and the charging wave.
 */
class BitOverlay(
    private val context: Context,
    private val type: Int,
    private val touchable: Boolean,
    private val title: String,
) {
    private var view: ComposeView? = null
    private var owner: Owner? = null

    val isShowing: Boolean get() = view != null

    fun show(content: @Composable () -> Unit): Boolean {
        if (view != null) return false
        val wm = context.getSystemService(WindowManager::class.java) ?: return false
        val o = Owner().apply {
            handle(Lifecycle.Event.ON_CREATE)
            handle(Lifecycle.Event.ON_START)
            handle(Lifecycle.Event.ON_RESUME)
        }
        val v = ComposeView(context).apply {
            setViewTreeLifecycleOwner(o)
            setViewTreeSavedStateRegistryOwner(o)
            setViewTreeOnBackPressedDispatcherOwner(o)
            setContent(content)
        }
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
        if (!touchable) flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            flags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            this.title = this@BitOverlay.title
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            packageName = context.opPackageName
            setTrustedOverlay()
        }
        return try {
            wm.addView(v, lp)
            view = v
            owner = o
            true
        } catch (e: Exception) {
            o.handle(Lifecycle.Event.ON_DESTROY)
            false
        }
    }

    fun remove() {
        val v = view ?: return
        owner?.apply {
            handle(Lifecycle.Event.ON_PAUSE)
            handle(Lifecycle.Event.ON_STOP)
            handle(Lifecycle.Event.ON_DESTROY)
        }
        runCatching { context.getSystemService(WindowManager::class.java)?.removeViewImmediate(v) }
        view = null
        owner = null
    }

    private class Owner : LifecycleOwner, SavedStateRegistryOwner, OnBackPressedDispatcherOwner {
        private val registry = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this)
        private val back = OnBackPressedDispatcher()
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry get() = saved.savedStateRegistry
        override val onBackPressedDispatcher: OnBackPressedDispatcher get() = back
        init { saved.performRestore(null) }
        fun handle(e: Lifecycle.Event) = registry.handleLifecycleEvent(e)
    }
}

/** Material You colors from the wallpaper. */
internal fun sysColor(context: Context, id: Int, fallback: Long): Color =
    runCatching { Color(context.getColor(id)) }.getOrElse { Color(fallback) }
