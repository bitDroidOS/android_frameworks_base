/*
 * Copyright (C) 2026 bitDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.driftvane

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Emergency
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * bitDroid: the power menu as big Material You tiles. Power off, restart, recovery, bootloader,
 * screenshot and emergency. Tap outside or press power again to close.
 * (Settings: bitdroid_power_menu, default on; off = the stock menu.)
 */
object BitPowerMenu {
    private const val KEY = "bitdroid_power_menu"
    private val main = Handler(Looper.getMainLooper())
    private var overlay: BitOverlay? = null
    private val closing = mutableStateOf(false)

    /** What the tiles do; wired to the stock power menu's own actions. */
    interface Callbacks {
        fun powerOff()
        fun restart()
        fun restartTo(reason: String)
        fun screenshot()
        fun emergency()
        fun hasEmergency(): Boolean
        fun onHidden()
    }

    @JvmStatic
    fun isEnabled(context: Context): Boolean =
        try {
            Settings.Secure.getInt(context.contentResolver, KEY, 1) == 1
        } catch (e: Exception) {
            true
        }

    @JvmStatic
    fun isShowing(): Boolean = overlay?.isShowing == true

    @JvmStatic
    fun show(context: Context, cb: Callbacks) {
        main.post {
            if (overlay?.isShowing == true) return@post
            closing.value = false
            val o = BitOverlay(context, WindowManager.LayoutParams.TYPE_VOLUME_OVERLAY, true, "bitDroid power menu")
            overlay = o
            if (!o.show { Menu(cb) }) {
                overlay = null
                cb.onHidden()
            } else {
                hiddenCb = cb
            }
        }
    }

    private var hiddenCb: Callbacks? = null

    /** Animate out, then remove. [then] runs once it's gone (e.g. take the screenshot). */
    @JvmStatic
    @JvmOverloads
    fun dismiss(then: (() -> Unit)? = null) {
        main.post {
            val o = overlay ?: return@post
            if (closing.value) return@post
            closing.value = true
            main.postDelayed({
                o.remove()
                if (overlay === o) overlay = null
                hiddenCb?.onHidden()
                hiddenCb = null
                then?.invoke()
            }, 260)
        }
    }

    @Composable
    private fun Menu(cb: Callbacks) {
        val context = LocalContext.current
        val isClosing by closing
        val primary = sysColor(context, android.R.color.system_accent1_200, 0xFFD0BCFF)
        val onPrimary = sysColor(context, android.R.color.system_accent1_800, 0xFF381E72)
        val secondary = sysColor(context, android.R.color.system_accent2_700, 0xFF4A4458)
        val onSecondary = sysColor(context, android.R.color.system_accent2_100, 0xFFE8DEF8)
        val tertiary = sysColor(context, android.R.color.system_accent3_700, 0xFF633B48)
        val onTertiary = sysColor(context, android.R.color.system_accent3_100, 0xFFFFD8E4)
        val enter = remember { Animatable(0f) }
        LaunchedEffect(isClosing) {
            if (isClosing) enter.animateTo(0f, tween(220)) else enter.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 380f))
        }
        val e = enter.value
        Box(
            Modifier.fillMaxSize()
                .background(Color.Black.copy(alpha = 0.6f * e.coerceIn(0f, 1f)))
                .pointerInput(Unit) { detectTapGestures { dismiss() } },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                Modifier.widthIn(max = 460.dp).fillMaxWidth().navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 24.dp)
                    // taps on the tiles area don't close the menu
                    .pointerInput(Unit) { detectTapGestures { } },
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PowerTile("Power off", Icons.Filled.PowerSettingsNew, primary, onPrimary, 0, e, Modifier.weight(1f).height(130.dp)) {
                        dismiss { cb.powerOff() }
                    }
                    PowerTile("Restart", Icons.Filled.RestartAlt, secondary, onSecondary, 1, e, Modifier.weight(1f).height(130.dp)) {
                        dismiss { cb.restart() }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PowerTile("Recovery", Icons.Filled.SettingsBackupRestore, secondary, onSecondary, 2, e, Modifier.weight(1f).height(92.dp)) {
                        dismiss { cb.restartTo(android.os.PowerManager.REBOOT_RECOVERY) }
                    }
                    PowerTile("Bootloader", Icons.Filled.Build, secondary, onSecondary, 3, e, Modifier.weight(1f).height(92.dp)) {
                        dismiss { cb.restartTo(android.os.PowerManager.REBOOT_BOOTLOADER) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PowerTile("Screenshot", Icons.Filled.PhotoCamera, tertiary, onTertiary, 4, e, Modifier.weight(1f).height(72.dp), wide = true) {
                        dismiss { main.postDelayed({ cb.screenshot() }, 150) }
                    }
                    if (cb.hasEmergency()) {
                        PowerTile("Emergency", Icons.Filled.Emergency, Color(0xFF8C1D18), Color(0xFFFFDAD6), 5, e, Modifier.weight(1f).height(72.dp), wide = true) {
                            dismiss { cb.emergency() }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun PowerTile(
        label: String,
        icon: ImageVector,
        bg: Color,
        fg: Color,
        index: Int,
        enter: Float,
        modifier: Modifier,
        wide: Boolean = false,
        onClick: () -> Unit,
    ) {
        val src = remember { MutableInteractionSource() }
        val pressed by src.collectIsPressedAsState()
        val haptic = LocalHapticFeedback.current
        val sx by animateFloatAsState(if (pressed) 0.95f else 1f, spring(dampingRatio = 0.42f, stiffness = 600f), label = "px")
        val sy by animateFloatAsState(if (pressed) 0.9f else 1f, spring(dampingRatio = 0.42f, stiffness = 600f), label = "py")
        // each tile lands a beat after the one before it
        val local = ((enter - index * 0.06f) / 0.7f).coerceIn(0f, 1.2f)
        Box(
            modifier
                .graphicsLayer {
                    alpha = local.coerceIn(0f, 1f)
                    val s = (0.7f + 0.3f * local)
                    scaleX = s * sx
                    scaleY = s * sy
                    translationY = (1f - local.coerceIn(0f, 1f)) * 80f
                }
                .clip(RoundedCornerShape(28.dp))
                .background(bg)
                .clickable(src, indication = null) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onClick()
                }
                .padding(18.dp),
        ) {
            if (wide) {
                Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = fg, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.size(12.dp))
                    Text(label, color = fg, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                Icon(icon, null, tint = fg, modifier = Modifier.align(Alignment.TopStart).size(30.dp))
                Text(label, color = fg, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.BottomStart))
            }
        }
    }
}
