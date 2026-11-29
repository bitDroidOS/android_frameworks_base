package com.android.systemui.driftvane.glance

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * bitDroid island look, from Enhancements › Island (Settings.Secure):
 *   bitdroid_island_w  width scale, %       (default 100)
 *   bitdroid_island_h  height scale, %      (default 100)
 *   bitdroid_island_x  horizontal offset, ×0.1 dp (default 0)
 *   bitdroid_island_y  vertical offset, ×0.1 dp   (default 0)
 *   bitdroid_island_popup  card background: 0 black, 1 blur, 2 Bloom (default 0)
 *   bitdroid_island_style  0 Bloom (split), 1 Capsule (default 1)
 *   bitdroid_island_outline  1 = app-color border on the Capsule island and its cards (default 1)
 */
data class IslandLook(val w: Float, val h: Float, val xDp: Float, val yDp: Float, val popup: Int, val style: Int = 1, val outline: Boolean = false)

object IslandPrefs {
    const val W = "bitdroid_island_w"
    const val H = "bitdroid_island_h"
    const val X = "bitdroid_island_x"
    const val Y = "bitdroid_island_y"
    const val POPUP = "bitdroid_island_popup"
    const val STYLE = "bitdroid_island_style"
    const val OUTLINE = "bitdroid_island_outline"

    fun read(ctx: Context): IslandLook {
        val cr = ctx.contentResolver
        fun i(k: String, def: Int) = runCatching { Settings.Secure.getInt(cr, k, def) }.getOrDefault(def)
        return IslandLook(
            w = i(W, 100).coerceIn(50, 160) / 100f,
            h = i(H, 100).coerceIn(80, 140) / 100f,
            xDp = i(X, 0).coerceIn(-400, 400) / 10f,
            yDp = i(Y, 0).coerceIn(-300, 300) / 10f,
            popup = i(POPUP, 0).coerceIn(0, 2),
            style = i(STYLE, 1).coerceIn(0, 1),
            outline = i(OUTLINE, 1) == 1,
        )
    }
}

/** The island look, updating live while you move the sliders in Settings. */
@Composable
fun rememberIslandLook(): IslandLook {
    val ctx = LocalContext.current
    var look by remember { mutableStateOf(IslandPrefs.read(ctx)) }
    DisposableEffect(ctx) {
        val obs = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) { look = IslandPrefs.read(ctx) }
        }
        listOf(IslandPrefs.W, IslandPrefs.H, IslandPrefs.X, IslandPrefs.Y, IslandPrefs.POPUP, IslandPrefs.STYLE, IslandPrefs.OUTLINE).forEach {
            ctx.contentResolver.registerContentObserver(Settings.Secure.getUriFor(it), false, obs)
        }
        onDispose { ctx.contentResolver.unregisterContentObserver(obs) }
    }
    return look
}
