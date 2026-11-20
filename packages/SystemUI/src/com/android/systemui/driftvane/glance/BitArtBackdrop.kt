/*
 * SPDX-FileCopyrightText: bitDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.driftvane.glance

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * bitDroid album art takeover: while music plays, the lock screen becomes the song's album art,
 * blurred, slowly drifting and zooming, with a soft dark wash so the clock stays readable.
 * Settings › bitDroid enhancements › Lock screen clock › Album art takeover
 * (Secure "bitdroid_art_takeover", on by default). Hidden on AOD and the bouncer.
 */
@Composable
fun BitArtBackdrop(repo: DriftGlanceRepository) {
    val context = LocalContext.current
    fun read() = runCatching {
        Settings.Secure.getInt(context.contentResolver, "bitdroid_art_takeover", 0) == 1
    }.getOrDefault(true)
    var on by remember { mutableStateOf(read()) }
    DisposableEffect(Unit) {
        val o = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { on = read() }
        }
        context.contentResolver.registerContentObserver(
            Settings.Secure.getUriFor("bitdroid_art_takeover"), false, o)
        onDispose { context.contentResolver.unregisterContentObserver(o) }
    }
    val media by repo.media.mediaEvent.collectAsStateWithLifecycle()
    val awake by repo.lockScreenAwake.collectAsStateWithLifecycle()
    val art = rememberArt(media?.albumArt)
    val show = on && awake && media?.isPlaying == true && art != null

    val tr = rememberInfiniteTransition(label = "art")
    val zoom by tr.animateFloat(1.04f, 1.10f, infiniteRepeatable(tween(18000, easing = LinearEasing), RepeatMode.Reverse), label = "zoom")
    val drift by tr.animateFloat(-14f, 14f, infiniteRepeatable(tween(23000, easing = LinearEasing), RepeatMode.Reverse), label = "drift")

    AnimatedVisibility(show, enter = fadeIn(tween(700)), exit = fadeOut(tween(500))) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            Crossfade(art, animationSpec = tween(900), label = "artx") { img ->
                if (img != null) Image(
                    img, null,
                    Modifier.fillMaxSize()
                        .graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = drift; translationY = -drift * 0.6f },
                    contentScale = ContentScale.Crop,
                    // sharp album art (no blur), smoothly scaled up
                    filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
                )
            }
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.25f), Color.Transparent, Color.Black.copy(alpha = 0.45f)))
                )
            )
        }
    }
}
