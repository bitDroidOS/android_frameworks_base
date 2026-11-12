/*
 * Copyright (C) 2026 bitDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.driftvane.glance

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import kotlin.math.abs

private val BarShape = RoundedCornerShape(50)

/**
 * bitDroid: the glance stack's mini player, shrunk into a pill that lives in the status bar.
 * Same moving Glow gradient, spinning art, bouncing EQ bars and play / pause as the lock screen.
 * Tap opens the music app, swipe left / right skips, the round button plays / pauses.
 * Hidden on the lock screen (the glance stack is already there) and when nothing is playing.
 */
@Composable
fun DriftGlanceBar(
    isOnKeyguard: Boolean,
    maxWidth: Dp,
    modifier: Modifier = Modifier,
    onShowingChanged: (Boolean) -> Unit = {},
) {
    val repo = DriftGlanceRepository.instance ?: return
    val on by repo.barEnabled.collectAsStateWithLifecycle()
    val media by repo.media.mediaEvent.collectAsStateWithLifecycle()
    val m = media
    val visible = on && !isOnKeyguard && m != null && m.track.isNotBlank()
    LaunchedEffect(visible) {
        onShowingChanged(visible)
        if (!visible) DriftGlanceBarPanel.dismiss()
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(220)) +
            scaleIn(spring(dampingRatio = 0.55f, stiffness = 420f), initialScale = 0.6f) +
            expandHorizontally(spring(dampingRatio = 0.8f, stiffness = 380f), expandFrom = Alignment.Start),
        exit = fadeOut(tween(160)) + scaleOut(tween(180), targetScale = 0.7f) +
            shrinkHorizontally(tween(220), shrinkTowards = Alignment.Start),
        modifier = modifier,
    ) {
        if (m != null) GlanceBarPill(repo, m, maxWidth)
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun GlanceBarPill(
    repo: DriftGlanceRepository,
    media: com.android.systemui.axdynamicbar.model.IslandEvent.Media,
    maxWidth: Dp,
) {
    val art = rememberArt(media.albumArt)
    val tint = remember(art) { artTint(art, dark = false) }
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dragX = remember { Animatable(0f) }
    var centerX by remember { mutableFloatStateOf(0f) }
    // little bump every time the track changes
    val bump = remember { Animatable(1f) }
    LaunchedEffect(media.track) {
        bump.snapTo(0.9f)
        bump.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 520f))
    }
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val squish by animateFloatAsState(if (pressed) 0.9f else 1f, spring(dampingRatio = 0.45f, stiffness = 650f), label = "sq")

    Box(
        Modifier
            .padding(end = 6.dp)
            .height(26.dp)
            .widthIn(max = maxWidth)
            .onGloballyPositioned { val b = it.boundsInWindow(); centerX = b.center.x }
            .graphicsLayer {
                scaleX = bump.value * squish
                scaleY = bump.value * (1f + (1f - squish) * 0.5f)
            }
            .clip(BarShape)
            // the pill hugs its content and glides to a new width when the title changes
            .animateContentSize(spring(dampingRatio = 0.8f, stiffness = 420f))
    ) {
        // matchParentSize: the gradient only covers the pill, never more
        GlowBackground(Modifier.matchParentSize(), tint = tint, energy = if (media.isPlaying) 1f else 0.35f)
        Row(
            Modifier
                .border(1.dp, Color.White.copy(alpha = 0.18f), BarShape)
                .pointerInput(Unit) {
                    var tx = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { tx = 0f },
                        onDragEnd = {
                            if (abs(tx) > 50f) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (tx < 0) repo.skipNext() else repo.skipPrev()
                            }
                            scope.launch { dragX.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 500f)) }
                        },
                        onDragCancel = { scope.launch { dragX.animateTo(0f) } },
                    ) { change, d ->
                        change.consume()
                        tx += d
                        scope.launch { dragX.snapTo((tx * 0.4f).coerceIn(-28f, 28f)) }
                    }
                }
                .combinedClickable(
                    interactionSource = src,
                    indication = null,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        DriftGlanceBarPanel.toggle(context, repo, centerX)
                    },
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        repo.openMusic()
                    },
                )
                .padding(start = 4.dp, end = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f, fill = false).graphicsLayer {
                    translationX = dragX.value
                    alpha = 1f - abs(dragX.value) / 60f
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SpinArt(art, media.isPlaying)
                Spacer(Modifier.width(7.dp))
                AnimatedContent(
                    targetState = media.track,
                    transitionSpec = {
                        (fadeIn(tween(240)) + slideInVertically(spring(dampingRatio = 0.75f, stiffness = 420f)) { it }) togetherWith
                            (fadeOut(tween(140)) + slideOutVertically(tween(160)) { -it })
                    },
                    label = "barTrack",
                    // takes what's left, so a long title shrinks instead of pushing the button out
                    modifier = Modifier.weight(1f, fill = false),
                ) { track ->
                    Text(
                        track,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier.widthIn(max = 110.dp)
                            .then(if (media.isPlaying) Modifier.basicMarquee(iterations = Int.MAX_VALUE) else Modifier),
                    )
                }
                Spacer(Modifier.width(7.dp))
                EqBars(media.isPlaying, Modifier.height(10.dp))
            }
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier.size(20.dp).bouncyClick { repo.togglePlayPause() }
                    .clip(CircleShape).background(Glow.Lilac),
                contentAlignment = Alignment.Center,
            ) { PlayPauseIcon(media.isPlaying, Glow.OnLilac, 13.dp) }
        }
    }
}

/** Round album art that spins like a record while playing. */
@Composable
private fun SpinArt(art: androidx.compose.ui.graphics.ImageBitmap?, playing: Boolean) {
    val tr = rememberInfiniteTransition("barSpin")
    val spin by tr.animateFloat(0f, 360f, infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "spin")
    val stopped = remember { Animatable(0f) }
    LaunchedEffect(playing) { if (!playing) stopped.snapTo(spin) }
    Box(
        Modifier.size(18.dp)
            .graphicsLayer { rotationZ = if (playing) spin else stopped.value }
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.15f)),
        contentAlignment = Alignment.Center,
    ) {
        if (art != null) {
            Image(art, null, contentScale = ContentScale.Crop, modifier = Modifier.size(18.dp))
        } else {
            Icon(Icons.Filled.MusicNote, null, tint = Color.White, modifier = Modifier.size(12.dp))
        }
    }
}
