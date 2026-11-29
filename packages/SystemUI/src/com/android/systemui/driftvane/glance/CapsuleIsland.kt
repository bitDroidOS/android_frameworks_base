package com.android.systemui.driftvane.glance

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.systemui.axdynamicbar.model.IslandEvent
import kotlinx.coroutines.delay

/**
 * bitDroid "Capsule" island (Enhancements › Island › Style).
 *
 * One black capsule around the camera: the app's own colored tile on the left, its name or
 * time on the right fading out at the edge, and a glowing outline in the app's color. With more
 * than one activity a little bracket peeks out of the side; swipe the capsule (or tap the
 * bracket) to flip to the next one, and it flips by itself every few seconds.
 */
@Composable
internal fun CapsuleIsland(
    all: List<IslandEvent>,
    gap: Dp,
    repo: DriftGlanceRepository?,
    sideMax: Dp,
    look: IslandLook,
) {
    if (all.isEmpty()) return
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val view = LocalView.current
    val tones = cookieTones()
    val d = view.resources.displayMetrics.density

    var idx by remember { mutableIntStateOf(0) }
    var dir by remember { mutableIntStateOf(1) }
    val n = all.size
    val e = all[idx.mod(n)]
    fun step(by: Int) {
        if (n < 2) return
        dir = by
        idx = (idx + by).mod(n)
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    // flips by itself while there's more than one, like the Now Bar
    LaunchedEffect(n, idx) { if (n > 1) { delay(6000); dir = 1; idx = (idx + 1).mod(n) } }

    val cutRect = remember(view) { view.rootWindowInsets?.displayCutout?.boundingRects?.firstOrNull { it.top == 0 } }
    // same sizing as The Capsule Island app: hugs the camera, 105% tall and 75% wide at the
    // default settings (your Width/Height sliders scale from there)
    val camDp = remember(cutRect) { (cutRect?.let { minOf(it.width(), it.height()) } ?: (26 * d).toInt()) / d }
    val islandH = ((camDp + 6f).coerceIn(28f, 36f) * 1.05f * look.h).dp
    val capGap = (camDp + 4f).dp
    var shiftY by remember { mutableFloatStateOf(0f) }
    var centerX by remember { mutableFloatStateOf(0f) }

    val accent by animateColorAsState(accentOf(e, tones), tween(380), label = "capsuleAccent")
    // never wider than the room between the clock and the status icons
    val side = minOf(capsuleSide(e) * (0.75f * look.w), sideMax)

    Row(verticalAlignment = Alignment.CenterVertically) {
        Bracket(visible = n > 1, left = true, h = islandH, onTap = { step(-1) })
        Box(
            Modifier
                .onGloballyPositioned { c ->
                    val cam = cutRect ?: return@onGloballyPositioned
                    val top = c.positionInWindow().y
                    shiftY = cam.exactCenterY() - (top + c.size.height / 2f)
                    centerX = c.boundsInWindow().center.x
                }
                .graphicsLayer {
                    translationY = shiftY + look.yDp * d
                    translationX = look.xDp * d
                }
                .height(islandH)
                .clip(RoundedCornerShape(50))
                // plain black: blends into the camera like a real island. Optional app-color
                // border from Enhancements › Island › Color border
                .background(Color.Black)
                .then(if (look.outline) Modifier.border(1.5.dp, accent, RoundedCornerShape(50)) else Modifier)
                .capsuleGestures(
                    onTap = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); tapCapsule(e, context, repo, centerX) },
                    onLong = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (e is IslandEvent.Media) repo?.openMusic() else open(context, e)
                    },
                    onSwipe = { dx -> if (dx < 0) step(1) else step(-1) },
                )
                .animateContentSize(spring(dampingRatio = 0.7f, stiffness = 420f)),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                e,
                contentKey = { keyOf(it) },
                transitionSpec = {
                    (slideInHorizontally(spring(dampingRatio = 0.8f, stiffness = 500f)) { it * dir / 3 } + fadeIn(tween(220)))
                        .togetherWith(slideOutHorizontally(tween(200)) { -it * dir / 3 } + fadeOut(tween(160)))
                },
                label = "capsule",
            ) { ev ->
                Row(Modifier.padding(horizontal = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    // Samsung: the tile fills the pill with a thin black rim
                    Box(Modifier.width(side), contentAlignment = Alignment.CenterStart) {
                        CapsuleTile(ev, islandH - 6.dp, accentOf(ev, tones), tones)
                    }
                    Spacer(Modifier.width(capGap))
                    Box(Modifier.width(side).padding(end = 6.dp), contentAlignment = Alignment.CenterEnd) {
                        FadingLabel(ev, tones)
                    }
                }
            }
        }
        Bracket(visible = n > 1, left = false, h = islandH, onTap = { step(1) })
    }
}

/**
 * Like The Capsule Island app: one tap drops a card out of the island for everything (music
 * player, download, timer, call, recording, charging); tap the card to open the app.
 */
private fun tapCapsule(e: IslandEvent, context: android.content.Context, repo: DriftGlanceRepository?, centerX: Float) {
    when {
        repo == null -> open(context, e)
        e is IslandEvent.Media -> DriftGlanceBarPanel.toggle(context, repo, centerX)
        else -> DriftGlanceBarPanel.toggleActivity(context, repo, keyOf(e), centerX)
    }
}

/** The ")" that peeks out when there's another activity waiting. */
@Composable
private fun Bracket(visible: Boolean, left: Boolean, h: Dp, onTap: () -> Unit) {
    Box(
        Modifier.width(if (visible) 9.dp else 0.dp).height(h).combinedClickable(
            interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onTap,
        ),
    ) {
        if (!visible) return@Box
        Canvas(Modifier.width(9.dp).fillMaxHeight()) {
            val w = 3.dp.toPx()
            val r = size.height * 0.46f
            val cx = if (left) size.width + r - w * 1.2f else -r + w * 1.2f
            drawArc(
                color = Color.Black.copy(alpha = 0.45f),
                startAngle = if (left) 150f else -30f,
                sweepAngle = 60f,
                useCenter = false,
                topLeft = Offset(cx - r, size.height / 2 - r),
                size = Size(r * 2, r * 2),
                style = Stroke(w, cap = StrokeCap.Round),
            )
        }
    }
}

@Composable
internal fun CapsuleTile(e: IslandEvent, size: Dp, accent: Color, tones: CookieTones) {
    when (e) {
        // Samsung: music gets a wide rounded tile of the album art
        is IslandEvent.Media -> {
            val box = Modifier.width(size * 1.8f).height(size).clip(RoundedCornerShape(size * 0.42f))
            val art = rememberArt(e.albumArt)
            if (art != null) Image(art, null, box, contentScale = ContentScale.Crop)
            else Box(box.background(accent))
        }
        is IslandEvent.PromotedOngoing -> {
            val box = Modifier.size(size).clip(RoundedCornerShape(size * 0.32f))
            val icon = rememberArt(e.appIcon)
            if (icon != null) Image(icon, null, box, contentScale = ContentScale.Crop)
            else Box(box.background(accent))
        }
        // Samsung: a solid square in the app's color with a light glyph
        else -> Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.32f)).background(accent),
            contentAlignment = Alignment.Center) {
            when (e) {
                is IslandEvent.Charging -> TileGlyph(Icons.Filled.BatteryChargingFull, Color(0xFFF1ECFF), size)
                is IslandEvent.Call -> TileGlyph(Icons.Filled.Call, Color(0xFFF1ECFF), size)
                is IslandEvent.Timer, is IslandEvent.Stopwatch -> TileGlyph(Icons.Filled.Timer, Color(0xFFF1ECFF), size)
                is IslandEvent.Alarm -> TileGlyph(Icons.Filled.Alarm, Color(0xFFF1ECFF), size)
                is IslandEvent.AudioRecording -> TileGlyph(Icons.Filled.Mic, Color(0xFFF1ECFF), size)
                else -> Left(e, tones)
            }
        }
    }
}

@Composable
private fun TileGlyph(icon: ImageVector, tint: Color, size: Dp) =
    Icon(icon, null, tint = tint, modifier = Modifier.size(size * 0.6f))

/** Samsung: the song title or app name fading out at the edge, or a white live time. */
@Composable
private fun FadingLabel(e: IslandEvent, tones: CookieTones) {
    val wall = capsuleTicking()
    val text: String? = when (e) {
        is IslandEvent.PromotedOngoing -> if (isNav(e)) null else e.appName.ifBlank { e.title }
        is IslandEvent.Media -> e.track
        else -> null
    }
    val clock: String? = when (e) {
        is IslandEvent.Timer -> capsuleClock(e.endTimeMs - wall)
        is IslandEvent.Stopwatch -> capsuleClock(wall - e.startTimeMs)
        is IslandEvent.Call -> capsuleClock(wall - e.callStartTimeMs)
        is IslandEvent.AudioRecording -> capsuleClock(wall - e.startTimeMs - e.pausedDurationMs)
        is IslandEvent.Charging -> "${e.level}%"
        else -> null
    }
    if (clock != null) {
        Text(clock, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
        return
    }
    if (text == null) { Right(e, tones); return }
    Text(
        text,
        color = Color.White,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
        modifier = Modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithFadeEnd(),
    )
}

private fun Modifier.drawWithFadeEnd(): Modifier = this.then(
    Modifier.drawWithContentCompat { size ->
        Brush.horizontalGradient(
            0.72f to Color.Black, 1f to Color.Transparent,
            startX = 0f, endX = size.width,
        )
    },
)

private fun Modifier.drawWithContentCompat(brush: (Size) -> Brush): Modifier =
    this.drawWithContent {
        drawContent()
        drawRect(brush(size), blendMode = BlendMode.DstIn)
    }

@Composable
internal fun accentOf(e: IslandEvent, tones: CookieTones): Color = when (e) {
    is IslandEvent.Media -> artColor(rememberArt(e.albumArt)) ?: tones.primary
    is IslandEvent.PromotedOngoing -> iconColor(e.appIcon) ?: tones.primary
    is IslandEvent.Call -> Color(0xFF34A853)
    is IslandEvent.Timer, is IslandEvent.Alarm -> Color(0xFFF29900)
    is IslandEvent.Stopwatch -> Color(0xFF4285F4)
    is IslandEvent.Charging -> Color(0xFF34A853)
    is IslandEvent.AudioRecording -> Color(0xFFD93025)
    else -> tones.primary
}

/** The app icon's strongest color (Facebook → its blue), not the average of icon + white. */
@Composable
private fun iconColor(d: android.graphics.drawable.Drawable?): Color? {
    val img = rememberArt(d)
    return remember(img) {
        img ?: return@remember null
        runCatching {
            val b = android.graphics.Bitmap.createScaledBitmap(img.asAndroidBitmap(), 24, 24, true)
            var best = 0; var bestScore = -1f
            val hsv = FloatArray(3)
            for (y in 0 until 24) for (x in 0 until 24) {
                val p = b.getPixel(x, y)
                if (android.graphics.Color.alpha(p) < 200) continue
                android.graphics.Color.colorToHSV(p, hsv)
                val score = hsv[1] * hsv[2]
                if (score > bestScore) { bestScore = score; best = p }
            }
            if (bestScore < 0.15f) null else Color(best)
        }.getOrNull()
    }
}



/** Wallpaper color pulled most of the way to black: a Material You tint that still hides the camera. */
private fun lerpBlack(c: Color): Color = androidx.compose.ui.graphics.lerp(Color.Black, c, 0.18f)

/** One handler for tap, long-press and sideways swipe, so a single tap always lands. */
private fun Modifier.capsuleGestures(onTap: () -> Unit, onLong: () -> Unit, onSwipe: (Float) -> Unit): Modifier =
    composed {
        val tap = androidx.compose.runtime.rememberUpdatedState(onTap)
        val long = androidx.compose.runtime.rememberUpdatedState(onLong)
        val swipe = androidx.compose.runtime.rememberUpdatedState(onSwipe)
        pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                var dx = 0f
                var moved = false
                val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    var last: androidx.compose.ui.input.pointer.PointerInputChange? = null
                    while (last == null) {
                        val ch = awaitPointerEvent().changes.first()
                        dx += ch.positionChange().x
                        if (kotlin.math.abs(dx) > viewConfiguration.touchSlop) moved = true
                        if (!ch.pressed) last = ch
                    }
                    last
                }
                if (up != null) {
                    if (moved) { if (kotlin.math.abs(dx) > 40f) swipe.value(dx) } else tap.value()
                } else {
                    if (!moved) long.value()
                    while (true) {
                        val ch = awaitPointerEvent().changes.first()
                        dx += ch.positionChange().x
                        if (!ch.pressed) break
                    }
                    if (moved && kotlin.math.abs(dx) > 40f) swipe.value(dx)
                }
            }
        }
    }


/** How wide each side of the capsule wants to be (before the 75% default width). */
private fun capsuleSide(e: IslandEvent): Dp = when (e) {
    is IslandEvent.Media -> 68.dp   // Samsung's wide album-art tile
    is IslandEvent.Call, is IslandEvent.Timer, is IslandEvent.Stopwatch, is IslandEvent.AudioRecording -> 56.dp
    is IslandEvent.PromotedOngoing -> 58.dp
    else -> 46.dp
}
