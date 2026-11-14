/*
 * SPDX-FileCopyrightText: bitDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.driftvane.qs

import com.android.systemui.driftvane.bloom.bloomSquish
import android.content.Context
import android.media.AudioManager
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.android.systemui.brightness.domain.model.GammaBrightness
import com.android.systemui.brightness.ui.viewmodel.BrightnessSliderViewModel
import com.android.systemui.brightness.ui.viewmodel.Drag
import com.android.systemui.driftvane.glance.DriftGlanceRepository
import com.android.systemui.driftvane.glance.CookieArt
import com.android.systemui.driftvane.glance.CookieButtonGroup
import com.android.systemui.driftvane.glance.CookieWave
import com.android.systemui.driftvane.glance.cookieTones
import com.android.systemui.driftvane.glance.liveProgress
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val HubOnContent = Color(0xFF21005D)

/** bitDroid Bloom: Material You tones for the Hub row. */
private data class HubTones(val surface: Color, val fillTop: Color, val fill: Color, val onFill: Color, val onSurface: Color)

@Composable
private fun hubTones(): HubTones {
    val context = LocalContext.current
    val conf = androidx.compose.ui.platform.LocalConfiguration.current
    return remember(conf) {
        fun g(id: Int, fb: Long) = runCatching { Color(context.getColor(id)) }.getOrElse { Color(fb) }
        HubTones(
            surface = g(android.R.color.system_accent2_800, 0xFF332D41),
            fillTop = g(android.R.color.system_accent1_100, 0xFFEADDFF),
            fill = g(android.R.color.system_accent1_200, 0xFFD0BCFF),
            onFill = g(android.R.color.system_accent1_900, 0xFF21005D),
            onSurface = g(android.R.color.system_accent2_50, 0xFFF6EDFF),
        )
    }
}

/**
 * bitDroid Hub: the row under the tiles. A media card (album art, title, artist, progress,
 * previous / play-pause / next) next to tall brightness and volume sliders.
 */
@Composable
fun DriftQsHubRow(
    glance: DriftGlanceRepository,
    brightness: BrightnessSliderViewModel,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().height(136.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HubMediaCard(glance, Modifier.weight(1f).fillMaxHeight())
        BrightnessColumn(brightness, Modifier.width(56.dp).fillMaxHeight())
        VolumeColumn(Modifier.width(56.dp).fillMaxHeight())
    }
}

@Composable
private fun HubMediaCard(glance: DriftGlanceRepository, modifier: Modifier) {
    // bitDroid Bloom: the cookie player card (light Material You surface, cookie album art,
    // wavy progress and the squishy previous / play / next group)
    val media by glance.media.mediaEvent.collectAsState()
    val m = media
    val ct = cookieTones()
    val art = remember(m?.albumArt) {
        runCatching { m?.albumArt?.toBitmap(320, 320)?.asImageBitmap() }.getOrNull()
    }
    Column(
        modifier
            .clip(RoundedCornerShape(30.dp))
            .background(ct.container)
            .clickable(remember { MutableInteractionSource() }, indication = null) { glance.openMusic() }
            .padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CookieArt(art, 48.dp, m?.isPlaying == true, ct)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(m?.track ?: "Nothing playing", color = ct.onContainer, fontSize = 14.sp,
                    fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (m == null) "Tap to open music" else m.artist,
                    color = ct.onContainer.copy(alpha = 0.7f), fontSize = 12.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (m != null) {
                    Spacer(Modifier.height(3.dp))
                    CookieWave(liveProgress(m), m.isPlaying, ct.onContainer, Modifier.fillMaxWidth().height(6.dp))
                }
            }
        }
        if (m != null) {
            CookieButtonGroup(
                playing = m.isPlaying,
                tones = ct,
                onPrev = { glance.skipPrev() },
                onToggle = { glance.togglePlayPause() },
                onNext = { glance.skipNext() },
                modifier = Modifier.fillMaxWidth(),
                small = 38.dp,
                wide = 70.dp,
                height = 44.dp,
            )
        }
    }
}

@Composable
private fun HubRoundButton(
    modifier: Modifier,
    filled: Boolean,
    onClick: () -> Unit,
    glyph: DrawScope.(Color) -> Unit,
) {
    val fg = if (filled) HubOnContent else Color.White
    Box(
        modifier.clip(CircleShape)
            .background(if (filled) Color.White else Color(0x33000000))
            .bloomSquish().clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Canvas(Modifier.size(14.dp)) { glyph(fg) } }
}

private fun DrawScope.drawPlay(c: Color) {
    val w = size.width; val h = size.height
    drawPath(Path().apply { moveTo(w * 0.2f, 0f); lineTo(w, h / 2); lineTo(w * 0.2f, h); close() }, c)
}

private fun DrawScope.drawPause(c: Color) {
    val w = size.width; val h = size.height
    drawRect(c, Offset(w * 0.15f, 0f), androidx.compose.ui.geometry.Size(w * 0.25f, h))
    drawRect(c, Offset(w * 0.6f, 0f), androidx.compose.ui.geometry.Size(w * 0.25f, h))
}

private fun DrawScope.drawSkip(c: Color, forward: Boolean) {
    val w = size.width; val h = size.height
    val p = Path()
    if (forward) {
        p.moveTo(0f, 0f); p.lineTo(w * 0.75f, h / 2); p.lineTo(0f, h); p.close()
        drawPath(p, c); drawRect(c, Offset(w * 0.8f, 0f), androidx.compose.ui.geometry.Size(w * 0.2f, h))
    } else {
        p.moveTo(w, 0f); p.lineTo(w * 0.25f, h / 2); p.lineTo(w, h); p.close()
        drawPath(p, c); drawRect(c, Offset(0f, 0f), androidx.compose.ui.geometry.Size(w * 0.2f, h))
    }
}

/** A tall pill slider: drag or tap anywhere, it fills from the bottom. */
@Composable
private fun HubSlider(
    value: Float,
    onChange: (Float) -> Unit,
    onDone: (Float) -> Unit,
    modifier: Modifier,
    glyph: DrawScope.(Color) -> Unit,
) {
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    val shape = RoundedCornerShape(28.dp)
    val tones = hubTones()
    BoxWithConstraints(
        modifier.clip(shape).background(tones.surface)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    fun at(y: Float) = (1f - y / size.height).coerceIn(0f, 1f)
                    var v = at(down.position.y)
                    change(v)
                    down.consume()
                    while (true) {
                        val e = awaitPointerEvent()
                        val p = e.changes.firstOrNull { it.id == down.id } ?: break
                        if (!p.pressed) break
                        v = at(p.position.y)
                        change(v)
                        p.consume()
                    }
                    done(v)
                }
            }
    ) {
        val v = value.coerceIn(0f, 1f)
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(v)
                .background(Brush.verticalGradient(listOf(tones.fillTop, tones.fill)))
        )
        Canvas(Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp).size(20.dp)) {
            glyph(if (v > 0.12f) tones.onFill else tones.onSurface)
        }
    }
}

@Composable
private fun BrightnessColumn(vm: BrightnessSliderViewModel, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val min = vm.minBrightness.value
    val max = vm.maxBrightness.value
    val current = vm.currentBrightness.value
    var dragging by remember { mutableStateOf<Float?>(null) }
    val shown =
        dragging ?: if (current < 0 || max <= min) 0.5f else (current - min).toFloat() / (max - min)
    fun gamma(f: Float) = GammaBrightness((min + f * (max - min)).roundToInt())
    HubSlider(
        value = shown,
        onChange = { f ->
            dragging = f
            scope.launch { vm.onDrag(Drag.Dragging(gamma(f))) }
        },
        onDone = { f ->
            scope.launch {
                vm.onDrag(Drag.Stopped(gamma(f)))
                dragging = null
            }
        },
        modifier = modifier,
    ) { c ->
        // sun
        val r = size.minDimension * 0.22f
        val ctr = Offset(size.width / 2, size.height / 2)
        drawCircle(c, r, ctr)
        for (i in 0 until 8) {
            val a = Math.toRadians(i * 45.0)
            val s = Offset(ctr.x + (r * 1.6f) * kotlin.math.cos(a).toFloat(), ctr.y + (r * 1.6f) * kotlin.math.sin(a).toFloat())
            val e = Offset(ctr.x + (r * 2.2f) * kotlin.math.cos(a).toFloat(), ctr.y + (r * 2.2f) * kotlin.math.sin(a).toFloat())
            drawLine(c, s, e, strokeWidth = size.minDimension * 0.09f)
        }
    }
}

@Composable
private fun VolumeColumn(modifier: Modifier) {
    val context = LocalContext.current
    val view = LocalView.current
    val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val max = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var level by remember { mutableFloatStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max) }
    var dragging by remember { mutableStateOf(false) }
    // follow volume changes made elsewhere (buttons, apps) while the shade is open
    LaunchedEffect(Unit) {
        while (true) {
            delay(400)
            if (!dragging) level = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
        }
    }
    var lastStep by remember { mutableStateOf(-1) }
    fun apply(f: Float) {
        val step = (f * max).roundToInt()
        if (step != lastStep) {
            lastStep = step
            runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0) }
            view.performHapticFeedback(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK)
        }
    }
    HubSlider(
        value = level,
        onChange = { f -> dragging = true; level = f; apply(f) },
        onDone = { f -> level = f; apply(f); dragging = false },
        modifier = modifier,
    ) { c ->
        // speaker
        val w = size.width; val h = size.height
        drawRect(c, Offset(w * 0.05f, h * 0.35f), androidx.compose.ui.geometry.Size(w * 0.25f, h * 0.3f))
        drawPath(Path().apply { moveTo(w * 0.28f, h * 0.35f); lineTo(w * 0.6f, h * 0.08f); lineTo(w * 0.6f, h * 0.92f); lineTo(w * 0.28f, h * 0.65f); close() }, c)
        drawArc(c, -45f, 90f, false, Offset(w * 0.55f, h * 0.25f), androidx.compose.ui.geometry.Size(w * 0.4f, h * 0.5f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.09f))
    }
}
