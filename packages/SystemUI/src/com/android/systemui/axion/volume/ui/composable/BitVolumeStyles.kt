/*
 * SPDX-FileCopyrightText: bitDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.axion.volume.ui.composable

import android.media.AudioManager
import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.systemui.axion.volume.domain.model.AxionRingerMode
import com.android.systemui.axion.volume.domain.model.AxionVolumeStreamModel
import com.android.systemui.axion.volume.ui.viewmodel.AxionVolumeDialogUiState
import com.android.systemui.axion.volume.ui.viewmodel.AxionVolumeDialogViewModel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * bitDroid volume panels (Settings.System "bitdroid_volume_style"), each a different design:
 *   0 Classic  - the side panel (AxionOS) that was here before
 *   1 Island   - a black pill drops out of the camera island at the top: icon, bar, percent
 *   2 One UI   - a wide card at the top: stream name, thick slider, Ring / Vibrate / Silent
 *   3 Edge     - just a thin glowing line on the screen edge with a number bubble that rides it
 *   4 Dial     - a round cookie on the side with a ring that fills and a big number
 *   5 Dock     - a floating pill at the bottom, above the gesture bar
 * Every one: drag to change the volume, tap the icon to switch Ring / Vibrate / Silent.
 */

object BitVolume {
    const val KEY = "bitdroid_volume_style"

    fun style(ctx: android.content.Context): Int =
        runCatching { Settings.System.getInt(ctx.contentResolver, KEY, 0) }.getOrDefault(0).coerceIn(0, 5)
}

// the stream's level is already 0..1 (the slider fraction), and setVolume takes 0..1 too
private fun AxionVolumeStreamModel.fraction(): Float = level.coerceIn(0f, 1f)

private fun AxionVolumeStreamModel.label(): String = when (streamType) {
    AudioManager.STREAM_MUSIC -> "Media"
    AudioManager.STREAM_RING -> "Ring"
    AudioManager.STREAM_NOTIFICATION -> "Notifications"
    AudioManager.STREAM_ALARM -> "Alarm"
    AudioManager.STREAM_VOICE_CALL -> "Call"
    else -> "Volume"
}

/** Draws the chosen bitDroid style. [visible] runs 0..1 as the panel shows and hides. */
@Composable
fun BitVolumePanel(style: Int, viewModel: AxionVolumeDialogViewModel, uiState: AxionVolumeDialogUiState, visible: Float) {
    val ds = uiState.dialogState
    val stream = ds.volumeStreams.find { it.streamType == ds.activeStream }
        ?: ds.volumeStreams.find { it.streamType == AudioManager.STREAM_MUSIC } ?: return
    val vm by rememberUpdatedState(viewModel)
    val s by rememberUpdatedState(stream)
    val set: (Float) -> Unit = { f ->
        val st = s
        vm.setVolume(st.streamType, f.coerceIn(0f, 1f))
        vm.rescheduleTimeout()
    }
    val frac by animateFloatAsState(stream.fraction(), spring(dampingRatio = 0.9f, stiffness = 900f), label = "vol")
    val pct = (stream.fraction() * 100).roundToInt()
    val ringer = ds.ringerMode
    val icon = if (stream.streamType == AudioManager.STREAM_RING && ringer != AxionRingerMode.NORMAL) ringer.iconRes else stream.iconRes
    run {
        when (style) {
            1 -> IslandStyle(frac, pct, icon, visible, set) { vm.cycleRingerMode(); vm.rescheduleTimeout() }
            2 -> OneUiStyle(stream, frac, pct, icon, ringer, visible, set,
                onRinger = { m -> vm.setRingerMode(m); vm.rescheduleTimeout() })
            3 -> EdgeStyle(frac, pct, uiState.isLeftSide, visible, set)
            4 -> DialStyle(frac, pct, icon, uiState.isLeftSide, visible, set) { vm.cycleRingerMode(); vm.rescheduleTimeout() }
            else -> DockStyle(frac, pct, icon, visible, set) { vm.cycleRingerMode(); vm.rescheduleTimeout() }
        }
    }
}

/** Horizontal drag: x across the width sets the volume. */
private fun Modifier.dragHorizontal(set: (Float) -> Unit): Modifier = this
    .pointerInput(Unit) { detectTapGestures { set(it.x / size.width) } }
    .pointerInput(Unit) { detectDragGestures { ch, _ -> ch.consume(); set(ch.position.x / size.width) } }

/** Vertical drag: higher up = louder. */
private fun Modifier.dragVertical(set: (Float) -> Unit): Modifier = this
    .pointerInput(Unit) { detectTapGestures { set(1f - it.y / size.height) } }
    .pointerInput(Unit) { detectDragGestures { ch, _ -> ch.consume(); set(1f - ch.position.y / size.height) } }

// ---------------------------------------------------------------------------------- 1 Island

@Composable
private fun IslandStyle(
    frac: Float, pct: Int, icon: Int, visible: Float, set: (Float) -> Unit, onIcon: () -> Unit,
) {
    // It IS the island: a black shape that starts at the camera and grows down and out of it.
    // The camera sits in its top part; the controls sit in the row under the camera.
    val ctx = LocalContext.current
    val dens = ctx.resources.displayMetrics.density
    val cut = remember { ctx.display?.cutout?.boundingRectTop?.takeIf { !it.isEmpty } }
    val camTop = ((cut?.top ?: (8 * dens).toInt()) / dens).dp
    val camBottom = ((cut?.bottom ?: (40 * dens).toInt()) / dens).dp
    Column(
        Modifier.padding(top = (camTop - 6.dp).coerceAtLeast(0.dp))
            .graphicsLayer {
                scaleX = 0.35f + 0.65f * visible
                scaleY = 0.45f + 0.55f * visible
                alpha = (visible * 3f).coerceAtMost(1f)
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
            }
            .width(320.dp).clip(RoundedCornerShape(30.dp)).background(Color.Black)
            .padding(horizontal = 10.dp),
    ) {
        Spacer(Modifier.height(camBottom - camTop + 10.dp))
        Row(Modifier.height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(Color(0xFF1E1E24)).clickable { onIcon() },
                contentAlignment = Alignment.Center) {
                Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Box(Modifier.weight(1f).height(40.dp).padding(horizontal = 12.dp).dragHorizontal(set), contentAlignment = Alignment.CenterStart) {
                Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f)))
                Box(Modifier.fillMaxWidth(frac.coerceAtLeast(0.02f)).height(8.dp).clip(CircleShape)
                    .background(Brush.horizontalGradient(listOf(Color(0xFF8AB4FF), Color.White))))
            }
            Text("$pct", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.width(36.dp).padding(end = 6.dp))
        }
        Spacer(Modifier.height(6.dp))
    }
}

// ---------------------------------------------------------------------------------- 2 One UI

@Composable
private fun OneUiStyle(
    stream: AxionVolumeStreamModel, frac: Float, pct: Int, icon: Int, ringer: AxionRingerMode, visible: Float,
    set: (Float) -> Unit, onRinger: (AxionRingerMode) -> Unit,
) {
    Column(
        Modifier.padding(horizontal = 0.dp, vertical = 4.dp)
            .offset { IntOffset(0, ((1f - visible) * -60f).roundToInt()) }
            .graphicsLayer { alpha = visible }
            .fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(Color(0xF2201E26))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(30.dp))
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(20.dp))
            Text(stream.label(), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 10.dp).weight(1f))
            Text("$pct%", color = Color.White.copy(alpha = 0.7f), fontSize = 15.sp)
        }
        Box(Modifier.padding(top = 14.dp).fillMaxWidth().height(34.dp).clip(RoundedCornerShape(17.dp))
            .background(Color.White.copy(alpha = 0.12f)).dragHorizontal(set)) {
            Box(Modifier.fillMaxWidth(frac.coerceAtLeast(0.06f)).fillMaxHeight().clip(RoundedCornerShape(17.dp))
                .background(Color.White))
        }
        Row(Modifier.padding(top = 14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AxionRingerMode.values().forEach { m ->
                val on = m == ringer
                Row(
                    Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(20.dp))
                        .background(if (on) Color(0xFF8AB4FF) else Color.White.copy(alpha = 0.08f))
                        .clickable { onRinger(m) },
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(m.iconRes), null, tint = if (on) Color.Black else Color.White, modifier = Modifier.size(16.dp))
                    Text(m.label, color = if (on) Color.Black else Color.White, fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------- 3 Edge

@Composable
private fun EdgeStyle(
    frac: Float, pct: Int, left: Boolean, visible: Float, set: (Float) -> Unit,
) {
    BoxWithConstraints(
        Modifier.width(64.dp).height(300.dp).graphicsLayer { alpha = visible }.dragVertical(set),
    ) {
        val h = maxHeight
        // the line
        Box(Modifier.align(if (left) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 6.dp)
            .width(6.dp).fillMaxHeight().clip(CircleShape).background(Color.White.copy(alpha = 0.18f)))
        Box(Modifier.align(if (left) Alignment.BottomStart else Alignment.BottomEnd).padding(horizontal = 6.dp)
            .width(6.dp).fillMaxHeight(frac.coerceAtLeast(0.02f)).clip(CircleShape)
            .background(Brush.verticalGradient(listOf(Color.White, Color(0xFF8AB4FF)))))
        // the number bubble riding the line
        Box(
            Modifier.align(if (left) Alignment.TopStart else Alignment.TopEnd)
                .offset(x = if (left) 18.dp else (-18).dp, y = (h - 36.dp) * (1f - frac))
                .size(36.dp).clip(CircleShape).background(Color.Black),
            contentAlignment = Alignment.Center,
        ) { Text("$pct", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
    }
}

// ---------------------------------------------------------------------------------- 4 Dial

@Composable
private fun DialStyle(
    frac: Float, pct: Int, icon: Int, left: Boolean, visible: Float, set: (Float) -> Unit, onIcon: () -> Unit,
) {
    Box(
        Modifier.padding(horizontal = 2.dp)
            .graphicsLayer { scaleX = 0.6f + 0.4f * visible; scaleY = scaleX; alpha = visible }
            .size(150.dp).dragVertical(set),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            // a scalloped cookie
            val r = size.minDimension / 2f
            val path = androidx.compose.ui.graphics.Path()
            val lobes = 10
            for (i in 0..200) {
                val t = i / 200f * 2f * PI.toFloat()
                val rr = r * (0.93f + 0.07f * cos(lobes * t))
                val x = center.x + rr * cos(t)
                val y = center.y + rr * sin(t)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(path, Color(0xF2201E26))
            val inset = 18.dp.toPx()
            drawArc(Color.White.copy(alpha = 0.15f), 135f, 270f, false, Offset(inset, inset),
                Size(size.width - inset * 2, size.height - inset * 2), style = Stroke(9.dp.toPx(), cap = StrokeCap.Round))
            drawArc(Color(0xFF8AB4FF), 135f, 270f * frac, false, Offset(inset, inset),
                Size(size.width - inset * 2, size.height - inset * 2), style = Stroke(9.dp.toPx(), cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$pct", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Box(Modifier.size(30.dp).clip(CircleShape).clickable { onIcon() }, contentAlignment = Alignment.Center) {
                Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
    }
}

// ---------------------------------------------------------------------------------- 5 Dock

@Composable
private fun DockStyle(
    frac: Float, pct: Int, icon: Int, visible: Float, set: (Float) -> Unit, onIcon: () -> Unit,
) {
    Row(
        Modifier.padding(bottom = 6.dp)
            .offset { IntOffset(0, ((1f - visible) * 80f).roundToInt()) }
            .graphicsLayer { alpha = visible }
            .width(330.dp).height(64.dp).clip(RoundedCornerShape(32.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF2A1F4A), Color(0xFF14202E))))
            .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(32.dp))
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(15.dp)).background(Color.White).clickable { onIcon() },
            contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, tint = Color.Black, modifier = Modifier.size(20.dp))
        }
        // segmented bar: 16 little blocks that light up
        Row(Modifier.weight(1f).height(44.dp).padding(horizontal = 12.dp).dragHorizontal(set),
            horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            val n = 16
            repeat(n) { i ->
                val lit = (i + 0.5f) / n <= frac
                Box(Modifier.weight(1f).height(if (lit) 22.dp else 14.dp).clip(RoundedCornerShape(3.dp))
                    .background(if (lit) Color(0xFFC7BFFF) else Color.White.copy(alpha = 0.15f)))
            }
        }
        Text("$pct", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(30.dp))
    }
}


/** Where each style sits on the screen. */
fun bitVolumeAlignment(style: Int, left: Boolean): Alignment = when (style) {
    1, 2 -> Alignment.TopCenter
    5 -> Alignment.BottomCenter
    else -> if (left) Alignment.CenterStart else Alignment.CenterEnd
}
