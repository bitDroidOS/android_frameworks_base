/*
 * Copyright (C) 2026 bitDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.driftvane

import android.service.dreams.DreamService
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.android.systemui.driftvane.glance.DriftGlanceRepository
import com.android.systemui.driftvane.glance.rememberArt
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * bitDroid StandBy: put the phone on the charger sideways and it turns into a big Material You
 * clock with the date, battery and what's playing. From 10 pm to 7 am everything goes deep red
 * and dim so it doesn't light up the room.
 *
 * Settings > Display > Screen saver > bitDroid StandBy, "while charging".
 */
class BitStandByDream : DreamService(), LifecycleOwner, SavedStateRegistryOwner, OnBackPressedDispatcherOwner {

    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    private val back = OnBackPressedDispatcher()
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry get() = saved.savedStateRegistry
    override val onBackPressedDispatcher: OnBackPressedDispatcher get() = back

    override fun onCreate() {
        super.onCreate()
        saved.performRestore(null)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = true
        isFullscreen = true
        isScreenBright = false
        val v = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@BitStandByDream)
            setViewTreeSavedStateRegistryOwner(this@BitStandByDream)
            setViewTreeOnBackPressedDispatcherOwner(this@BitStandByDream)
            setContent { StandBy(onExit = { finish() }) }
        }
        setContentView(v)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    override fun onDreamingStopped() {
        registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        super.onDreamingStopped()
    }

    override fun onDestroy() {
        registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        super.onDestroy()
    }
}

@Composable
private fun StandBy(onExit: () -> Unit) {
    val ctx = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000L - now % 1000L) } }
    val hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
    val night = hour >= 22 || hour < 7

    val accent = if (night) Color(0xFFB3261E) else sysColor(ctx, android.R.color.system_accent1_200, 0xFFC7BFFF)
    val soft = if (night) Color(0xFF5C1210) else sysColor(ctx, android.R.color.system_accent2_300, 0xFF9A93C0)
    val repo = DriftGlanceRepository.instance
    val battery = repo?.battery?.collectAsState()?.value
    val media = repo?.media?.mediaEvent?.collectAsState()?.value
    val is24 = android.text.format.DateFormat.is24HourFormat(ctx)
    val time = SimpleDateFormat(if (is24) "HH:mm" else "h:mm", Locale.getDefault()).format(Date(now))
    val date = SimpleDateFormat("EEEE, MMM d", Locale.getDefault()).format(Date(now))

    // slow drift so nothing burns into the screen
    val tr = rememberInfiniteTransition(label = "drift")
    val dx by tr.animateFloat(-14f, 14f, infiniteRepeatable(tween(60_000), RepeatMode.Reverse), label = "dx")
    val dy by tr.animateFloat(-8f, 8f, infiniteRepeatable(tween(47_000), RepeatMode.Reverse), label = "dy")

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .clickable(onClick = onExit),
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 28.dp)
                .graphicsLayer { translationX = dx * density; translationY = dy * density },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            // left: the giant clock
            Column(Modifier.weight(1.3f)) {
                Text(time, color = accent, fontSize = 150.sp, fontWeight = FontWeight.Light,
                    letterSpacing = (-6).sp, maxLines = 1)
                Text(date, color = soft, fontSize = 26.sp, fontWeight = FontWeight.Medium)
            }
            // right: battery ring + what's playing
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally) {
                if (battery != null) {
                    Box(Modifier.size(120.dp), contentAlignment = Alignment.Center) {
                        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                            val w = 12.dp.toPx()
                            drawArc(soft.copy(alpha = 0.3f), 0f, 360f, false,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(w))
                            drawArc(accent, -90f, 360f * battery.level / 100f, false,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(w,
                                    cap = androidx.compose.ui.graphics.StrokeCap.Round))
                        }
                        Text("${battery.level}%", color = accent, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(if (battery.full) "Charged" else if (battery.plugged) "Charging" else "",
                        color = soft, fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp))
                }
                if (media != null && media.track.isNotBlank()) {
                    Spacer(Modifier.height(24.dp))
                    val art = rememberArt(media.albumArt)
                    Row(
                        Modifier.clip(RoundedCornerShape(28.dp))
                            .background(if (night) Color(0xFF1A0605) else Color(0xFF15141C))
                            .clickable { repo?.togglePlayPause() }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(soft.copy(alpha = 0.3f))) {
                            if (art != null && !night) Image(art, null, Modifier.size(52.dp), contentScale = ContentScale.Crop)
                        }
                        Column(Modifier.padding(start = 12.dp).width(180.dp)) {
                            Text(media.track, color = accent, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(media.artist, color = soft, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Box(Modifier.size(40.dp).clip(CircleShape).background(accent), contentAlignment = Alignment.Center) {
                            Text(if (media.isPlaying) "❚❚" else "▶", color = Color.Black, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }
}
