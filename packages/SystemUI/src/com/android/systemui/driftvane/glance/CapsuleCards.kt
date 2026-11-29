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

/** Music: Samsung's One UI player (same code as The Capsule Island app). */
@Composable
internal fun CapsuleMediaCard(repo: DriftGlanceRepository, m: IslandEvent.Media, accent: Color, onTouch: () -> Unit) {
    val ctx = LocalContext.current
    val art = rememberArt(m.albumArt)
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var device by remember { mutableStateOf(m.outputDeviceName.ifBlank { outputDeviceName(ctx) }) }
    var like by remember(m.track) { mutableStateOf(likeState(repo.mediaController())) }
    LaunchedEffect(m.isPlaying, m.position) {
        while (true) {
            now = SystemClock.elapsedRealtime()
            device = m.outputDeviceName.ifBlank { outputDeviceName(ctx) }
            like = likeState(repo.mediaController())
            delay(500)
        }
    }
    val pos = (if (m.isPlaying && m.positionUpdateTime > 0L)
        m.position + ((now - m.positionUpdateTime) * m.playbackSpeed).toLong() else m.position)
        .coerceIn(0L, m.duration.coerceAtLeast(0L))
    SamsungPlayer(
        art = art, title = m.track, artist = m.artist, playing = m.isPlaying,
        positionMs = pos, durationMs = m.duration, accent = accent, deviceName = device,
        liked = like.second, likeSupported = like.first,
        onSeek = { repo.seekTo(it) },
        onPrev = { repo.skipPrev() },
        onToggle = { repo.togglePlayPause() },
        onNext = { repo.skipNext() },
        onLike = { like = like.first to !like.second; toggleLike(repo.mediaController()) },
        onOutput = { DriftGlanceBarPanel.dismiss(); openOutputSwitcher(ctx) },
        onOpen = { repo.openMusic(); DriftGlanceBarPanel.dismiss() },
        onTouch = onTouch,
    )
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
    SamsungCard(null, accent) { Column(
        Modifier.fillMaxWidth().clickable(remember { MutableInteractionSource() }, indication = null) {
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
    } }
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
internal fun capsuleTicking(): Long {
    var t by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { t = System.currentTimeMillis(); delay(500) } }
    return t
}

internal fun capsuleClock(ms: Long): String {
    val s = (ms.coerceAtLeast(0L) / 1000)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}
