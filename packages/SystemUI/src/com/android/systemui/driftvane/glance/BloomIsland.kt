/*
 * SPDX-FileCopyrightText: bitDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.driftvane.glance

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.positionInWindow
import android.app.ActivityOptions
import android.app.PendingIntent
import android.graphics.drawable.Drawable
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.onSizeChanged
import com.android.systemui.axdynamicbar.model.IslandEvent
import com.android.systemui.axdynamicbar.ui.AxDynamicBarChipViewModel
import kotlinx.coroutines.delay

/**
 * bitDroid Bloom Island: a black island that wraps the camera, like a dynamic island. It shows
 * what's going on right now: a call, a running timer or stopwatch, navigation and other live
 * notifications, an alarm, plugging in, and your music. It morphs between them with a squishy
 * spring. Tap: music opens the mini player; anything else opens its app. Hold: opens the app.
 * Settings › bitDroid enhancements › Bloom Island (Secure "bitdroid_island", on by default).
 */
/** Space the island may use (set by the status bar) and the width it uses (read by the status bar). */
/** The app on screen right now, so the island can hide the activity that belongs to it. */
object IslandForeground {
    val pkg = kotlinx.coroutines.flow.MutableStateFlow("")
    init {
        runCatching {
            com.android.systemui.shared.system.TaskStackChangeListeners.getInstance().registerTaskStackListener(
                object : com.android.systemui.shared.system.TaskStackChangeListener {
                    override fun onTaskMovedToFront(taskInfo: android.app.ActivityManager.RunningTaskInfo) {
                        pkg.value = taskInfo.topActivity?.packageName ?: taskInfo.baseActivity?.packageName ?: ""
                    }
                }
            )
        }
    }
}

object BloomIslandSpace {
    /** Widest the island may be while staying centered and leaving the clock, Wi-Fi, cell and battery visible. */
    val maxWidthPx = kotlinx.coroutines.flow.MutableStateFlow(Int.MAX_VALUE)
    /** What the island (with its bubble) currently takes, 0 when hidden. */
    val widthPx = kotlinx.coroutines.flow.MutableStateFlow(0)
}

@Composable
fun BloomIsland(vm: AxDynamicBarChipViewModel, isOnKeyguard: Boolean) {
    val repo = DriftGlanceRepository.instance
    val on by vm.interactor.settings.islandOn.collectAsStateWithLifecycle()
    val ui by vm.interactor.uiState.collectAsStateWithLifecycle()
    val glanceMedia = repo?.media?.mediaEvent?.collectAsStateWithLifecycle()?.value
    val lives = ui.events.filter {
        it is IslandEvent.Call || it is IslandEvent.Timer || it is IslandEvent.Stopwatch ||
            it is IslandEvent.Alarm || it is IslandEvent.PromotedOngoing ||
            (it is IslandEvent.Charging && !isOnKeyguard) || it is IslandEvent.AudioRecording
    }
    // like iOS: no music island while you're inside the app that's playing it; it drops into the
    // island the moment you leave the app
    val fg by IslandForeground.pkg.collectAsStateWithLifecycle()
    // paused for 2 minutes: the music leaves the island until something plays again
    var pausedLong by remember { mutableStateOf(false) }
    LaunchedEffect(glanceMedia?.isPlaying, glanceMedia?.track) {
        pausedLong = false
        if (glanceMedia != null && !glanceMedia!!.isPlaying) { kotlinx.coroutines.delay(120_000); pausedLong = true }
    }
    val media = glanceMedia?.takeIf {
        it.track.isNotBlank() && !isOnKeyguard && !pausedLong && (it.packageName.isEmpty() || it.packageName != fg)
    }
    SideEffect { IslandLive.events.value = lives }
    val all = if (!on) emptyList() else (lives + listOfNotNull(media)).distinctBy { keyOf(it) }
    val event: IslandEvent? = all.getOrNull(0)
    val maxPx by BloomIslandSpace.maxWidthPx.collectAsStateWithLifecycle()
    val look = rememberIslandLook()
    // two at once: the island splits, one activity on each side of the camera
    val second: IslandEvent? = all.getOrNull(1)
    LaunchedEffect(event == null) { if (event == null) BloomIslandSpace.widthPx.value = 0 }
    // the camera hole: leave a gap for it in the middle of the island
    val view = LocalView.current
    val gap = remember(view) {
        val d = view.resources.displayMetrics.density
        val cut = view.rootWindowInsets?.displayCutout?.boundingRects?.firstOrNull { it.top == 0 }
        ((cut?.width() ?: (30 * d).toInt()) / d + 10f).dp
    }

    AnimatedVisibility(
        visible = event != null,
        enter = fadeIn(tween(140)) + scaleIn(spring(dampingRatio = 0.55f, stiffness = 300f), initialScale = 2.2f,
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)),
        exit = fadeOut(tween(160)) + scaleOut(tween(200), targetScale = 0.4f),
    ) {
        val shown = remember { mutableStateHolder<IslandEvent?>(null) }
        if (event != null) shown.value = event
        val e = shown.value ?: return@AnimatedVisibility
        val density = androidx.compose.ui.platform.LocalDensity.current
        // each side of the camera gets the same width: as wide as the content wants, but never
        // more than the status bar can give on both sides
        val bubbleDp = 0.dp
        val sideMax = with(density) {
            if (maxPx == Int.MAX_VALUE) 64.dp else maxOf((maxPx.toDp() - gap) / 2 - bubbleDp - 8.dp, 22.dp)
        }
        Row(
            Modifier.onSizeChanged { BloomIslandSpace.widthPx.value = it.width },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (look.style == 1) CapsuleIsland(all, gap, repo, sideMax, look)
            else IslandBody(e, gap, repo, sideMax, second)
        }
    }
}

private class Holder<T>(var value: T)
private fun <T> mutableStateHolder(v: T) = Holder(v)

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun IslandBody(e: IslandEvent, gap: androidx.compose.ui.unit.Dp, repo: DriftGlanceRepository?, sideMax: androidx.compose.ui.unit.Dp,
                       second: IslandEvent? = null) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var centerX by remember { mutableFloatStateOf(0f) }
    val tones = cookieTones()
    val view = LocalView.current
    // Sized from the camera itself and centered on it (the status bar doesn't center it on the
    // lens), so the black always covers the whole camera with an even, slim border around it.
    val d = view.resources.displayMetrics.density
    val cutRect = remember(view) { view.rootWindowInsets?.displayCutout?.boundingRects?.firstOrNull { it.top == 0 } }
    // size and position tweaks from Enhancements › Island (all 100% / 0 by default)
    val look = rememberIslandLook()
    val islandH = remember(cutRect, look.h) {
        val camDp = (cutRect?.let { minOf(it.width(), it.height()) } ?: (26 * d).toInt()) / d
        ((camDp + 7f).coerceIn(31f, 37f) * look.h).dp
    }
    var shiftY by remember { mutableFloatStateOf(0f) }
    Box(
        Modifier
            .onGloballyPositioned { c ->
                val cam = cutRect ?: return@onGloballyPositioned
                val top = c.positionInWindow().y
                shiftY = cam.exactCenterY() - (top + c.size.height / 2f)
            }
            .graphicsLayer {
                translationY = shiftY + look.yDp * d
                translationX = look.xDp * d
            }
            .height(islandH)
            .onGloballyPositioned { centerX = it.boundsInWindow().center.x }
            .clip(RoundedCornerShape(50))
            .background(Color.Black)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { tapIsland(e, context, repo, centerX); haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (e is IslandEvent.Media) repo?.openMusic() else open(context, e)
                },
            )
            .animateContentSize(spring(dampingRatio = 0.62f, stiffness = 380f)),
        contentAlignment = Alignment.Center,
    ) {
        if (second != null) {
            // split island: the first activity on the left, the second on the right; each side
            // opens its own card
            Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(islandH - 4.dp).clip(CircleShape).combinedClickable(
                        interactionSource = remember { MutableInteractionSource() }, indication = null,
                        onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); tapIsland(e, context, repo, centerX) },
                        onLongClick = { if (e is IslandEvent.Media) repo?.openMusic() else open(context, e) },
                    ),
                    contentAlignment = Alignment.Center,
                ) { MiniFace(e, tones) }
                Spacer(Modifier.width(gap))
                Box(
                    Modifier.size(islandH - 4.dp).clip(CircleShape).combinedClickable(
                        interactionSource = remember { MutableInteractionSource() }, indication = null,
                        onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); tapIsland(second, context, repo, centerX) },
                        onLongClick = { if (second is IslandEvent.Media) repo?.openMusic() else open(context, second) },
                    ),
                    contentAlignment = Alignment.Center,
                ) { MiniFace(second, tones) }
            }
        } else AnimatedContent(
            e,
            contentKey = { keyOf(it) },
            transitionSpec = {
                (fadeIn(tween(220, 80)) + scaleIn(initialScale = 0.85f)) togetherWith
                    (fadeOut(tween(120)) + scaleOut(targetScale = 0.85f))
            },
            label = "island",
        ) { ev ->
            Row(
                Modifier.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val side = minOf(wantedSide(ev) * look.w, sideMax)
                Box(Modifier.width(side), contentAlignment = Alignment.CenterStart) { Left(ev, tones) }
                Box(Modifier.width(gap), contentAlignment = Alignment.Center) {
                    // Halo: while charging, a ring fills up around the camera itself
                    if (ev is IslandEvent.Charging) CameraRing(ev.level / 100f, islandH - 4.dp)
                }
                Box(Modifier.width(side), contentAlignment = Alignment.CenterEnd) { Right(ev, tones) }
            }
        }
    }
}

/** How wide each side of the island would like to be for this activity. */
internal fun wantedSide(e: IslandEvent): androidx.compose.ui.unit.Dp = when (e) {
    is IslandEvent.Media -> 52.dp
    is IslandEvent.Charging -> 64.dp
    is IslandEvent.Call, is IslandEvent.Timer, is IslandEvent.Stopwatch -> 76.dp
    is IslandEvent.Alarm, is IslandEvent.AudioRecording -> 70.dp
    is IslandEvent.PromotedOngoing -> if (isNav(e)) 84.dp else if (e.shortText.isNotBlank() && e.progress < 0f) 70.dp else 34.dp
    else -> 60.dp
}

internal fun keyOf(e: IslandEvent): String = when (e) {
    is IslandEvent.Media -> "media"
    else -> e.id
}

internal fun open(context: android.content.Context, e: IslandEvent) {
    val pi: PendingIntent? = when (e) {
        is IslandEvent.Call -> e.sbn.notification.contentIntent
        is IslandEvent.PromotedOngoing -> e.sbn.notification.contentIntent
        else -> null
    }
    runCatching {
        val opts = ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle()
        pi?.send(context, 0, null, null, null, null, opts)
    }
}

@Composable
internal fun Left(e: IslandEvent, tones: CookieTones) {
    when (e) {
        is IslandEvent.Media -> CookieArt(rememberArt(e.albumArt), 22.dp, e.isPlaying, tones)
        is IslandEvent.Call -> Glyph(Icons.Filled.Call, Color(0xFF6DD58C))
        is IslandEvent.Timer -> Glyph(Icons.Filled.Timer, Color(0xFFFFB547))
        is IslandEvent.Stopwatch -> Glyph(Icons.Filled.Timer, Color(0xFF8AB4F8))
        is IslandEvent.Alarm -> Glyph(Icons.Filled.Alarm, Color(0xFFFFB547))
        is IslandEvent.Charging -> IslandBattery(e.level)
        is IslandEvent.AudioRecording -> Glyph(Icons.Filled.Mic, Color(0xFFFF6B6B))
        is IslandEvent.PromotedOngoing -> if (isNav(e)) TurnArrow(turnDir(e), Color(0xFF34C759)) else AppIcon(e.appIcon)
        else -> {}
    }
}

private fun navText(e: IslandEvent.PromotedOngoing) = "${e.title} ${e.text} ${e.shortText}"

internal fun isNav(e: IslandEvent.PromotedOngoing): Boolean =
    e.sbn.notification.category == android.app.Notification.CATEGORY_NAVIGATION ||
        e.sbn.packageName.contains("maps", ignoreCase = true) ||
        Regex("\\b(turn|exit|continue|head|merge|keep)\\b", RegexOption.IGNORE_CASE).containsMatchIn(navText(e))

/** Which way the next turn goes: -1 left, 1 right, 0 straight, 2 U-turn. */
private fun turnDir(e: IslandEvent.PromotedOngoing): Int {
    val t = navText(e).lowercase()
    return when {
        "u-turn" in t || "u turn" in t -> 2
        "left" in t -> -1
        "right" in t -> 1
        else -> 0
    }
}

/** A green turn arrow, drawn (no icon pack needed). */
@Composable
private fun TurnArrow(dir: Int, color: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
        val w = size.width; val h = size.height
        val st = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.14f, cap = androidx.compose.ui.graphics.StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round)
        val p = androidx.compose.ui.graphics.Path()
        when (dir) {
            0 -> { p.moveTo(w * 0.5f, h * 0.92f); p.lineTo(w * 0.5f, h * 0.12f)
                   p.moveTo(w * 0.22f, h * 0.38f); p.lineTo(w * 0.5f, h * 0.1f); p.lineTo(w * 0.78f, h * 0.38f) }
            2 -> { p.moveTo(w * 0.7f, h * 0.92f); p.lineTo(w * 0.7f, h * 0.4f)
                   p.cubicTo(w * 0.7f, h * 0.05f, w * 0.25f, h * 0.05f, w * 0.25f, h * 0.4f); p.lineTo(w * 0.25f, h * 0.7f)
                   p.moveTo(w * 0.08f, h * 0.55f); p.lineTo(w * 0.25f, h * 0.72f); p.lineTo(w * 0.42f, h * 0.55f) }
            else -> {
                val s = dir.toFloat() // 1 right, -1 left
                val cx = w * 0.5f
                p.moveTo(cx - s * w * 0.22f, h * 0.92f); p.lineTo(cx - s * w * 0.22f, h * 0.5f)
                p.quadraticTo(cx - s * w * 0.22f, h * 0.3f, cx, h * 0.3f); p.lineTo(cx + s * w * 0.36f, h * 0.3f)
                p.moveTo(cx + s * w * 0.14f, h * 0.1f); p.lineTo(cx + s * w * 0.38f, h * 0.3f); p.lineTo(cx + s * w * 0.14f, h * 0.5f)
            }
        }
        drawPath(p, color, style = st)
    }
}

internal fun navDistance(e: IslandEvent.PromotedOngoing): String? =
    Regex("(\\d+(?:[.,]\\d+)?\\s?(?:ft|mi|m|km|yd))", RegexOption.IGNORE_CASE).find(navText(e))?.value

/** The detached bubble for a second live activity. */
@Composable
private fun Bubble(e: IslandEvent, repo: DriftGlanceRepository?) {
    val context = LocalContext.current
    val tones = cookieTones()
    Box(
        Modifier.padding(start = 6.dp).size(30.dp).clip(CircleShape).background(Color.Black)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null,
                onClick = { if (e is IslandEvent.Media) repo?.let { DriftGlanceBarPanel.toggle(context, it, 0f) } else open(context, e) },
            ),
        contentAlignment = Alignment.Center,
    ) {
        when (e) {
            is IslandEvent.Media -> CookieArt(rememberArt(e.albumArt), 22.dp, e.isPlaying, tones)
            is IslandEvent.PromotedOngoing -> if (isNav(e)) TurnArrow(turnDir(e), Color(0xFF34C759)) else AppIcon(e.appIcon)
            else -> Box(Modifier.size(20.dp)) { Left(e, tones) }
        }
    }
}

@Composable
internal fun Right(e: IslandEvent, tones: CookieTones) {
    when (e) {
        is IslandEvent.Media -> EqBars(e.isPlaying, artColor(rememberArt(e.albumArt)) ?: tones.primary)
        is IslandEvent.Call -> Label(ticking { now -> fmtClock(now - e.callStartTimeMs) }, Color(0xFF6DD58C))
        is IslandEvent.Timer -> Label(
            if (e.isPaused) "Paused" else ticking { now -> fmtClock((e.endTimeMs - now).coerceAtLeast(0)) },
            Color(0xFFFFB547))
        is IslandEvent.Stopwatch -> Label(ticking { now -> fmtClock(now - e.startTimeMs) }, Color(0xFF8AB4F8))
        is IslandEvent.Alarm -> Label(e.label.ifBlank { "Alarm" }, Color(0xFFFFB547))
        is IslandEvent.Charging -> Label("${e.level}%", Color(0xFF6DD58C))
        is IslandEvent.AudioRecording -> Label("Rec", Color(0xFFFF6B6B))
        is IslandEvent.PromotedOngoing -> if (isNav(e)) Label(navDistance(e) ?: e.shortText.ifBlank { e.title }, Color(0xFF34C759))
            else if (e.progress >= 0f || e.isIndeterminate) ProgressRing(e.progress, e.isIndeterminate)
            else if (e.shortText.isNotBlank()) Label(e.shortText, Color.White)
            else ProgressRing(-1f, true)
        else -> {}
    }
}

/** Re-reads [value] every second so clocks and countdowns tick. */
@Composable
private fun ticking(value: (Long) -> String): String {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
    return value(now)
}

private fun fmtClock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

@Composable
private fun Glyph(icon: ImageVector, tint: Color) =
    Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))

@Composable
private fun Label(text: String, color: Color) =
    Text(text, color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
        overflow = TextOverflow.Ellipsis)

@Composable
private fun AppIcon(d: Drawable?) {
    val img: ImageBitmap? = rememberArt(d)
    if (img != null) Image(img, null, Modifier.size(20.dp).clip(CircleShape), contentScale = ContentScale.Crop)
    else Box(Modifier.size(18.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.3f)))
}

/** Three little bars that bounce while music plays. */
@Composable
private fun EqBars(playing: Boolean, color: Color) {
    val tr = rememberInfiniteTransition(label = "eq")
    Row(Modifier.height(16.dp), verticalAlignment = Alignment.Bottom) {
        listOf(420, 560, 360, 500).forEachIndexed { i, ms ->
            val h by tr.animateFloat(0.25f, 1f, infiniteRepeatable(tween(ms, easing = LinearEasing), RepeatMode.Reverse), label = "b$i")
            Box(Modifier.padding(horizontal = 1.dp).width(3.dp).height((16 * (if (playing) h else 0.25f)).dp)
                .clip(RoundedCornerShape(2.dp)).background(color))
        }
    }
}

/** The album art's main color, brightened so it glows on black (the iOS waveform look). */
@Composable
internal fun artColor(img: ImageBitmap?): Color? = remember(img) {
    img ?: return@remember null
    runCatching {
        val b = android.graphics.Bitmap.createScaledBitmap(img.asAndroidBitmap(), 1, 1, true)
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(b.getPixel(0, 0), hsv)
        hsv[1] = (hsv[1] * 1.2f).coerceAtMost(1f)
        hsv[2] = hsv[2].coerceAtLeast(0.85f)
        Color(android.graphics.Color.HSVToColor(hsv))
    }.getOrNull()
}

/** The iOS-style charging battery: a rounded outline that fills up to the level in green. */
@Composable
private fun IslandBattery(level: Int) {
    val fill by androidx.compose.animation.core.animateFloatAsState(
        level.coerceIn(0, 100) / 100f, tween(900), label = "fill")
    androidx.compose.foundation.Canvas(Modifier.width(30.dp).height(15.dp)) {
        val stroke = 1.6.dp.toPx()
        val bodyW = size.width - 3.dp.toPx()
        val r = 4.dp.toPx()
        drawRoundRect(Color.White.copy(alpha = 0.45f), size = androidx.compose.ui.geometry.Size(bodyW, size.height),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(r), style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
        drawRoundRect(Color.White.copy(alpha = 0.45f), topLeft = androidx.compose.ui.geometry.Offset(bodyW + 0.8.dp.toPx(), size.height * 0.32f),
            size = androidx.compose.ui.geometry.Size(2.dp.toPx(), size.height * 0.36f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.dp.toPx()))
        val inset = stroke + 1.dp.toPx()
        drawRoundRect(Color(0xFF34C759), topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
            size = androidx.compose.ui.geometry.Size((bodyW - inset * 2) * fill, size.height - inset * 2),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(r - inset / 2))
    }
}

/** Halo: a ring around the camera that fills with the battery level while charging. */
@Composable
private fun CameraRing(level: Float, size: androidx.compose.ui.unit.Dp) {
    val glow by androidx.compose.animation.core.rememberInfiniteTransition(label = "halo").animateFloat(
        0.55f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1400),
            androidx.compose.animation.core.RepeatMode.Reverse), label = "glow")
    val fill by androidx.compose.animation.core.animateFloatAsState(level.coerceIn(0f, 1f),
        androidx.compose.animation.core.spring(0.8f, 80f), label = "fill")
    androidx.compose.foundation.Canvas(Modifier.size(size)) {
        val sw = 2.4.dp.toPx()
        val st = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        val tl = androidx.compose.ui.geometry.Offset(sw / 2, sw / 2)
        val sz = androidx.compose.ui.geometry.Size(this.size.width - sw, this.size.height - sw)
        drawArc(Color.White.copy(alpha = 0.14f), 0f, 360f, false, tl, sz, style = st)
        drawArc(Color(0xFF34C759).copy(alpha = glow), -90f, 360f * fill, false, tl, sz, style = st)
    }
}

/** A small progress ring (downloads, installs, uploads); spins when there's no number. */
@Composable
private fun ProgressRing(progress: Float, indeterminate: Boolean) {
    val spin by androidx.compose.animation.core.rememberInfiniteTransition(label = "ring").animateFloat(
        0f, 360f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1100,
            easing = androidx.compose.animation.core.LinearEasing)), label = "spin")
    androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
        val sw = 2.6.dp.toPx()
        val st = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        val sz = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw)
        val tl = androidx.compose.ui.geometry.Offset(sw / 2, sw / 2)
        drawArc(Color.White.copy(alpha = 0.22f), 0f, 360f, false, tl, sz, style = st)
        if (indeterminate || progress < 0f) drawArc(Color(0xFF0A84FF), spin - 90f, 90f, false, tl, sz, style = st)
        else drawArc(Color(0xFF0A84FF), -90f, 360f * progress.coerceIn(0f, 1f), false, tl, sz, style = st)
    }
}

/** What a tap on one activity does: music and installs open their card in the island. */
internal fun tapIsland(e: IslandEvent, context: android.content.Context, repo: DriftGlanceRepository?, centerX: Float) {
    when (e) {
        is IslandEvent.Media -> repo?.let { DriftGlanceBarPanel.toggle(context, it, centerX) }
        // an install/download opens up in the island; long-press opens the app
        is IslandEvent.PromotedOngoing -> if (!isNav(e) && repo != null)
            DriftGlanceBarPanel.toggleActivity(context, repo, e.sbn.key, centerX) else open(context, e)
        else -> open(context, e)
    }
}

/** One activity squeezed to a single icon, for the split island. */
@Composable
private fun MiniFace(e: IslandEvent, tones: CookieTones) {
    when (e) {
        is IslandEvent.Media -> CookieArt(rememberArt(e.albumArt), 24.dp, e.isPlaying, tones)
        is IslandEvent.PromotedOngoing -> if (isNav(e)) TurnArrow(turnDir(e), Color(0xFF34C759)) else AppIcon(e.appIcon)
        else -> Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) { Left(e, tones) }
    }
}
