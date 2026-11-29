/*
 * Copyright (C) 2026 bitDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.driftvane.glance

import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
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
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.animation.core.animateFloat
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
    /** bitDroid: the island activity (an install, upload...) shown instead of the player, by key. */
    private val activityKey = mutableStateOf<String?>(null)

    fun toggle(context: Context, repo: DriftGlanceRepository, originX: Float) {
        main.post { activityKey.value = null; if (view != null) dismiss() else show(context, repo, originX) }
    }

    /** Tap on an island activity: it opens up into a card right in the island. */
    fun toggleActivity(context: Context, repo: DriftGlanceRepository, key: String, originX: Float) {
        main.post { activityKey.value = key; if (view != null) dismiss() else show(context, repo, originX) }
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
            // Popup background "Blur": frost whatever's behind the card
            if (IslandPrefs.read(context).popup == 1) {
                flags = flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                blurBehindRadius = 64
            }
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
        val buttonsIn = remember { Animatable(0f) }
        LaunchedEffect(isOpen) {
            if (isOpen) launch {
                delay(150)
                buttonsIn.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 420f))
            } else buttonsIn.animateTo(0f, tween(120))
        }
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
        val actKey by activityKey
        val lives by IslandLive.events.collectAsStateWithLifecycle()
        // any island activity, by its key (Capsule style opens a card for all of them)
        val act = actKey?.let { k -> lives.firstOrNull {
            keyOf(it) == k || (it is com.android.systemui.axdynamicbar.model.IslandEvent.PromotedOngoing && it.sbn.key == k)
        } }
        // nothing to show any more: close
        LaunchedEffect(media, act, actKey) { if ((actKey == null && media == null) || (actKey != null && act == null)) dismiss() }

        var dragY by remember { mutableFloatStateOf(0f) }
        val ct = cookieTones()
        val look = rememberIslandLook()
        val popupStyle = look.popup
        // Capsule island: the exact cards from The Capsule Island app
        val capsule = look.style == 1
        val m = media
        if (actKey == null && m == null) return
        val capAccent = when {
            act != null -> accentOf(act, ct)
            m != null -> accentOf(m, ct)
            else -> ct.primary
        }
        Box(
            Modifier
                .fillMaxWidth()
                // starts right where the island is, so the island itself grows into the player
                .padding(top = 6.dp, start = 8.dp, end = 8.dp, bottom = 12.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier
                    .widthIn(max = if (capsule) 340.dp else 460.dp)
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
                    // the island's own black, Bloom inside (or frosted / Bloom-tinted, from
                    // Enhancements › Island › Popup background)
                    .clip(RoundedCornerShape(if (capsule) 34.dp else 42.dp))
                    .then(
                        if (capsule) Modifier.capsuleCardBackground(capAccent)
                            .then(if (look.outline) Modifier.border(1.5.dp, capAccent, RoundedCornerShape(34.dp)) else Modifier)
                        else when (popupStyle) {
                            1 -> Modifier.background(Color.Black.copy(alpha = 0.55f))
                            2 -> Modifier.background(
                                androidx.compose.ui.graphics.Brush.verticalGradient(
                                    listOf(ct.primary.copy(alpha = 0.35f).compositeOver(Color.Black), Color.Black)
                                )
                            )
                            else -> Modifier.background(Color.Black)
                        }
                    )
                    .then(
                        if (capsule) Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 16.dp)
                        else Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 14.dp)
                    ),
            ) {
              if (capsule && act != null) {
                CapsuleInfoCard(act, capAccent, ct)
              } else if (capsule && m != null) {
                CapsuleMediaCard(repo, m, capAccent) { lastTouch = SystemClock.uptimeMillis() }
              } else if (act is com.android.systemui.axdynamicbar.model.IslandEvent.PromotedOngoing) {
                ActivityCard(act, ct)
              } else if (act != null) {
                // Bloom style never opens other activities here; nothing to show
              } else if (m != null) {
                // Apple-style black, with the buttons and seek bar colored from the album art
                val art = rememberArt(m.albumArt)
                val glow = artColor(art) ?: ct.primary
                val at = remember(glow) { artTones(glow) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // tap the art or the title for the music app
                    Box(Modifier.clickable(remember { MutableInteractionSource() }, indication = null) { repo.openMusic(); dismiss() }) {
                        CookieArt(art, 64.dp, m.isPlaying, ct)
                    }
                    Spacer(Modifier.width(14.dp))
                    AnimatedContent(
                        targetState = m.track to m.artist,
                        transitionSpec = {
                            (fadeIn(tween(220)) + slideInHorizontally(spring(dampingRatio = 0.8f, stiffness = 400f)) { it / 3 }) togetherWith
                                (fadeOut(tween(140)) + slideOutHorizontally(tween(180)) { -it / 3 })
                        },
                        label = "panelTrack",
                        modifier = Modifier.weight(1f).clickable(remember { MutableInteractionSource() }, indication = null) {
                            repo.openMusic(); dismiss()
                        },
                    ) { (track, artist) ->
                        Column {
                            Text(track, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (artist.isNotBlank()) {
                                Text(artist, color = glow, fontSize = 14.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    EqBars(m.isPlaying, Modifier.height(16.dp), glow)
                }
                Spacer(Modifier.height(10.dp))
                WavySeek(repo, m, glow, Color.White.copy(alpha = 0.25f), Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                CookieButtonGroup(
                    playing = m.isPlaying,
                    tones = at,
                    onPrev = { lastTouch = SystemClock.uptimeMillis(); repo.skipPrev() },
                    onToggle = { lastTouch = SystemClock.uptimeMillis(); repo.togglePlayPause() },
                    onNext = { lastTouch = SystemClock.uptimeMillis(); repo.skipNext() },
                    modifier = Modifier.fillMaxWidth().graphicsLayer {
                        this.alpha = buttonsIn.value.coerceIn(0f, 1f)
                        translationY = (1f - buttonsIn.value) * 10.dp.toPx()
                    },
                )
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
        val dark = rememberGlanceDark()
        return remember(conf, dark) {
            fun g(id: Int, fallback: Long) = runCatching { Color(context.getColor(id)) }.getOrElse { Color(fallback) }
            if (dark) return@remember PanelTones(
                container = g(android.R.color.system_accent2_800, 0xFF332D41),
                onContainer = g(android.R.color.system_accent1_100, 0xFFEADDFF),
                primary = g(android.R.color.system_accent1_200, 0xFFD0BCFF),
                onPrimary = g(android.R.color.system_accent1_900, 0xFF21005D),
                tonal = g(android.R.color.system_accent1_700, 0xFF4F378B),
                onTonal = g(android.R.color.system_accent1_100, 0xFFEADDFF),
            )
            PanelTones(
                container = g(android.R.color.system_accent1_200, 0xFFD0BCFF),
                onContainer = g(android.R.color.system_accent1_900, 0xFF21005D),
                primary = g(android.R.color.system_accent1_700, 0xFF4F378B),
                onPrimary = g(android.R.color.system_accent1_50, 0xFFF6EDFF),
                tonal = g(android.R.color.system_accent1_300, 0xFFB69DF8),
                onTonal = g(android.R.color.system_accent1_900, 0xFF21005D),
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

/** The island's live activities, so the island card can follow an install's progress. */
object IslandLive {
    val events = kotlinx.coroutines.flow.MutableStateFlow<List<com.android.systemui.axdynamicbar.model.IslandEvent>>(emptyList())
}

/**
 * An island activity opened up (an install, a download, an upload): app, title, text and a
 * Bloom progress bar. Tap the progress bar to open the app.
 */
@Composable
private fun ActivityCard(e: com.android.systemui.axdynamicbar.model.IslandEvent.PromotedOngoing, ct: CookieTones) {
    val context = androidx.compose.ui.platform.LocalContext.current
    // tap anywhere on the card to open the app (the download, the install, the upload...)
    val openIt = {
        runCatching {
            val opts = android.app.ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
                android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle()
            e.sbn.notification.contentIntent?.send(context, 0, null, null, null, null, opts)
                ?: context.packageManager.getLaunchIntentForPackage(e.sbn.packageName)?.let {
                    it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK); context.startActivity(it)
                }
        }
        DriftGlanceBarPanel.dismiss()
    }
    Column(Modifier.clickable(remember { MutableInteractionSource() }, indication = null) { openIt() }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CookieShape).background(ct.tonal), contentAlignment = Alignment.Center) {
                e.appIcon?.let { d ->
                    val bmp = remember(d) { runCatching { d.toBitmap(96, 96).asImageBitmap() }.getOrNull() }
                    if (bmp != null) androidx.compose.foundation.Image(bmp, null, Modifier.size(26.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(e.title.ifBlank { e.appName }, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = e.text.ifBlank { e.appName }
                if (sub.isNotBlank()) Text(sub, color = ct.primary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(ct.tonal)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) { Text("Open", color = ct.onTonal, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        }
        Spacer(Modifier.height(14.dp))
        val anim by androidx.compose.animation.core.animateFloatAsState(e.progress.coerceIn(0f, 1f), label = "actp")
        val spin by androidx.compose.animation.core.rememberInfiniteTransition(label = "ind").animateFloat(
            0f, 1f, androidx.compose.animation.core.infiniteRepeatable(tween(1200)), label = "indv")
        Box(
            Modifier.fillMaxWidth().height(28.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.16f)))
            if (e.progress >= 0f && !e.isIndeterminate) {
                Box(Modifier.fillMaxWidth(anim).height(10.dp).clip(RoundedCornerShape(50)).background(ct.primary))
            } else {
                Box(Modifier.fillMaxWidth(0.3f).height(10.dp).graphicsLayer { translationX = size.width * (spin * 3.3f - 1f) }
                    .clip(RoundedCornerShape(50)).background(ct.primary))
            }
        }
        if (e.progress >= 0f && !e.isIndeterminate) Text("${(e.progress * 100).toInt()}% · tap to open",
            color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
        else Text("tap to open", color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
    }
}

/** Button colors from one album color: a bright play button, darker tinted skip buttons. */
internal fun artTones(c: Color): CookieTones {
    fun mix(a: Color, b: Color, t: Float) = Color(a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, 1f)
    val bright = mix(c, Color.White, 0.15f)
    val dark = mix(c, Color.Black, 0.62f)
    val onBright = if (bright.red * 0.299f + bright.green * 0.587f + bright.blue * 0.114f > 0.6f) Color(0xFF111114) else Color.White
    return CookieTones(
        container = Color.Black, onContainer = Color.White,
        tonal = dark, onTonal = mix(c, Color.White, 0.55f),
        primary = bright, onPrimary = onBright,
    )
}
