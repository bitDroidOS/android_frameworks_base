/*
 * SPDX-FileCopyrightText: DriftVaneOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.driftvane.glance

import androidx.compose.animation.Crossfade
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
fun DriftGlanceStack(repo: DriftGlanceRepository, modifier: Modifier = Modifier) {
    val show by repo.canShow.collectAsStateWithLifecycle()
    val expanded by repo.playerExpanded.collectAsStateWithLifecycle()
    val media by repo.media.mediaEvent.collectAsStateWithLifecycle()
    val battery by repo.battery.collectAsStateWithLifecycle()

    if (expanded) {
        ExpandedSheet(repo, media, battery, modifier.fillMaxSize())
        return
    }

    val alpha by animateFloatAsState(if (show) 1f else 0f, label = "driftMiniAlpha")
    if (alpha <= 0f) return

    // DriftVaneOS: show a charging pill in the docked spot for 2s when plugged in.
    var justPlugged by remember { mutableStateOf(false) }
    LaunchedEffect(battery.plugged) {
        if (battery.plugged) {
            justPlugged = true
            delay(2000)
            justPlugged = false
        } else {
            justPlugged = false
        }
    }
    if (justPlugged) {
        ChargingPill(battery, modifier.fillMaxSize().graphicsLayer { this.alpha = alpha })
        return
    }

    val m = media
    if (m == null || m.track.isBlank()) return

    MiniPlayer(
        media = m,
        enabled = show,
        onOpen = { if (show) repo.openPlayer() },
        onToggle = { repo.togglePlayPause() },
        onNext = { repo.skipNext() },
        onPrev = { repo.skipPrev() },
        onLongPress = { repo.openMusic() },
        modifier = modifier.fillMaxSize().graphicsLayer { this.alpha = alpha },
    )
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
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val dragX = remember { Animatable(0f) }
    Row(
        modifier
            .fillMaxSize()
            .clip(MiniShape)
            .background(Color.Black.copy(alpha = 0.42f))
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
            Vinyl(art, media.isPlaying, 36.dp)
            Spacer(Modifier.width(10.dp))
            Crossfade(
                targetState = media.track to media.artist,
                label = "miniTrack",
                modifier = Modifier.weight(1f),
            ) { (track, artist) ->
                Column {
                    Text(track, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (artist.isNotBlank()) {
                        Text(artist, color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Box(
            Modifier.size(36.dp).clip(CircleShape)
                .clickable(enabled = enabled, onClick = onToggle),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (media.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                null, tint = Color.White, modifier = Modifier.size(20.dp),
            )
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
    // Fills the screen so no touch leaks to the keyguard (no PIN). The top dims a little
    // and closes the player when tapped.
    Box(
        modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = 0.38f * pc))
            .pointerInput(Unit) { detectTapGestures { close() } }
    ) {
        Column(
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
                .clip(SheetShape)
                // opaque, tinted with the album art's color
                .background(Brush.verticalGradient(listOf(tint, SheetBg)))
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
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // grabber / close
            Box(
                Modifier.padding(top = 8.dp).size(width = 48.dp, height = 24.dp)
                    .pointerInput(Unit) { detectTapGestures { close() } },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(width = 36.dp, height = 4.dp).clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.45f)))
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
                if (page == 0) NowPlayingPage(repo, media, enter) else ChargingPage(battery)
            }
            Row(
                Modifier.padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                repeat(2) { i ->
                    val sel = i == pager.currentPage
                    Box(
                        Modifier.size(if (sel) 8.dp else 6.dp).clip(CircleShape)
                            .background(if (sel) cs.primary else Color.White.copy(alpha = 0.3f))
                    )
                }
            }
        }
    }
}

/** A dark, opaque tint taken from the album art (average color), so white text stays readable. */
private fun artTint(art: ImageBitmap?): Color {
    if (art == null) return SheetBg
    return try {
        val one = android.graphics.Bitmap.createScaledBitmap(art.asAndroidBitmap(), 1, 1, true)
        lerp(Color(one.getPixel(0, 0)), Color.Black, 0.55f).copy(alpha = 1f)
    } catch (e: Throwable) {
        SheetBg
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
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CtlIcon(Icons.Filled.Shuffle, 22.dp, Color.White.copy(alpha = 0.7f)) {}
            CtlIcon(Icons.Filled.SkipPrevious, 32.dp, Color.White) { repo.skipPrev() }
            Box(
                Modifier.size(62.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                    .clickable { repo.togglePlayPause() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (media.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(30.dp),
                )
            }
            CtlIcon(Icons.Filled.SkipNext, 32.dp, Color.White) { repo.skipNext() }
            CtlIcon(Icons.Filled.Repeat, 22.dp, Color.White.copy(alpha = 0.7f)) {}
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
    val pulse by rememberInfiniteTransition("cpill").animateFloat(
        0.4f, 1f,
        infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
        label = "cp",
    )
    Row(
        modifier.fillMaxSize().clip(MiniShape).background(Color.Black.copy(alpha = 0.42f))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Filled.BatteryChargingFull, null, tint = Color.White.copy(alpha = pulse),
            modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text("${b.level}% · Charging", color = Color.White, fontSize = 13.sp,
            fontWeight = FontWeight.Medium)
    }
}


@Composable
private fun CtlIcon(icon: ImageVector, size: Dp, tint: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(size + 14.dp).clip(CircleShape).clickable(onClick = onClick),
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
private fun rememberArt(drawable: Drawable?): ImageBitmap? =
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
