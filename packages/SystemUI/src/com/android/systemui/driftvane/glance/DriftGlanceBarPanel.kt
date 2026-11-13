/*
 * Copyright (C) 2026 bitDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.driftvane.glance

import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowInsets
import android.view.WindowManager
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * bitDroid: the mini player that drops out of the status bar glance bar when you tap it.
 * Material You colors from the wallpaper, a seek slider, play / pause and skip. It springs out
 * of the pill with a squish, and goes away when you tap the pill again, tap outside, swipe it
 * up, or leave it be.
 */
object DriftGlanceBarPanel {
    private val main = Handler(Looper.getMainLooper())
    private var view: ComposeView? = null
    private var owner: PanelOwner? = null
    private val open = mutableStateOf(false)

    fun toggle(context: Context, repo: DriftGlanceRepository, originX: Float) {
        main.post { if (view != null) dismiss() else show(context, repo, originX) }
    }

    fun dismiss() {
        main.post {
            if (view == null || !open.value) return@post
            open.value = false
            main.postDelayed({ removeNow() }, 320)
        }
    }

    private fun show(context: Context, repo: DriftGlanceRepository, originX: Float) {
        val wm = context.getSystemService(WindowManager::class.java) ?: return
        val top = wm.currentWindowMetrics.windowInsets.getInsets(WindowInsets.Type.statusBars()).top
        val screenW = wm.currentWindowMetrics.bounds.width().toFloat()
        val o = PanelOwner().apply {
            handle(Lifecycle.Event.ON_CREATE)
            handle(Lifecycle.Event.ON_START)
            handle(Lifecycle.Event.ON_RESUME)
        }
        val v = ComposeView(context).apply {
            setViewTreeLifecycleOwner(o)
            setViewTreeSavedStateRegistryOwner(o)
            setViewTreeOnBackPressedDispatcherOwner(o)
            // The player's window starts at the top of the screen, so it sits over the status bar
            // and the glance pill. A tap on that strip (the pill included) closes the player, the
            // same as tapping the pill again.
            var stripTap = false
            setOnTouchListener { _, e ->
                when {
                    e.actionMasked == MotionEvent.ACTION_OUTSIDE -> { dismiss(); true }
                    e.actionMasked == MotionEvent.ACTION_DOWN && e.y < top -> {
                        stripTap = true
                        true
                    }
                    stripTap -> {
                        if (e.actionMasked == MotionEvent.ACTION_UP) dismiss()
                        if (e.actionMasked == MotionEvent.ACTION_UP ||
                            e.actionMasked == MotionEvent.ACTION_CANCEL) stripTap = false
                        true
                    }
                    else -> false
                }
            }
            setContent {
                Panel(repo, top, (originX / screenW.coerceAtLeast(1f)).coerceIn(0f, 1f))
            }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_STATUS_BAR_SUB_PANEL,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.FILL_HORIZONTAL
            title = "bitDroidGlancePlayer"
            // the window starts at the very top of the screen (not under the status bar),
            // so the player sits right under the pill
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        try {
            wm.addView(v, lp)
        } catch (e: Exception) {
            o.handle(Lifecycle.Event.ON_DESTROY)
            return
        }
        view = v
        owner = o
        open.value = true
    }

    private fun removeNow() {
        val v = view ?: return
        owner?.apply {
            handle(Lifecycle.Event.ON_PAUSE)
            handle(Lifecycle.Event.ON_STOP)
            handle(Lifecycle.Event.ON_DESTROY)
        }
        runCatching { v.context.getSystemService(WindowManager::class.java)?.removeViewImmediate(v) }
        view = null
        owner = null
    }

    // ------------------------------------------------------------------ UI

    @Composable
    private fun Panel(repo: DriftGlanceRepository, statusBarTop: Int, originFraction: Float) {
        val isOpen by open
        val media by repo.media.mediaEvent.collectAsStateWithLifecycle()
        val tones = tones()
        val haptic = LocalHapticFeedback.current
        val density = LocalDensity.current

        // squishy entrance: width and height spring separately, so it stretches out of the pill
        val sx = remember { Animatable(0.3f) }
        val sy = remember { Animatable(0.1f) }
        val alpha = remember { Animatable(0f) }
        LaunchedEffect(isOpen) {
            if (isOpen) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                kotlinx.coroutines.coroutineScope {
                    launch { alpha.animateTo(1f, tween(140)) }
                    launch { sx.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 380f)) }
                    launch { sy.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 260f)) }
                }
            } else {
                kotlinx.coroutines.coroutineScope {
                    launch { sx.animateTo(0.35f, tween(240)) }
                    launch { sy.animateTo(0.1f, tween(220)) }
                    launch { alpha.animateTo(0f, tween(200, delayMillis = 60)) }
                }
            }
        }
        // goes away by itself after a while with no touches
        var lastTouch by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
        LaunchedEffect(lastTouch, isOpen) {
            if (!isOpen) return@LaunchedEffect
            delay(9000)
            dismiss()
        }
        // nothing playing any more: close
        LaunchedEffect(media) { if (media == null) dismiss() }

        var dragY by remember { mutableFloatStateOf(0f) }
        val m = media ?: return
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = with(density) { statusBarTop.toDp() } + 2.dp, start = 10.dp, end = 10.dp, bottom = 12.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(originFraction, 0f)
                        scaleX = sx.value
                        scaleY = sy.value
                        this.alpha = alpha.value
                        translationY = dragY.coerceAtMost(0f)
                    }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = { if (dragY < -60f) dismiss() else dragY = 0f },
                            onDragCancel = { dragY = 0f },
                        ) { change, d ->
                            change.consume()
                            dragY += d
                            lastTouch = SystemClock.uptimeMillis()
                        }
                    }
                    .clip(RoundedCornerShape(32.dp))
                    .background(tones.container)
                    .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(32.dp))
                    .padding(18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val art = rememberArt(m.albumArt)
                    Box(
                        Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(tones.tonal),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        else Icon(Icons.Filled.MusicNote, null, tint = tones.onTonal, modifier = Modifier.size(28.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    AnimatedContent(
                        targetState = m.track to m.artist,
                        transitionSpec = {
                            (fadeIn(tween(220)) + slideInHorizontally(spring(dampingRatio = 0.8f, stiffness = 400f)) { it / 3 }) togetherWith
                                (fadeOut(tween(140)) + slideOutHorizontally(tween(180)) { -it / 3 })
                        },
                        label = "panelTrack",
                        modifier = Modifier.weight(1f),
                    ) { (track, artist) ->
                        Column {
                            Text(track, color = tones.onContainer, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (artist.isNotBlank()) {
                                Text(artist, color = tones.onContainer.copy(alpha = 0.7f), fontSize = 14.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    EqBars(m.isPlaying, Modifier.height(16.dp))
                }
                Spacer(Modifier.height(10.dp))
                Seek(repo, m, tones) { lastTouch = SystemClock.uptimeMillis() }
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Squishy(56.dp, 56.dp, tones.tonal, round = true, onClick = {
                        lastTouch = SystemClock.uptimeMillis(); repo.skipPrev()
                    }) { Icon(Icons.Filled.SkipPrevious, null, tint = tones.onTonal, modifier = Modifier.size(26.dp)) }
                    // play / pause morphs from a circle-ish pill into a rounder square while playing
                    val corner by animateDpAsState(if (m.isPlaying) 22.dp else 36.dp, spring(dampingRatio = 0.5f, stiffness = 500f), label = "pc")
                    Squishy(104.dp, 64.dp, tones.primary, corner = corner, onClick = {
                        lastTouch = SystemClock.uptimeMillis(); repo.togglePlayPause()
                    }) { PlayPauseIcon(m.isPlaying, tones.onPrimary, 30.dp) }
                    Squishy(56.dp, 56.dp, tones.tonal, round = true, onClick = {
                        lastTouch = SystemClock.uptimeMillis(); repo.skipNext()
                    }) { Icon(Icons.Filled.SkipNext, null, tint = tones.onTonal, modifier = Modifier.size(26.dp)) }
                }
            }
        }
    }

    @Composable
    private fun Seek(
        repo: DriftGlanceRepository,
        m: com.android.systemui.axdynamicbar.model.IslandEvent.Media,
        tones: PanelTones,
        onTouch: () -> Unit,
    ) {
        // position moves on its own between updates (the app only reports it now and then)
        var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
        LaunchedEffect(m.isPlaying) { while (m.isPlaying) { now = SystemClock.elapsedRealtime(); delay(250) } }
        val pos = if (m.isPlaying && m.positionUpdateTime > 0L) {
            m.position + ((now - m.positionUpdateTime) * m.playbackSpeed).toLong()
        } else m.position
        val live = if (m.duration > 0L) (pos.toFloat() / m.duration).coerceIn(0f, 1f) else m.progress.coerceIn(0f, 1f)
        var dragging by remember { mutableStateOf(false) }
        var dragValue by remember { mutableFloatStateOf(0f) }
        val value = if (dragging) dragValue else live
        Column(Modifier.fillMaxWidth()) {
            Slider(
                value = value,
                onValueChange = { dragging = true; dragValue = it; onTouch() },
                onValueChangeFinished = {
                    if (m.duration > 0L) repo.seekTo((dragValue * m.duration).toLong())
                    dragging = false
                },
                enabled = m.duration > 0L,
                colors = SliderDefaults.colors(
                    thumbColor = tones.primary,
                    activeTrackColor = tones.primary,
                    inactiveTrackColor = tones.tonal,
                    disabledThumbColor = tones.tonal,
                    disabledActiveTrackColor = tones.tonal,
                    disabledInactiveTrackColor = tones.tonal,
                ),
            )
            if (m.duration > 0L) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(time((value * m.duration).toLong()), color = tones.onContainer.copy(alpha = 0.7f), fontSize = 12.sp)
                    Text(time(m.duration), color = tones.onContainer.copy(alpha = 0.7f), fontSize = 12.sp)
                }
            }
        }
    }

    /** A button that squishes flat when pressed and bounces back. */
    @Composable
    private fun Squishy(
        w: androidx.compose.ui.unit.Dp,
        h: androidx.compose.ui.unit.Dp,
        color: Color,
        round: Boolean = false,
        corner: androidx.compose.ui.unit.Dp = 20.dp,
        onClick: () -> Unit,
        content: @Composable () -> Unit,
    ) {
        val src = remember { MutableInteractionSource() }
        val pressed by src.collectIsPressedAsState()
        val haptic = LocalHapticFeedback.current
        val sxv by animateFloatAsState(if (pressed) 1.08f else 1f, spring(dampingRatio = 0.4f, stiffness = 600f), label = "bx")
        val syv by animateFloatAsState(if (pressed) 0.84f else 1f, spring(dampingRatio = 0.4f, stiffness = 600f), label = "by")
        Box(
            Modifier.size(w, h)
                .graphicsLayer { scaleX = sxv; scaleY = syv }
                .clip(if (round) CircleShape else RoundedCornerShape(corner))
                .background(color)
                .clickable(src, indication = null) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            contentAlignment = Alignment.Center,
        ) { content() }
    }

    private data class PanelTones(
        val container: Color, val onContainer: Color,
        val primary: Color, val onPrimary: Color,
        val tonal: Color, val onTonal: Color,
    )

    /** Material You colors from the wallpaper. */
    @Composable
    private fun tones(): PanelTones {
        val context = LocalContext.current
        val conf = LocalConfiguration.current
        return remember(conf) {
            fun g(id: Int, fallback: Long) = runCatching { Color(context.getColor(id)) }.getOrElse { Color(fallback) }
            PanelTones(
                container = g(android.R.color.system_neutral1_900, 0xFF1C1B1F),
                onContainer = g(android.R.color.system_neutral1_50, 0xFFF4EFF4),
                primary = g(android.R.color.system_accent1_200, 0xFFD0BCFF),
                onPrimary = g(android.R.color.system_accent1_800, 0xFF381E72),
                tonal = g(android.R.color.system_accent2_700, 0xFF4A4458),
                onTonal = g(android.R.color.system_accent2_100, 0xFFE8DEF8),
            )
        }
    }

    private fun time(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0L)
        return "%d:%02d".format(s / 60, s % 60)
    }

    private class PanelOwner : LifecycleOwner, SavedStateRegistryOwner, OnBackPressedDispatcherOwner {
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
