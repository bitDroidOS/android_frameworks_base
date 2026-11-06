/*
 * SPDX-FileCopyrightText: DriftVaneOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.driftvane.glance

import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private val MiniShape = RoundedCornerShape(26.dp)

/** Docked height of the mini player (it sits in the bottom row, between the shortcuts). */
val DriftGlanceStackMaxHeight = 56.dp

@Composable
fun DriftGlanceStack(repo: DriftGlanceRepository, modifier: Modifier = Modifier) {
    val show by repo.canShow.collectAsStateWithLifecycle()
    val expanded by repo.playerExpanded.collectAsStateWithLifecycle()
    val media by repo.media.mediaEvent.collectAsStateWithLifecycle()
    val battery by repo.battery.collectAsStateWithLifecycle()

    if (expanded) {
        FullscreenPlayer(repo, media, battery, modifier.fillMaxSize())
        return
    }

    val alpha by animateFloatAsState(if (show) 1f else 0f, label = "driftMiniAlpha")
    if (alpha <= 0f) return
    val m = media
    if (m == null || m.track.isBlank()) return

    MiniPlayer(
        media = m,
        enabled = show,
        onOpen = { if (show) repo.openPlayer() },
        onToggle = { repo.togglePlayPause() },
        modifier = modifier.fillMaxSize().graphicsLayer { this.alpha = alpha },
    )
}

// --------------------------------------------------------------------- mini player

@Composable
private fun MiniPlayer(
    media: com.android.systemui.axdynamicbar.model.IslandEvent.Media,
    enabled: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val art = rememberArt(media.albumArt)
    Row(
        modifier
            .fillMaxSize()
            .clip(MiniShape)
            .background(Color.Black.copy(alpha = 0.42f))
            .pointerInput(enabled) {
                if (enabled) detectVerticalDragGestures { _, dy -> if (dy < -6f) onOpen() }
            }
            .clickable(enabled = enabled, onClick = onOpen)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Vinyl(art, media.isPlaying, 36.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(media.track, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (media.artist.isNotBlank()) {
                Text(media.artist, color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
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

// --------------------------------------------------------------------- full-screen player

@Composable
private fun FullscreenPlayer(
    repo: DriftGlanceRepository,
    media: com.android.systemui.axdynamicbar.model.IslandEvent.Media?,
    battery: DriftGlanceRepository.Battery,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val pager = rememberPagerState(0) { 2 }
    Box(modifier.background(cs.surface.copy(alpha = 0.97f))) {
        VerticalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
            if (page == 0) NowPlayingPage(repo, media) else ChargingPage(battery)
        }
        // close handle
        Box(
            Modifier.align(Alignment.TopCenter).padding(top = 10.dp).size(40.dp)
                .clip(CircleShape).clickable { repo.closePlayer() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.KeyboardArrowDown, null, tint = cs.onSurface, modifier = Modifier.size(26.dp))
        }
        // page dots
        Column(
            Modifier.align(Alignment.CenterEnd).padding(end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            repeat(2) { i ->
                val sel = i == pager.currentPage
                Box(
                    Modifier.size(if (sel) 8.dp else 6.dp).clip(CircleShape)
                        .background(if (sel) cs.primary else cs.onSurface.copy(alpha = 0.3f))
                )
            }
        }
    }
}

@Composable
private fun NowPlayingPage(
    repo: DriftGlanceRepository,
    media: com.android.systemui.axdynamicbar.model.IslandEvent.Media?,
) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (media == null) {
            Text("Nothing playing", color = cs.onSurfaceVariant, fontSize = 16.sp)
            return
        }
        val art = rememberArt(media.albumArt)
        Vinyl(art, media.isPlaying, 220.dp)
        Spacer(Modifier.height(28.dp))
        Text(media.track, color = cs.onSurface, fontSize = 22.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth())
        if (media.artist.isNotBlank()) {
            Text(media.artist, color = cs.onSurfaceVariant, fontSize = 15.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth())
        }
        if (media.outputDeviceName.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Headphones, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(media.outputDeviceName, color = cs.onSurfaceVariant, fontSize = 12.sp, maxLines = 1)
            }
        }
        Spacer(Modifier.height(22.dp))
        SeekBar(repo, media)
        Spacer(Modifier.height(16.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CtlIcon(Icons.Filled.Shuffle, 22.dp, cs.onSurfaceVariant) {}
            CtlIcon(Icons.Filled.SkipPrevious, 34.dp, cs.onSurface) { repo.skipPrev() }
            Box(
                Modifier.size(64.dp).clip(CircleShape).background(cs.primary)
                    .clickable { repo.togglePlayPause() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (media.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    null, tint = cs.onPrimary, modifier = Modifier.size(30.dp),
                )
            }
            CtlIcon(Icons.Filled.SkipNext, 34.dp, cs.onSurface) { repo.skipNext() }
            CtlIcon(Icons.Filled.Repeat, 22.dp, cs.onSurfaceVariant) {}
        }
    }
}

@Composable
private fun SeekBar(
    repo: DriftGlanceRepository,
    media: com.android.systemui.axdynamicbar.model.IslandEvent.Media,
) {
    val cs = MaterialTheme.colorScheme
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
            Text(fmt((value * media.duration).toLong()), color = cs.onSurfaceVariant, fontSize = 11.sp)
            Text(fmt(media.duration), color = cs.onSurfaceVariant, fontSize = 11.sp)
        }
    }
}

@Composable
private fun ChargingPage(b: DriftGlanceRepository.Battery) {
    val cs = MaterialTheme.colorScheme
    val pulse by rememberInfiniteTransition("charge").animateFloat(
        0.35f, 1f,
        infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Reverse),
        label = "pulse",
    )
    val ringAlpha = if (b.plugged) pulse else 1f
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(200.dp).clip(CircleShape)
                    .background(cs.surfaceContainerHighest)
            )
            Box(
                Modifier.fillMaxWidth().size(200.dp).clip(CircleShape)
                    .graphicsLayer { alpha = ringAlpha }
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            (1f - b.level / 100f).coerceIn(0f, 1f) to Color.Transparent,
                            (1f - b.level / 100f).coerceIn(0f, 1f) to
                                (if (b.level <= 15 && !b.plugged) cs.error else cs.primary),
                            1f to (if (b.level <= 15 && !b.plugged) cs.error else cs.primary),
                        )
                    )
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (b.plugged) {
                    Icon(Icons.Filled.BatteryChargingFull, null, tint = cs.onPrimary,
                        modifier = Modifier.size(28.dp))
                }
                Text("${b.level}%", color = cs.onPrimary, fontSize = 40.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            when {
                b.full -> "Charged"
                b.plugged -> "Charging"
                else -> "On battery"
            },
            color = cs.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Medium,
        )
    }
}

// --------------------------------------------------------------------- pieces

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
    val spin by rememberInfiniteTransition("vinyl").animateFloat(
        0f, 360f,
        infiniteRepeatable(tween(9000, easing = LinearEasing)),
        label = "spin",
    )
    val angle = if (playing) spin else 0f
    Box(
        Modifier.size(size).clip(CircleShape).graphicsLayer { rotationZ = angle },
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
        // center label + spindle hole, so it reads as a record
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
