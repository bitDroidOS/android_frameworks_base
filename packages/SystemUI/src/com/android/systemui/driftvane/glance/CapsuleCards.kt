package com.android.systemui.driftvane.glance

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.systemui.axdynamicbar.model.IslandEvent
import kotlinx.coroutines.delay

/*
 * bitDroid: the cards from The Capsule Island app, ported 1:1. With the Capsule island style,
 * a tap on the island drops one of these out of it: the music player, or a card for anything
 * else (download, install, timer, stopwatch, call, recording, charging). Tap a card to open
 * its app.
 */

/** The black card with the item's color glowing from behind the art (same as the app). */
internal fun Modifier.capsuleCardBackground(accent: Color): Modifier = this
    .clip(RoundedCornerShape(34.dp))
    .background(Color.Black)
    .background(
        Brush.radialGradient(
            listOf(accent.copy(alpha = 0.42f), Color.Transparent),
            center = Offset(90f, 40f), radius = 520f,
        )
    )

/** Music: art, title, artist, open-app button, a thin seek bar with times, and big controls. */
@Composable
internal fun CapsuleMediaCard(repo: DriftGlanceRepository, m: IslandEvent.Media, accent: Color, onTouch: () -> Unit) {
    val art = rememberArt(m.albumArt)
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(62.dp).clip(RoundedCornerShape(18.dp)).background(accent.copy(alpha = 0.3f))
                    .clickable(remember { MutableInteractionSource() }, indication = null) {
                        repo.openMusic(); DriftGlanceBarPanel.dismiss()
                    },
            ) {
                if (art != null) Image(art, null, Modifier.size(62.dp), contentScale = ContentScale.Crop)
            }
            Column(Modifier.padding(start = 14.dp).weight(1f)) {
                Text(m.track, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (m.artist.isNotBlank()) Text(m.artist, color = Color.White.copy(alpha = 0.6f), fontSize = 15.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(
                Modifier.align(Alignment.Top).size(32.dp).clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF1C1C22))
                    .clickable { repo.openMusic(); DriftGlanceBarPanel.dismiss() },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.AutoMirrored.Filled.OpenInNew, "Open app", tint = Color.White, modifier = Modifier.size(16.dp)) }
        }
        CapsuleSongProgress(repo, m, onTouch)
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CapsulePlainButton(Icons.Filled.SkipPrevious) { onTouch(); repo.skipPrev() }
            Box(
                Modifier.size(62.dp).clip(CircleShape).background(Color.White)
                    .clickable { onTouch(); repo.togglePlayPause() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (m.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, null,
                    tint = Color.Black, modifier = Modifier.size(32.dp))
            }
            CapsulePlainButton(Icons.Filled.SkipNext) { onTouch(); repo.skipNext() }
        }
    }
}

@Composable
private fun CapsulePlainButton(icon: ImageVector, onClick: () -> Unit) {
    Box(
        Modifier.size(52.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(34.dp)) }
}

/** Thin white bar with a dot and the times under it. Drag it to seek. */
@Composable
private fun CapsuleSongProgress(repo: DriftGlanceRepository, m: IslandEvent.Media, onTouch: () -> Unit) {
    if (m.duration <= 0L) return
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(m.isPlaying, m.position) {
        while (true) { now = SystemClock.elapsedRealtime(); delay(500) }
    }
    val pos = (if (m.isPlaying && m.positionUpdateTime > 0L)
        m.position + ((now - m.positionUpdateTime) * m.playbackSpeed).toLong() else m.position)
        .coerceIn(0L, m.duration)
    var dragging by remember { mutableStateOf(false) }
    var dragFrac by remember { mutableFloatStateOf(0f) }
    val frac = if (dragging) dragFrac else (pos.toFloat() / m.duration).coerceIn(0f, 1f)
    Column(Modifier.padding(top = 18.dp)) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().height(14.dp).pointerInput(m.duration) {
                val w = size.width.toFloat().coerceAtLeast(1f)
                detectHorizontalDragGestures(
                    onDragStart = { o -> dragging = true; dragFrac = (o.x / w).coerceIn(0f, 1f); onTouch() },
                    onDragEnd = { repo.seekTo((dragFrac * m.duration).toLong()); dragging = false },
                    onDragCancel = { dragging = false },
                ) { ch, dx -> ch.consume(); dragFrac = (dragFrac + dx / w).coerceIn(0f, 1f) }
            },
        ) {
            val w = maxWidth
            Box(Modifier.align(Alignment.CenterStart).fillMaxWidth().height(5.dp)
                .clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.18f)))
            Box(Modifier.align(Alignment.CenterStart).width(w * frac).height(5.dp)
                .clip(RoundedCornerShape(50)).background(Color.White))
            Box(Modifier.align(Alignment.CenterStart).offset(x = (w - 12.dp) * frac).size(12.dp)
                .clip(CircleShape).background(Color.White))
        }
        val shownPos = if (dragging) (dragFrac * m.duration).toLong() else pos
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Text(capsuleClock(shownPos), color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text("-" + capsuleClock(m.duration - shownPos), color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
        }
    }
}

/**
 * The card for everything that isn't music: downloads, installs, timers, stopwatches, calls,
 * recordings, charging. Tap anywhere on it to open the app.
 */
@Composable
internal fun CapsuleInfoCard(e: IslandEvent, accent: Color, tones: CookieTones) {
    val context = LocalContext.current
    val (head, sub) = when (e) {
        is IslandEvent.PromotedOngoing ->
            if (isNav(e)) e.title to e.text
            else e.title.ifBlank { e.text.ifBlank { e.appName } } to
                (if (e.title.isNotBlank() && e.text.isNotBlank()) e.text else e.appName)
        is IslandEvent.Call -> (e.callerName ?: e.number ?: "Call") to
            (if (e.callType.contains("incoming", true)) "Incoming call" else "On a call")
        is IslandEvent.Timer -> "Timer" to e.label.ifBlank { if (e.isPaused) "Paused" else "" }
        is IslandEvent.Stopwatch -> "Stopwatch" to e.label.ifBlank { if (e.isRunning) "" else "Paused" }
        is IslandEvent.Alarm -> "Alarm" to e.label
        is IslandEvent.AudioRecording -> "Recording" to e.appName
        is IslandEvent.Charging -> (if (e.isWireless) "Charging wirelessly" else "Charging") to (e.timeRemaining ?: "")
        else -> "" to ""
    }
    Column(
        Modifier.clickable(remember { MutableInteractionSource() }, indication = null) {
            openCard(context, e); DriftGlanceBarPanel.dismiss()
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp)) { CapsuleTile(e, 52.dp, accent, tones) }
            Column(Modifier.padding(start = 14.dp).weight(1f)) {
                Text(head, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (sub.isNotBlank()) Text(sub, color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(accent.copy(alpha = 0.22f))
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) { Text("Open", color = accent, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
        }
        // a big live clock for anything that counts, a bar for anything with progress
        val wall = capsuleTicking()
        val clock: String? = when (e) {
            is IslandEvent.Timer -> capsuleClock(e.endTimeMs - wall)
            is IslandEvent.Stopwatch -> capsuleClock(wall - e.startTimeMs)
            is IslandEvent.Call -> if (e.callType.contains("incoming", true)) null else capsuleClock(wall - e.callStartTimeMs)
            is IslandEvent.AudioRecording -> capsuleClock(wall - e.startTimeMs - e.pausedDurationMs)
            else -> null
        }
        val progress: Float? = when (e) {
            is IslandEvent.PromotedOngoing -> e.progress.takeIf { it >= 0f && !e.isIndeterminate }
            is IslandEvent.Charging -> e.level / 100f
            else -> null
        }
        if (clock != null) {
            Text(clock, color = accent, fontSize = 40.sp, fontWeight = FontWeight.Bold,
                style = TextStyle(fontFeatureSettings = "tnum"), modifier = Modifier.padding(top = 12.dp))
        } else if (progress != null) {
            val p by animateFloatAsState(progress.coerceIn(0f, 1f), label = "capP")
            Box(Modifier.padding(top = 18.dp).fillMaxWidth().height(8.dp)
                .clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.16f))) {
                Box(Modifier.fillMaxWidth(p).height(8.dp).clip(RoundedCornerShape(50)).background(accent))
            }
            Text("${(progress * 100).toInt()}%", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp,
                modifier = Modifier.padding(top = 6.dp))
        }
        Text("Tap to open", color = Color.White.copy(alpha = 0.4f), fontSize = 11.sp,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp))
    }
}

/** The app behind the card; timers and alarms open the clock, charging opens Battery. */
private fun openCard(context: android.content.Context, e: IslandEvent) {
    val action = when (e) {
        is IslandEvent.Timer, is IslandEvent.Stopwatch -> android.provider.AlarmClock.ACTION_SHOW_TIMERS
        is IslandEvent.Alarm -> android.provider.AlarmClock.ACTION_SHOW_ALARMS
        is IslandEvent.Charging -> android.content.Intent.ACTION_POWER_USAGE_SUMMARY
        else -> null
    }
    if (action == null) { open(context, e); return }
    runCatching {
        context.startActivityAsUser(
            android.content.Intent(action).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
            android.os.UserHandle.CURRENT,
        )
    }
}

@Composable
private fun capsuleTicking(): Long {
    var t by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { t = System.currentTimeMillis(); delay(500) } }
    return t
}

private fun capsuleClock(ms: Long): String {
    val s = (ms.coerceAtLeast(0L) / 1000)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}
