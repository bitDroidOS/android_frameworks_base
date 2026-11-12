/*
 * Copyright (C) 2026 bitDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.driftvane.glance

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.sin

/** Material You colors from the wallpaper (the same tones the Bloom home screen uses). */
internal data class TileTones(
    val surface: Color,
    val onSurface: Color,
    val primary: Color, val onPrimary: Color,
    val secondary: Color, val onSecondary: Color,
    val tertiary: Color, val onTertiary: Color,
)

@Composable
internal fun tileTones(): TileTones {
    val context = LocalContext.current
    val conf = LocalConfiguration.current
    return remember(conf) {
        fun g(id: Int, fb: Long) = runCatching { Color(context.getColor(id)) }.getOrElse { Color(fb) }
        TileTones(
            surface = g(android.R.color.system_neutral1_900, 0xFF141218),
            onSurface = g(android.R.color.system_neutral1_50, 0xFFE6E0E9),
            primary = g(android.R.color.system_accent1_200, 0xFFD0BCFF),
            onPrimary = g(android.R.color.system_accent1_800, 0xFF381E72),
            secondary = g(android.R.color.system_accent2_700, 0xFF4A4458),
            onSecondary = g(android.R.color.system_accent2_100, 0xFFE8DEF8),
            tertiary = g(android.R.color.system_accent3_700, 0xFF633B48),
            onTertiary = g(android.R.color.system_accent3_100, 0xFFFFD8E4),
        )
    }
}

/**
 * bitDroid: the lock screen player as Bloom tiles. A big album art tile with the song on it, a
 * wavy seek tile you can drag, skip tiles, and a wide play / pause tile. Everything squishes
 * when pressed.
 */
@Composable
internal fun TilesPlayerPage(
    repo: DriftGlanceRepository,
    media: com.android.systemui.axdynamicbar.model.IslandEvent.Media?,
    enter: Float = 1f,
) {
    val t = tileTones()
    if (media == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Nothing playing", color = t.onSurface.copy(alpha = 0.7f), fontSize = 16.sp)
        }
        return
    }
    val gap = 8.dp
    // tiles land one after another as the sheet opens
    fun stagger(i: Int) = ((enter - i * 0.08f) / 0.7f).coerceIn(0f, 1f)
    Column(
        Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(gap, Alignment.CenterVertically),
    ) {
        ArtTile(repo, media, t, Modifier.fillMaxWidth().aspectRatio(2f / 1.15f).pop(stagger(0)))
        SeekTile(repo, media, t, Modifier.fillMaxWidth().height(56.dp).pop(stagger(1)))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            Tile(t.tertiary, Modifier.weight(1f).height(64.dp).pop(stagger(2)), onClick = { repo.skipPrev() }) {
                Icon(Icons.Filled.SkipPrevious, "Previous", tint = t.onTertiary, modifier = Modifier.size(28.dp))
            }
            Tile(t.tertiary, Modifier.weight(1f).height(64.dp).pop(stagger(2)), onClick = { repo.skipNext() }) {
                Icon(Icons.Filled.SkipNext, "Next", tint = t.onTertiary, modifier = Modifier.size(28.dp))
            }
        }
        // the play tile gets rounder while playing
        val corner by animateDpAsState(if (media.isPlaying) 32.dp else 22.dp, spring(dampingRatio = 0.5f, stiffness = 500f), label = "pc")
        Tile(t.primary, Modifier.fillMaxWidth().height(68.dp).pop(stagger(3)), corner = corner,
            onClick = { repo.togglePlayPause() }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlayPauseIcon(media.isPlaying, t.onPrimary, 26.dp)
                Spacer(Modifier.width(10.dp))
                AnimatedContent(
                    targetState = media.isPlaying,
                    transitionSpec = {
                        (fadeIn(tween(200)) + slideInVertically { it / 2 }) togetherWith (fadeOut(tween(120)) + slideOutVertically { -it / 2 })
                    },
                    label = "playLabel",
                ) { playing ->
                    Text(if (playing) "Pause" else "Play", color = t.onPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun Modifier.pop(e: Float): Modifier = this.graphicsLayer {
    alpha = e
    val s = 0.88f + 0.12f * e
    scaleX = s
    scaleY = s
    translationY = (1f - e) * 24.dp.toPx()
}

/** A rounded tile that squishes when pressed and buzzes on tap. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Tile(
    color: Color,
    modifier: Modifier,
    corner: Dp = 22.dp,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val sx by animateFloatAsState(if (pressed) 0.95f else 1f, spring(dampingRatio = 0.42f, stiffness = 600f), label = "tx")
    val sy by animateFloatAsState(if (pressed) 0.9f else 1f, spring(dampingRatio = 0.42f, stiffness = 600f), label = "ty")
    Box(
        modifier
            .graphicsLayer { scaleX = sx; scaleY = sy }
            .clip(RoundedCornerShape(corner))
            .background(color)
            .combinedClickable(
                interactionSource = src,
                indication = null,
                onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() },
                onLongClick = onLongClick?.let { lc -> { haptic.performHapticFeedback(HapticFeedbackType.LongPress); lc() } },
            ),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun ArtTile(
    repo: DriftGlanceRepository,
    media: com.android.systemui.axdynamicbar.model.IslandEvent.Media,
    t: TileTones,
    modifier: Modifier,
) {
    val art = rememberArt(media.albumArt)
    Tile(t.secondary, modifier, corner = 28.dp, onClick = { repo.openMusic() }) {
        Box(Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = art,
                transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(400)) },
                label = "art",
            ) { a ->
                if (a != null) {
                    Image(a, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else {
                    Box(
                        Modifier.fillMaxSize().background(Brush.linearGradient(listOf(t.primary, t.tertiary))),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Filled.MusicNote, null, tint = t.onPrimary, modifier = Modifier.size(56.dp)) }
                }
            }
            // a soft scrim so the title always reads
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.6f))
                )
            )
            Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                AnimatedContent(
                    targetState = media.track to media.artist,
                    transitionSpec = {
                        (fadeIn(tween(240)) + slideInVertically(spring(dampingRatio = 0.8f, stiffness = 400f)) { it / 2 }) togetherWith
                            (fadeOut(tween(140)) + slideOutVertically(tween(160)) { -it / 2 })
                    },
                    label = "tileTrack",
                ) { (track, artist) ->
                    Column {
                        Text(track, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (artist.isNotBlank()) {
                            Text(artist, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            EqBars(media.isPlaying, Modifier.align(Alignment.TopEnd).padding(14.dp).height(16.dp))
        }
    }
}

/** Wavy Material 3 Expressive progress line; drag along it to seek. */
@Composable
private fun SeekTile(
    repo: DriftGlanceRepository,
    media: com.android.systemui.axdynamicbar.model.IslandEvent.Media,
    t: TileTones,
    modifier: Modifier,
) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(media.isPlaying) { while (media.isPlaying) { now = SystemClock.elapsedRealtime(); delay(250) } }
    val pos = if (media.isPlaying && media.positionUpdateTime > 0L) {
        media.position + ((now - media.positionUpdateTime) * media.playbackSpeed).toLong()
    } else media.position
    val live = if (media.duration > 0L) (pos.toFloat() / media.duration).coerceIn(0f, 1f) else media.progress.coerceIn(0f, 1f)
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    var width by remember { mutableFloatStateOf(1f) }
    val target = if (dragging) dragValue else live
    val shown by animateFloatAsState(target, if (dragging) spring(stiffness = 2000f) else tween(250), label = "seek")
    val tr = rememberInfiniteTransition(label = "wave")
    val phase by tr.animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "ph")
    val amp by animateFloatAsState(if (media.isPlaying) 1f else 0f, tween(400), label = "amp")
    val canSeek = media.duration > 0L
    Box(
        modifier.clip(RoundedCornerShape(22.dp)).background(t.secondary).padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (canSeek) Text(time((shown * media.duration).toLong()), color = t.onSecondary, fontSize = 12.sp)
            Spacer(Modifier.width(12.dp))
            Canvas(
                Modifier.weight(1f).height(28.dp)
                    .pointerInput(canSeek) {
                        if (!canSeek) return@pointerInput
                        width = size.width.toFloat().coerceAtLeast(1f)
                        detectHorizontalDragGestures(
                            onDragStart = { o -> dragging = true; dragValue = (o.x / width).coerceIn(0f, 1f) },
                            onDragEnd = { repo.seekTo((dragValue * media.duration).toLong()); dragging = false },
                            onDragCancel = { dragging = false },
                        ) { change, d ->
                            change.consume()
                            dragValue = (dragValue + d / width).coerceIn(0f, 1f)
                        }
                    }
                    .pointerInput(canSeek) {
                        if (!canSeek) return@pointerInput
                        detectTapGestures { o ->
                            repo.seekTo(((o.x / size.width).coerceIn(0f, 1f) * media.duration).toLong())
                        }
                    },
            ) {
                val mid = size.height / 2
                val end = size.width * shown
                val a = size.height * 0.18f * amp
                val stroke = 4.dp.toPx()
                val path = Path()
                var x = 0f
                path.moveTo(0f, mid)
                while (x <= end) {
                    path.lineTo(x, mid + a * sin(x / (size.height * 0.45f) + phase))
                    x += 2f
                }
                drawPath(path, t.onSecondary, style = Stroke(stroke, cap = StrokeCap.Round))
                if (end < size.width - stroke * 2) {
                    drawLine(t.onSecondary.copy(alpha = 0.3f), Offset(end + stroke * 2, mid), Offset(size.width, mid), stroke, StrokeCap.Round)
                }
                // the thumb: a short upright pill
                drawLine(t.onSecondary, Offset(end, mid - size.height * 0.36f), Offset(end, mid + size.height * 0.36f), stroke * 1.2f, StrokeCap.Round)
            }
            Spacer(Modifier.width(12.dp))
            if (canSeek) Text(time(media.duration), color = t.onSecondary, fontSize = 12.sp)
        }
    }
}

private fun time(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0L)
    return "%d:%02d".format(s / 60, s % 60)
}

// ------------------------------------------------------------------------------- Bloom card

/**
 * bitDroid: the lock screen player as one Bloom card. Big album art, the song, a wavy seek line
 * you can drag, and a row of Material You buttons: the app's own two extra actions (often
 * shuffle and repeat) on the ends, round skip buttons, and a wide pill play / pause.
 */
@Composable
internal fun BloomCardPlayerPage(
    repo: DriftGlanceRepository,
    media: com.android.systemui.axdynamicbar.model.IslandEvent.Media?,
    enter: Float = 1f,
) {
    val t = tileTones()
    val context = LocalContext.current
    val conf = LocalConfiguration.current
    val (card, onCard) = remember(conf) {
        fun g(id: Int, fb: Long) = runCatching { Color(context.getColor(id)) }.getOrElse { Color(fb) }
        g(android.R.color.system_accent1_700, 0xFF4F378B) to g(android.R.color.system_accent1_100, 0xFFEADDFF)
    }
    if (media == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Nothing playing", color = t.onSurface.copy(alpha = 0.7f), fontSize = 16.sp)
        }
        return
    }
    val art = rememberArt(media.albumArt)
    fun stagger(i: Int) = ((enter - i * 0.08f) / 0.7f).coerceIn(0f, 1f)
    Box(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 6.dp), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier.fillMaxWidth().pop(stagger(0)).clip(RoundedCornerShape(32.dp)).background(card).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // album art: square, as big as the card allows
            Tile(t.secondary, Modifier.weight(1f, fill = false).aspectRatio(1f).pop(stagger(1)), corner = 26.dp,
                onClick = { repo.openMusic() }) {
                AnimatedContent(
                    targetState = art,
                    transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(400)) },
                    label = "cardArt",
                ) { a ->
                    if (a != null) {
                        Image(a, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    } else {
                        Box(
                            Modifier.fillMaxSize().background(Brush.linearGradient(listOf(t.primary, t.tertiary))),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Filled.MusicNote, null, tint = t.onPrimary, modifier = Modifier.size(64.dp)) }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth().pop(stagger(2)), verticalAlignment = Alignment.CenterVertically) {
                AnimatedContent(
                    targetState = media.track to media.artist,
                    transitionSpec = {
                        (fadeIn(tween(240)) + slideInVertically(spring(dampingRatio = 0.8f, stiffness = 400f)) { it / 2 }) togetherWith
                            (fadeOut(tween(140)) + slideOutVertically(tween(160)) { -it / 2 })
                    },
                    label = "cardTrack",
                    modifier = Modifier.weight(1f),
                ) { (track, artist) ->
                    Column {
                        Text(track, color = onCard, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (artist.isNotBlank()) {
                            Text(artist, color = onCard.copy(alpha = 0.75f), fontSize = 14.sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                EqBars(media.isPlaying, Modifier.height(16.dp))
            }
            Spacer(Modifier.height(8.dp))
            WavySeek(repo, media, t.primary, onCard, Modifier.fillMaxWidth().pop(stagger(3)))
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().pop(stagger(4)),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val extras = media.customActions.take(2)
                ExtraAction(extras.getOrNull(0), onCard) { repo.media.sendCustomAction(it) }
                Tile(t.tertiary, Modifier.size(54.dp), corner = 27.dp, onClick = { repo.skipPrev() }) {
                    Icon(Icons.Filled.SkipPrevious, "Previous", tint = t.onTertiary, modifier = Modifier.size(26.dp))
                }
                val corner by animateDpAsState(if (media.isPlaying) 20.dp else 32.dp, spring(dampingRatio = 0.5f, stiffness = 500f), label = "cardPlay")
                Tile(t.primary, Modifier.width(96.dp).height(64.dp), corner = corner, onClick = { repo.togglePlayPause() }) {
                    PlayPauseIcon(media.isPlaying, t.onPrimary, 30.dp)
                }
                Tile(t.tertiary, Modifier.size(54.dp), corner = 27.dp, onClick = { repo.skipNext() }) {
                    Icon(Icons.Filled.SkipNext, "Next", tint = t.onTertiary, modifier = Modifier.size(26.dp))
                }
                ExtraAction(extras.getOrNull(1), onCard) { repo.media.sendCustomAction(it) }
            }
        }
    }
}

/** One of the app's own buttons (shuffle, repeat, like...), small and round; empty space if none. */
@Composable
private fun ExtraAction(
    action: com.android.systemui.axdynamicbar.model.IslandEvent.MediaCustomAction?,
    tint: Color,
    onSend: (String) -> Unit,
) {
    if (action == null) {
        Spacer(Modifier.size(40.dp))
        return
    }
    val icon = rememberArt(action.icon)
    Tile(Color.White.copy(alpha = 0.12f), Modifier.size(40.dp), corner = 20.dp, onClick = { onSend(action.action) }) {
        if (icon != null) {
            Image(icon, action.label, Modifier.size(20.dp),
                colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(tint))
        } else {
            Text(action.label.take(1), color = tint, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Wavy seek line with the times under it; drag or tap to jump. */
@Composable
private fun WavySeek(
    repo: DriftGlanceRepository,
    media: com.android.systemui.axdynamicbar.model.IslandEvent.Media,
    line: Color,
    text: Color,
    modifier: Modifier,
) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(media.isPlaying) { while (media.isPlaying) { now = SystemClock.elapsedRealtime(); delay(250) } }
    val pos = if (media.isPlaying && media.positionUpdateTime > 0L) {
        media.position + ((now - media.positionUpdateTime) * media.playbackSpeed).toLong()
    } else media.position
    val live = if (media.duration > 0L) (pos.toFloat() / media.duration).coerceIn(0f, 1f) else media.progress.coerceIn(0f, 1f)
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    var width by remember { mutableFloatStateOf(1f) }
    val shown by animateFloatAsState(if (dragging) dragValue else live, if (dragging) spring(stiffness = 2000f) else tween(250), label = "ws")
    val tr = rememberInfiniteTransition(label = "wave2")
    val phase by tr.animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "ph2")
    val amp by animateFloatAsState(if (media.isPlaying) 1f else 0f, tween(400), label = "amp2")
    val canSeek = media.duration > 0L
    Column(modifier) {
        Canvas(
            Modifier.fillMaxWidth().height(26.dp)
                .pointerInput(canSeek) {
                    if (!canSeek) return@pointerInput
                    width = size.width.toFloat().coerceAtLeast(1f)
                    detectHorizontalDragGestures(
                        onDragStart = { o -> dragging = true; dragValue = (o.x / width).coerceIn(0f, 1f) },
                        onDragEnd = { repo.seekTo((dragValue * media.duration).toLong()); dragging = false },
                        onDragCancel = { dragging = false },
                    ) { change, d ->
                        change.consume()
                        dragValue = (dragValue + d / width).coerceIn(0f, 1f)
                    }
                }
                .pointerInput(canSeek) {
                    if (!canSeek) return@pointerInput
                    detectTapGestures { o -> repo.seekTo(((o.x / size.width).coerceIn(0f, 1f) * media.duration).toLong()) }
                },
        ) {
            val mid = size.height / 2
            val end = size.width * shown
            val a = size.height * 0.16f * amp
            val stroke = 4.dp.toPx()
            val path = Path()
            var x = 0f
            path.moveTo(0f, mid)
            while (x <= end) {
                path.lineTo(x, mid + a * sin(x / (size.height * 0.5f) + phase))
                x += 2f
            }
            drawPath(path, line, style = Stroke(stroke, cap = StrokeCap.Round))
            if (end < size.width - stroke * 2) {
                drawLine(line.copy(alpha = 0.3f), Offset(end + stroke * 2, mid), Offset(size.width, mid), stroke, StrokeCap.Round)
            }
        }
        if (canSeek) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(time((shown * media.duration).toLong()), color = text.copy(alpha = 0.75f), fontSize = 12.sp)
                Text(time(media.duration), color = text.copy(alpha = 0.75f), fontSize = 12.sp)
            }
        }
    }
}
