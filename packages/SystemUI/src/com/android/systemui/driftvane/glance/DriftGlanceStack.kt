/*
 * SPDX-FileCopyrightText: DriftVaneOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.driftvane.glance

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.border
import androidx.compose.material3.SliderDefaults
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.launch
import kotlin.math.abs
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.delay
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private val MiniShape = RoundedCornerShape(26.dp)
private val SheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

/** Opaque sheet colour, so the wallpaper never shows through the open player. */
private val SheetBg = Color(0xFF0B0B0D)

/** Docked height of the mini player (it sits in the bottom row, between the shortcuts). */
val DriftGlanceStackMaxHeight = 56.dp

@Composable
fun DriftGlanceStack(repo: DriftGlanceRepository, modifier: Modifier = Modifier, flowLayout: Boolean = false) {
    val show by repo.canShow.collectAsStateWithLifecycle()
    val expanded by repo.playerExpanded.collectAsStateWithLifecycle()
    val media by repo.media.mediaEvent.collectAsStateWithLifecycle()
    val battery by repo.battery.collectAsStateWithLifecycle()

    if (expanded) {
        val m = media
        // Capsule island style: the same Samsung One UI player as the island
        if (rememberIslandLook().style == 1 && m != null && m.track.isNotBlank()) SamsungLockSheet(repo, m, modifier.fillMaxSize())
        else ExpandedSheet(repo, media, battery, modifier.fillMaxSize())
        return
    }

    val alpha by animateFloatAsState(if (show) 1f else 0f, label = "driftMiniAlpha")
    if (alpha <= 0f) return

    // bitDroid: when plugged in, the charging pill shows in the docked spot. With music it shows
    // for 1 second and then the player comes back; with no music it stays as long as you're
    // plugged in, until music starts.
    // Only a real plug-in that lasts counts: the charger has to stay charging for a moment
    // before the pill shows, so a blip never flashes it. Waking the phone while it's charging
    // shows the pill for a second too, then the player comes back.
    var charging by remember { mutableStateOf(battery.plugged) }
    var justPlugged by remember { mutableStateOf(false) }
    val hasMedia = media?.track?.isNotBlank() == true
    LaunchedEffect(show) {
        if (show && repo.battery.value.plugged) {
            charging = true
            justPlugged = true
            delay(1000)
            justPlugged = false
        }
    }
    LaunchedEffect(battery.plugged) {
        if (battery.plugged) {
            if (!charging) {
                delay(700)
                charging = true
                justPlugged = true
                delay(1000)
                justPlugged = false
            }
        } else {
            charging = false
            justPlugged = false
        }
    }
    // bitDroid: charging pill and player swap with a soft fade + scale instead of cutting
    val slot = when {
        charging && (justPlugged || !hasMedia) -> 1
        hasMedia -> 2
        else -> 0
    }
    AnimatedContent(
        targetState = slot,
        transitionSpec = {
            (fadeIn(tween(320, delayMillis = 140)) +
                scaleIn(spring(dampingRatio = 0.7f, stiffness = 380f), initialScale = 0.92f)) togetherWith
                (fadeOut(tween(280)) + scaleOut(tween(300), targetScale = 0.9f))
        },
        contentAlignment = Alignment.Center,
        modifier = modifier.fillMaxSize().graphicsLayer { this.alpha = alpha },
        label = "glanceSlot",
    ) { st ->
        val m = media
        when {
            st == 1 -> ChargingPill(battery, Modifier.fillMaxSize())
            // bitDroid lock layout: the full Samsung player card right on the lock screen
            st == 2 && m != null && m.track.isNotBlank() && flowLayout -> {
                val ct = cookieTones()
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    CapsuleMediaCard(repo, m, accentOf(m, ct)) {}
                }
            }
            st == 2 && m != null && m.track.isNotBlank() -> MiniPlayer(
                media = m,
                enabled = show,
                onOpen = { if (show) repo.openPlayer() },
                onToggle = { repo.togglePlayPause() },
                onNext = { repo.skipNext() },
                onPrev = { repo.skipPrev() },
                onLongPress = { repo.openMusic() },
                modifier = Modifier.fillMaxSize(),
            )
            else -> Box(Modifier.fillMaxSize())
        }
    }
}

// --------------------------------------------------------------------- Samsung lock player

/**
 * Tap the lock screen music pill (Capsule island style) and the Samsung One UI player slides up
 * from it. Tap anywhere else to close it.
 */
@Composable
private fun SamsungLockSheet(
    repo: DriftGlanceRepository,
    m: com.android.systemui.axdynamicbar.model.IslandEvent.Media,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val prog = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { prog.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 360f)) }
    val close: () -> Unit = {
        if (!closing) {
            closing = true
            scope.launch {
                prog.animateTo(0f, tween(220, easing = FastOutLinearInEasing))
                repo.closePlayer()
            }
        }
    }
    val ct = cookieTones()
    val accent = accentOf(m, ct)
    val pc = prog.value.coerceIn(0f, 1f)
    Box(
        modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f * pc))
            .pointerInput(Unit) { detectTapGestures { close() } },
    ) {
        Box(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp)
                .graphicsLayer {
                    val p = prog.value
                    translationY = (1f - p) * 140.dp.toPx()
                    scaleX = 0.9f + 0.1f * p
                    scaleY = scaleX
                    alpha = pc
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                }
                // taps on the card stay on the card
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            CapsuleMediaCard(repo, m, accent) {}
        }
    }
}

// --------------------------------------------------------------------- mini player

/**
 * Docked mini player. Tap or swipe up to open the full player, swipe left/right to skip,
 * long-press to open the music app. The content follows your finger while you swipe.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MiniPlayer(
    media: com.android.systemui.axdynamicbar.model.IslandEvent.Media,
    enabled: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val art = rememberArt(media.albumArt)
    // bitDroid: the cookie look, colored from the wallpaper's Material You palette. With the
    // Capsule island it's dark like Samsung's (white text, white play button).
    val samsung = rememberIslandLook().style == 1
    val ct0 = cookieTones()
    val ct = if (!samsung) ct0 else ct0.copy(
        container = Color(0xFF141218), onContainer = Color.White, primary = Color.White, onPrimary = Color.Black)
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val dragX = remember { Animatable(0f) }
    // pops up into its spot when it first appears
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 380f)) }
    Box(
        modifier
            .fillMaxSize()
            .graphicsLayer {
                val e = enter.value
                scaleX = 0.85f + 0.15f * e
                scaleY = 0.85f + 0.15f * e
                translationY = (1f - e) * 24.dp.toPx()
                alpha = e.coerceIn(0f, 1f)
            }
            .clip(RoundedCornerShape(50))
            // solid, so nothing behind it (the clock, a second card) shows through the text
            .background(ct.container.copy(alpha = 1f))
    ) {
    Row(
        Modifier
            .fillMaxSize()
            .pointerInput(enabled) {
                if (enabled) {
                    var tx = 0f
                    var ty = 0f
                    detectDragGestures(
                        onDragStart = { tx = 0f; ty = 0f },
                        onDragEnd = {
                            when {
                                ty < -40f && abs(ty) > abs(tx) -> onOpen()
                                tx < -70f -> {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onNext()
                                }
                                tx > 70f -> {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onPrev()
                                }
                            }
                            scope.launch { dragX.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 500f)) }
                        },
                        onDragCancel = { scope.launch { dragX.animateTo(0f) } },
                    ) { change, d ->
                        change.consume()
                        tx += d.x
                        ty += d.y
                        scope.launch { dragX.snapTo((tx * 0.5f).coerceIn(-60f, 60f)) }
                    }
                }
            }
            .combinedClickable(
                enabled = enabled,
                onClick = onOpen,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPress()
                },
            )
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).graphicsLayer {
                translationX = dragX.value
                alpha = 1f - abs(dragX.value) / 150f
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CookieArt(art, 40.dp, media.isPlaying, ct)
            Spacer(Modifier.width(10.dp))
            AnimatedContent(
                targetState = media.track to media.artist,
                transitionSpec = {
                    (fadeIn(tween(260)) + slideInVertically(spring(dampingRatio = 0.8f, stiffness = 400f)) { it / 2 }) togetherWith
                        (fadeOut(tween(160)) + slideOutVertically(tween(180)) { -it / 2 })
                },
                label = "miniTrack",
                modifier = Modifier.weight(1f),
            ) { (track, artist) ->
                Column {
                    Text(track, color = ct.onContainer, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (artist.isNotBlank()) {
                        Text(artist, color = ct.onContainer.copy(alpha = 0.7f), fontSize = 11.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(3.dp))
                    CookieWave(liveProgress(media), media.isPlaying, ct.onContainer, Modifier.width(110.dp).height(6.dp))
                }
            }
        }
        EqBars(media.isPlaying, Modifier.padding(end = 8.dp), ct.onContainer)
        Box(
            Modifier.size(38.dp).bouncyClick(enabled = enabled, onClick = onToggle)
                .clip(CircleShape).background(ct.primary),
            contentAlignment = Alignment.Center,
        ) { PlayPauseIcon(media.isPlaying, ct.onPrimary, 20.dp) }
    }
    }
}

/** Play / pause that spins and pops between the two icons. */
@Composable
internal fun PlayPauseIcon(playing: Boolean, tint: Color, size: Dp) {
    AnimatedContent(
        targetState = playing,
        transitionSpec = {
            (scaleIn(spring(dampingRatio = 0.5f, stiffness = 500f), initialScale = 0.4f) + fadeIn() +
                androidx.compose.animation.expandIn(expandFrom = Alignment.Center)) togetherWith
                (scaleOut(tween(120), targetScale = 0.4f) + fadeOut(tween(120)))
        },
        label = "playPause",
    ) { p ->
        Icon(if (p) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, tint = tint, modifier = Modifier.size(size))
    }
}

/** Three little bars that bounce while music plays and settle when paused. */
@Composable
internal fun EqBars(playing: Boolean, modifier: Modifier = Modifier, color: Color = Color.White.copy(alpha = 0.85f)) {
    val tr = rememberInfiniteTransition("eq")
    val h = listOf(520, 380, 650).mapIndexed { i, d ->
        tr.animateFloat(0.25f, 1f, infiniteRepeatable(tween(d, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "eq$i")
    }
    val on by animateFloatAsState(if (playing) 1f else 0f, tween(400), label = "eqOn")
    Row(modifier.height(16.dp), horizontalArrangement = Arrangement.spacedBy(2.5.dp), verticalAlignment = Alignment.Bottom) {
        h.forEach { v ->
            val f = 0.2f + (v.value - 0.2f) * on
            Box(Modifier.width(3.dp).fillMaxHeight(f).clip(RoundedCornerShape(2.dp)).background(color))
        }
    }
}

// --------------------------------------------------------------------- expanded half sheet

@Composable
private fun ExpandedSheet(
    repo: DriftGlanceRepository,
    media: com.android.systemui.axdynamicbar.model.IslandEvent.Media?,
    battery: DriftGlanceRepository.Battery,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val pager = rememberPagerState(0) { 2 }
    val scope = rememberCoroutineScope()
    // 0 = closed (off the bottom), 1 = open. Springs open with a little overshoot.
    val prog = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    var sheetH by remember { mutableStateOf(1f) }
    LaunchedEffect(Unit) { prog.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 320f)) }
    // Animate out first, then tell the repository; the view only goes back to docked after.
    val close: () -> Unit = {
        if (!closing) {
            closing = true
            scope.launch {
                prog.animateTo(0f, tween(240, easing = FastOutLinearInEasing))
                repo.closePlayer()
            }
        }
    }
    val art = rememberArt(media?.albumArt)
    val tint = remember(art) { artTint(art) }
    val p = prog.value
    val pc = p.coerceIn(0f, 1f)
    // Fills the screen so no touch leaks to the keyguard (no PIN); tapping outside closes it.
    // bitDroid: a light Material You wash instead of a black dim, deeper toward the bottom.
    val ct = cookieTones()
    val wash = ct.primary
    // the bloom behind the card breathes while music plays
    val breath by rememberInfiniteTransition("bloom").animateFloat(
        0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Reverse), label = "breath")
    val spin by rememberInfiniteTransition("halo").animateFloat(
        0f, 360f, infiniteRepeatable(tween(30000, easing = LinearEasing)), label = "spin")
    val playing = media?.isPlaying == true
    val glow = tint ?: ct.tonal
    Box(
        modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(
                wash.copy(alpha = 0.05f * pc), wash.copy(alpha = 0.10f * pc), wash.copy(alpha = 0.26f * pc))))
            .pointerInput(Unit) { detectTapGestures { close() } }
    ) {
        // the bloom: a soft colored light from the album art plus a slowly turning cookie halo
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.75f)
                .graphicsLayer {
                    val b = if (playing) breath else 0.5f
                    alpha = pc * (0.75f + 0.25f * b)
                    scaleX = 0.85f + 0.15f * pc + 0.04f * b
                    scaleY = scaleX
                }
                .background(Brush.radialGradient(listOf(glow.copy(alpha = 0.55f), ct.container.copy(alpha = 0.18f), Color.Transparent)))
        )
        Box(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp).size(360.dp)
                .graphicsLayer {
                    rotationZ = spin
                    alpha = 0.22f * pc
                    val sc = 0.7f + 0.3f * pc
                    scaleX = sc
                    scaleY = sc
                }
                .clip(CookieShape)
                .background(Brush.linearGradient(listOf(ct.container, glow)))
        )
        Box(
            Modifier.align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.62f)
                .onSizeChanged { sheetH = it.height.toFloat().coerceAtLeast(1f) }
                .graphicsLayer {
                    translationY = (1f - p) * sheetH
                    val sc = 0.94f + 0.06f * pc
                    scaleX = sc
                    scaleY = sc
                    transformOrigin = TransformOrigin(0.5f, 1f)
                    alpha = (pc * 1.5f).coerceIn(0f, 1f)
                }
                // drag the sheet down to close; it follows your finger and snaps back if you let go early
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            if (prog.value < 0.78f) close()
                            else scope.launch { prog.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 400f)) }
                        },
                        onDragCancel = { scope.launch { prog.animateTo(1f) } },
                    ) { change, dy ->
                        change.consume()
                        if (!closing) scope.launch { prog.snapTo((prog.value - dy / sheetH).coerceIn(0f, 1f)) }
                    }
                }
                // consume taps on the sheet so they don't close it or reach the keyguard
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
          // bitDroid: no sheet behind it, just the Bloom card floating on the bloom
          Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            // grabber / close
            Box(
                Modifier.padding(top = 8.dp).size(width = 48.dp, height = 24.dp)
                    .pointerInput(Unit) { detectTapGestures { close() } },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(width = 40.dp, height = 5.dp).clip(CircleShape)
                    .background(ct.container.copy(alpha = 0.9f)))
            }
            // content arrives a beat after the sheet
            val enter = ((p - 0.15f) / 0.85f).coerceIn(0f, 1f)
            HorizontalPager(
                state = pager,
                modifier = Modifier.weight(1f).fillMaxWidth().graphicsLayer {
                    alpha = enter
                    translationY = (1f - enter) * 40.dp.toPx()
                },
            ) { page ->
                if (page == 0) BloomCardPlayerPage(repo, media, enter) else ChargingPage(battery)
            }
            Row(
                Modifier.padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                repeat(2) { i ->
                    val sel = i == pager.currentPage
                    val w by animateDpAsState(if (sel) 22.dp else 7.dp, spring(dampingRatio = 0.6f, stiffness = 500f), label = "dot")
                    Box(
                        Modifier.height(7.dp).width(w).clip(CircleShape)
                            .background(if (sel) ct.container else ct.container.copy(alpha = 0.35f))
                    )
                }
            }
          }
        }
    }
}

/** A dark, opaque tint taken from the album art (average color), so white text stays readable. */
internal fun artTint(art: ImageBitmap?, dark: Boolean = true): Color? {
    if (art == null) return null
    return try {
        val one = android.graphics.Bitmap.createScaledBitmap(art.asAndroidBitmap(), 1, 1, true)
        lerp(Color(one.getPixel(0, 0)), Color.Black, if (dark) 0.35f else 0.2f).copy(alpha = 1f)
    } catch (e: Throwable) {
        null
    }
}

@Composable
private fun NowPlayingPage(
    repo: DriftGlanceRepository,
    media: com.android.systemui.axdynamicbar.model.IslandEvent.Media?,
    enter: Float = 1f,
) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (media == null) {
            Text("Nothing playing", color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp)
            return
        }
        val art = rememberArt(media.albumArt)
        Box(Modifier.graphicsLayer {
            val sc = 0.7f + 0.3f * enter
            scaleX = sc
            scaleY = sc
            rotationZ = (1f - enter) * -40f
        }) {
            Vinyl(art, media.isPlaying, 170.dp)
        }
        Spacer(Modifier.height(22.dp))
        Crossfade(targetState = media.track to media.artist, label = "sheetTrack") { (track, artist) ->
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(track, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth())
                if (artist.isNotBlank()) {
                    Text(artist, color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth())
                }
            }
        }
        if (media.outputDeviceName.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Headphones, null, tint = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text(media.outputDeviceName, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp,
                    maxLines = 1)
            }
        }
        Spacer(Modifier.height(18.dp))
        SeekBar(repo, media)
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.width(8.dp))
            CtlIcon(Icons.Filled.SkipPrevious, 32.dp, Color.White) { repo.skipPrev() }
            // the play button breathes with the music
            val beat by rememberInfiniteTransition("beat").animateFloat(
                1f, 1.06f, infiniteRepeatable(tween(560, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "beat",
            )
            Box(
                Modifier.size(68.dp)
                    .graphicsLayer { val k = if (media.isPlaying) beat else 1f; scaleX = k; scaleY = k }
                    .bouncyClick { repo.togglePlayPause() }
                    .clip(CircleShape).background(Glow.Lilac),
                contentAlignment = Alignment.Center,
            ) { PlayPauseIcon(media.isPlaying, Glow.OnLilac, 32.dp) }
            CtlIcon(Icons.Filled.SkipNext, 32.dp, Color.White) { repo.skipNext() }
            Spacer(Modifier.width(8.dp))
        }
    }
}

@Composable
private fun SeekBar(
    repo: DriftGlanceRepository,
    media: com.android.systemui.axdynamicbar.model.IslandEvent.Media,
) {
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val value = if (dragging) dragValue else media.progress.coerceIn(0f, 1f)
    Column(Modifier.fillMaxWidth()) {
        Slider(
            value = value,
            onValueChange = { dragging = true; dragValue = it },
            onValueChangeFinished = {
                if (media.duration > 0L) repo.seekTo((dragValue * media.duration).toLong())
                dragging = false
            },
            valueRange = 0f..1f,
            colors = SliderDefaults.colors(
                thumbColor = Glow.Lilac,
                activeTrackColor = Glow.Lilac,
                inactiveTrackColor = Color.White.copy(alpha = 0.22f),
            ),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(fmt((value * media.duration).toLong()), color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
            Text(fmt(media.duration), color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
        }
    }
}

@Composable
private fun ChargingPage(b: DriftGlanceRepository.Battery) {
    val cs = MaterialTheme.colorScheme
    val pulse by rememberInfiniteTransition("charge").animateFloat(
        0.4f, 1f,
        infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Reverse),
        label = "pulse",
    )
    val fillAlpha = if (b.plugged) pulse else 1f
    val fillColor = if (b.level <= 15 && !b.plugged) cs.error else cs.primary
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(Modifier.size(170.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)))
            Box(
                Modifier.size(170.dp).clip(CircleShape).graphicsLayer { alpha = fillAlpha }
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            (1f - b.level / 100f).coerceIn(0f, 1f) to Color.Transparent,
                            (1f - b.level / 100f).coerceIn(0f, 1f) to fillColor,
                            1f to fillColor,
                        )
                    )
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (b.plugged) {
                    Icon(Icons.Filled.BatteryChargingFull, null, tint = Color.White,
                        modifier = Modifier.size(26.dp))
                }
                Text("${b.level}%", color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            when {
                b.full -> "Charged"
                b.plugged -> "Charging"
                else -> "On battery"
            },
            color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium,
        )
    }
}

// --------------------------------------------------------------------- pieces

@Composable
private fun ChargingPill(b: DriftGlanceRepository.Battery, modifier: Modifier = Modifier) {
    // bitDroid: the charging cookie pill. The cookie fills with a wavy liquid up to the battery
    // level with a bolt on top, then the state, time to full, a wavy line and the percentage.
    val ct = cookieTones()
    val context = LocalContext.current
    val pop = remember { Animatable(0f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 400f)) }
    // time to full and charging speed, checked now and then while it's showing
    var minutesLeft by remember { mutableStateOf(-1L) }
    var fast by remember { mutableStateOf(false) }
    LaunchedEffect(b.plugged, b.full) {
        val bm = context.getSystemService(android.os.BatteryManager::class.java)
        while (b.plugged && !b.full) {
            val ms = runCatching { bm?.computeChargeTimeRemaining() ?: -1L }.getOrDefault(-1L)
            minutesLeft = if (ms > 0L) (ms + 59_999L) / 60_000L else -1L
            val ua = runCatching {
                bm?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
            }.getOrDefault(0)
            fast = kotlin.math.abs(ua) >= 1_800_000
            delay(30_000)
        }
    }
    val full = b.full || b.level >= 100
    val title = when {
        full -> "Fully charged"
        fast -> "Fast charging"
        else -> "Charging"
    }
    val sub = when {
        full -> "Unplug any time"
        minutesLeft > 0L -> "Full in " + (if (minutesLeft >= 60) "${minutesLeft / 60} h ${minutesLeft % 60} min" else "$minutesLeft min")
        else -> "Plugged in"
    }
    val tr = rememberInfiniteTransition("cookieCharge")
    val phase by tr.animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "ccp")
    val level by animateFloatAsState(b.level / 100f, tween(700), label = "ccl")
    Row(
        modifier.fillMaxSize()
            .graphicsLayer { val k = 0.8f + 0.2f * pop.value; scaleX = k; scaleY = k; alpha = pop.value.coerceIn(0f, 1f) }
            .clip(RoundedCornerShape(50))
            .background(ct.container.copy(alpha = 1f))
            .padding(start = 6.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).clip(CookieShape).background(ct.tonal), contentAlignment = Alignment.Center) {
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val top = size.height * (1f - level)
                val amp = size.height * 0.05f
                val p = androidx.compose.ui.graphics.Path()
                p.moveTo(0f, size.height)
                var x = 0f
                while (x <= size.width) {
                    p.lineTo(x, top + amp * kotlin.math.sin(x / size.width * 4f * Math.PI.toFloat() + phase))
                    x += 2f
                }
                p.lineTo(size.width, size.height)
                p.close()
                drawPath(p, ct.primary)
            }
            Icon(Icons.Filled.Bolt, null, tint = ct.onPrimary, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = ct.onContainer, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(sub, color = ct.onContainer.copy(alpha = 0.7f), fontSize = 11.sp, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            CookieWave(level, !full, ct.onContainer, Modifier.width(110.dp).height(6.dp))
        }
        Text("${b.level}%", color = ct.onContainer, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
    }
}


@Composable
private fun CtlIcon(icon: ImageVector, size: Dp, tint: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(size + 18.dp).bouncyClick(onClick = onClick).clip(CircleShape)
            .background(Color.White.copy(alpha = 0.10f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(size))
    }
}

@Composable
private fun Vinyl(art: ImageBitmap?, playing: Boolean, size: Dp) {
    // keeps its angle: spins while playing, coasts to a stop on pause (like a real record)
    val angle = remember { Animatable(0f) }
    LaunchedEffect(playing) {
        if (playing) {
            while (true) {
                angle.snapTo(angle.value % 360f)
                angle.animateTo(angle.value + 360f, tween(9000, easing = LinearEasing))
            }
        } else {
            angle.animateTo(angle.value + 30f, tween(700, easing = LinearOutSlowInEasing))
        }
    }
    Box(
        Modifier.size(size).clip(CircleShape).graphicsLayer { rotationZ = angle.value },
        contentAlignment = Alignment.Center,
    ) {
        if (art != null) {
            Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.sweepGradient(
                        listOf(Color(0xFF2A2A2A), Color(0xFF444444), Color(0xFF1E1E1E), Color(0xFF2A2A2A))
                    )
                )
            )
            Icon(Icons.Filled.MusicNote, null, tint = Color.White.copy(alpha = 0.6f),
                modifier = Modifier.size(size * 0.3f))
        }
        Box(Modifier.size(size * 0.30f).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)))
        Box(Modifier.size(size * 0.07f).clip(CircleShape).background(Color.White.copy(alpha = 0.6f)))
    }
}

@Composable
internal fun rememberArt(drawable: Drawable?): ImageBitmap? =
    remember(drawable) {
        try {
            (drawable as? BitmapDrawable)?.bitmap?.asImageBitmap()
                ?: drawable?.let {
                    if (it.intrinsicWidth > 0 && it.intrinsicHeight > 0) it.toBitmap().asImageBitmap()
                    else null
                }
        } catch (e: Throwable) {
            null
        }
    }

private fun fmt(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0L)
    return "%d:%02d".format(s / 60, s % 60)
}
