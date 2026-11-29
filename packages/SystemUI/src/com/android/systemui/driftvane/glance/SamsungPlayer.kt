package com.android.systemui.driftvane.glance

import android.os.Build
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.SpeakerGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.sin

/*
 * The Samsung One UI island look, shared by The Capsule Island app and bitDroid (same code in
 * both). A wide dark card over the song's blurred art: output device on top, "title • artist"
 * centered, a wave progress bar with a ringed dot, and round see-through buttons
 * (like, previous, play/pause, next, lyrics/queue).
 */

/** Width of the dropped-out card: almost the whole screen, like Samsung's. */
@Composable
fun samsungCardWidth(): Dp = (LocalConfiguration.current.screenWidthDp - 24).coerceIn(280, 420).dp

/** Samsung card container: rounded dark card, the art blurred behind (or the item's color). */
@Composable
fun SamsungCard(art: ImageBitmap?, accent: Color, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(30.dp)
    Box(modifier.width(samsungCardWidth()).clip(shape).background(Color(0xFF141218))) {
        if (art != null) {
            Image(
                art, null,
                Modifier.matchParentSize().then(if (Build.VERSION.SDK_INT >= 31) Modifier.blur(26.dp) else Modifier),
                contentScale = ContentScale.Crop, alpha = 0.9f,
            )
        } else {
            Box(Modifier.matchParentSize().background(
                Brush.radialGradient(listOf(accent.copy(alpha = 0.45f), Color.Transparent),
                    center = Offset(160f, 40f), radius = 700f)))
        }
        // darken, a bit more at the bottom where the buttons are
        Box(Modifier.matchParentSize().background(
            Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Black.copy(alpha = 0.62f)))))
        Box(Modifier.padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 16.dp)) { content() }
    }
}

@Composable
fun SamsungPlayer(
    art: ImageBitmap?,
    title: String,
    artist: String,
    playing: Boolean,
    positionMs: Long,
    durationMs: Long,
    accent: Color,
    deviceName: String,
    liked: Boolean,
    likeSupported: Boolean = true,
    onSeek: (Long) -> Unit,
    onPrev: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onLike: () -> Unit,
    onOutput: () -> Unit,
    onOpen: () -> Unit,
    onTouch: () -> Unit = {},
) {
    SamsungCard(art, accent) {
        Column {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(deviceName, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Box(
                    Modifier.size(30.dp).clip(CircleShape).clickable { onTouch(); onOutput() },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.SpeakerGroup, "Output", tint = Color.White, modifier = Modifier.size(20.dp)) }
            }
            Text(
                if (artist.isBlank()) title else "$title  •  $artist",
                color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp).clickable { onOpen() },
            )
            SamsungWaveSeek(positionMs, durationMs, playing, accent, onSeek, onTouch)
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SamsungLike(liked, likeSupported, accent) { onTouch(); onLike() }
                SamsungRound(Icons.Filled.SkipPrevious, true) { onTouch(); onPrev() }
                SamsungRound(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, true) { onTouch(); onToggle() }
                SamsungRound(Icons.Filled.SkipNext, true) { onTouch(); onNext() }
                SamsungRound(Icons.AutoMirrored.Filled.QueueMusic, false) { onTouch(); onOpen() }
            }
        }
    }
}

/**
 * Spotify-style like: a plus in a ring; once liked it fills with the song's color and turns into
 * a check. Dimmed when the playing app doesn't let other apps like songs.
 */
@Composable
fun SamsungLike(liked: Boolean, supported: Boolean, accent: Color, onClick: () -> Unit) {
    val fill by animateFloatAsState(if (liked) 1f else 0f, tween(220), label = "like")
    Box(
        Modifier.size(52.dp).clip(CircleShape).clickable(enabled = supported, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(28.dp).clip(CircleShape)
                .background(accent.copy(alpha = fill))
                .then(if (liked) Modifier else Modifier.border(2.dp, Color.White.copy(alpha = if (supported) 1f else 0.35f), CircleShape)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (liked) Icons.Filled.Check else Icons.Filled.Add, if (liked) "Liked" else "Like",
                tint = if (liked) Color.Black else Color.White.copy(alpha = if (supported) 1f else 0.35f),
                modifier = Modifier.size(18.dp))
        }
    }
}

/** Round button: see-through circle (prev/play/next), or just the icon (like/lyrics). */
@Composable
fun SamsungRound(icon: ImageVector, filled: Boolean, tint: Color = Color.White, onClick: () -> Unit) {
    Box(
        Modifier.size(52.dp).clip(CircleShape)
            .then(if (filled) Modifier.background(Color.White.copy(alpha = 0.14f)) else Modifier)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = tint, modifier = Modifier.size(if (filled) 24.dp else 26.dp)) }
}

/**
 * Samsung's progress bar: the played part is a glowing wave hump in the song's color that
 * ends in a white-ringed dot; the rest is a thin light line. Drag or tap to seek.
 */
@Composable
fun SamsungWaveSeek(
    positionMs: Long, durationMs: Long, playing: Boolean, accent: Color,
    onSeek: (Long) -> Unit, onTouch: () -> Unit,
) {
    val canSeek = durationMs > 0
    var dragging by remember { mutableStateOf(false) }
    var dragFrac by remember { mutableFloatStateOf(0f) }
    val live = if (canSeek) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val frac by animateFloatAsState(if (dragging) dragFrac else live, tween(if (dragging) 0 else 300), label = "seek")
    val tr = rememberInfiniteTransition(label = "hump")
    val breathe by tr.animateFloat(0.82f, 1f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b")
    val amp by animateFloatAsState(if (playing) 1f else 0.45f, tween(400), label = "amp")
    Column(Modifier.padding(top = 10.dp)) {
        Canvas(
            Modifier.fillMaxWidth().height(30.dp)
                .pointerInput(canSeek) {
                    if (!canSeek) return@pointerInput
                    detectTapGestures { o -> onTouch(); onSeek(((o.x / size.width).coerceIn(0f, 1f) * durationMs).toLong()) }
                }
                .pointerInput(canSeek) {
                    if (!canSeek) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { o -> dragging = true; dragFrac = (o.x / size.width).coerceIn(0f, 1f); onTouch() },
                        onDragEnd = { onSeek((dragFrac * durationMs).toLong()); dragging = false },
                        onDragCancel = { dragging = false },
                    ) { ch, dx -> ch.consume(); dragFrac = (dragFrac + dx / size.width).coerceIn(0f, 1f) }
                },
        ) {
            val cy = size.height * 0.62f
            val thumbR = 9.dp.toPx()
            val x = (size.width * frac).coerceIn(thumbR, size.width - thumbR)
            val line = 3.dp.toPx()
            // rest of the song
            drawLine(Color.White.copy(alpha = 0.35f), Offset(x + thumbR + 4.dp.toPx(), cy), Offset(size.width, cy),
                line, StrokeCap.Round)
            // played: a hump rising toward the dot
            val hump = Path().apply {
                moveTo(0f, cy)
                val steps = 40
                val peak = 11.dp.toPx() * amp * (if (playing) breathe else 1f)
                for (i in 0..steps) {
                    val t = i / steps.toFloat()
                    val px = x * t
                    // skewed bell: low at the start, highest about 70% of the way, back down at the dot
                    val s = sin(PI * t.toDouble().let { if (it < 0.7) it / 0.7 * 0.5 else 0.5 + (it - 0.7) / 0.3 * 0.5 }).toFloat()
                    lineTo(px, cy - peak * s * s)
                }
                lineTo(x, cy)
                close()
            }
            drawPath(hump, Brush.horizontalGradient(listOf(accent.copy(alpha = 0.15f), accent.copy(alpha = 0.85f)), 0f, x))
            drawLine(accent, Offset(0f, cy), Offset(x, cy), line, StrokeCap.Round)
            // the dot: white ring, color inside
            drawCircle(Color.White, thumbR, Offset(x, cy))
            drawCircle(accent, thumbR - 2.5.dp.toPx(), Offset(x, cy))
        }
        Row(Modifier.fillMaxWidth()) {
            val shown = if (dragging) (dragFrac * durationMs).toLong() else positionMs
            Text(samsungTime(shown), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp,
                style = TextStyle(fontFeatureSettings = "tnum"), modifier = Modifier.weight(1f))
            if (canSeek) Text(samsungTime(durationMs), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp,
                style = TextStyle(fontFeatureSettings = "tnum"))
        }
    }
}

/** Samsung shows 00:32 / 02:58 (two-digit minutes). */
fun samsungTime(ms: Long): String {
    val s = (ms.coerceAtLeast(0L) / 1000)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}

/** Where the sound is going: a connected Bluetooth/USB/wired device's name, or the phone speaker. */
fun outputDeviceName(ctx: android.content.Context): String = runCatching {
    val am = ctx.getSystemService(android.media.AudioManager::class.java)
    val outs = am.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)
    val pref = listOf(
        android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, android.media.AudioDeviceInfo.TYPE_BLE_HEADSET,
        android.media.AudioDeviceInfo.TYPE_USB_HEADSET, android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET,
    )
    pref.firstNotNullOfOrNull { t -> outs.firstOrNull { it.type == t } }?.productName?.toString()
        ?.takeIf { it.isNotBlank() } ?: "Phone speaker"
}.getOrDefault("Phone speaker")

/** Opens Android's output switcher (where the music plays), or Bluetooth settings on older Android. */
fun openOutputSwitcher(ctx: android.content.Context) {
    runCatching {
        if (Build.VERSION.SDK_INT >= 34) {
            android.media.MediaRouter2.getInstance(ctx).showSystemOutputSwitcher()
        } else {
            ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

/*
 * Liking a song from outside the music app. Apps put their like button in the media session as a
 * custom action (Spotify "Add to Liked Songs", YouTube Music thumbs up, ...) or support a heart /
 * thumbs rating. We read whichever the app has: its state comes back from the app, so it stays in
 * sync with what you liked inside the app.
 */
private fun likeAction(c: android.media.session.MediaController?): android.media.session.PlaybackState.CustomAction? {
    val acts = c?.playbackState?.customActions ?: return null
    return acts.firstOrNull { a ->
        val k = (a.action + " " + a.name).lowercase()
        !k.contains("dislike") && !k.contains("thumb_down") && !k.contains("thumbs down") && !k.contains("thumbs_down") &&
            listOf("like", "heart", "favorite", "favourite", "love", "collection", "library", "save", "thumb_up",
                "thumbs up", "thumbs_up", "thumbup").any { k.contains(it) }
    }
}

private fun actionMeansLiked(a: android.media.session.PlaybackState.CustomAction): Boolean {
    val k = (a.action + " " + a.name).lowercase()
    return when {
        k.contains("add") || k.contains("save to") -> false
        listOf("remove", "unlike", "un-like", "unfavorite", "unfavourite", "unsave", "liked", "saved",
            "in library", "in your library", "undo", "_on", "selected", "checked").any { k.contains(it) } -> true
        else -> false
    }
}

/** (can we like songs in this app, is this song liked) */
fun likeState(c: android.media.session.MediaController?): Pair<Boolean, Boolean> {
    c ?: return false to false
    likeAction(c)?.let { return true to actionMeansLiked(it) }
    val type = c.ratingType
    if (type == android.media.Rating.RATING_HEART || type == android.media.Rating.RATING_THUMB_UP_DOWN) {
        val r = c.metadata?.getRating(android.media.MediaMetadata.METADATA_KEY_USER_RATING)
        val liked = r != null && r.isRated && (if (type == android.media.Rating.RATING_HEART) r.hasHeart() else r.isThumbUp)
        return true to liked
    }
    return false to false
}

/** Like or unlike the playing song in its own app. */
fun toggleLike(c: android.media.session.MediaController?) {
    c ?: return
    val a = likeAction(c)
    if (a != null) { c.transportControls.sendCustomAction(a, null); return }
    val liked = likeState(c).second
    runCatching {
        when (c.ratingType) {
            android.media.Rating.RATING_HEART -> c.transportControls.setRating(android.media.Rating.newHeartRating(!liked))
            android.media.Rating.RATING_THUMB_UP_DOWN ->
                c.transportControls.setRating(if (liked) android.media.Rating.newUnratedRating(android.media.Rating.RATING_THUMB_UP_DOWN)
                    else android.media.Rating.newThumbRating(true))
        }
    }
}
