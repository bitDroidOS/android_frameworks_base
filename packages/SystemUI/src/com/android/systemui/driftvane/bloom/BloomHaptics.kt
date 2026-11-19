/*
 * SPDX-FileCopyrightText: bitDroid
 * SPDX-License-Identifier: Apache-2.0
 */

@file:JvmName("BloomHaptics")

package com.android.systemui.driftvane.bloom

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings

/*
 * bitDroid Bloom haptics: a small vibration language, on by default
 * (Settings › bitDroid enhancements › Bloom haptics, System "bitdroid_bloom_haptics").
 *   unlock        a soft double tap rising into a little bloom
 *   plug in       a gentle rise
 *   100% charged  a heartbeat (two thumps)
 *   press / pop   a low tick when you press a tile or button, a pop when you let go
 */

private var started = false
private var lastLevel = -1
private var wasPlugged: Boolean? = null

private fun on(c: Context) = runCatching {
    Settings.System.getInt(c.contentResolver, "bitdroid_bloom_haptics", 1) == 1
}.getOrDefault(true)

private fun play(c: Context, build: (VibrationEffect.Composition) -> Unit, fallback: Int) {
    if (!on(c)) return
    val v = c.getSystemService(Vibrator::class.java) ?: return
    if (!v.hasVibrator()) return
    val prims = intArrayOf(VibrationEffect.Composition.PRIMITIVE_TICK, VibrationEffect.Composition.PRIMITIVE_CLICK,
        VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
        VibrationEffect.Composition.PRIMITIVE_THUD)
    val effect = if (v.areAllPrimitivesSupported(*prims)) {
        VibrationEffect.startComposition().also(build).compose()
    } else VibrationEffect.createPredefined(fallback)
    runCatching {
        v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
    }
}

fun bloomUnlockHaptic(c: Context) = play(c, {
    it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.5f)
        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.7f, 60)
        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.45f, 40)
}, VibrationEffect.EFFECT_DOUBLE_CLICK)

fun bloomPressHaptic(c: Context) = play(c, {
    it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.8f)
}, VibrationEffect.EFFECT_TICK)

fun bloomPopHaptic(c: Context) = play(c, {
    it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.55f)
}, VibrationEffect.EFFECT_CLICK)

private fun plugHaptic(c: Context) = play(c, {
    it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.5f)
}, VibrationEffect.EFFECT_HEAVY_CLICK)

private fun heartbeatHaptic(c: Context) = play(c, {
    it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.8f)
        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.5f, 140)
}, VibrationEffect.EFFECT_DOUBLE_CLICK)

/** Starts the unlock / charging haptics once (called early by the status bar). */
fun startBloomHaptics(context: Context) {
    if (started) return
    started = true
    val c = context.applicationContext ?: context
    val r = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_USER_PRESENT -> bloomUnlockHaptic(c)
                Intent.ACTION_BATTERY_CHANGED -> {
                    val s = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                    val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / s
                    val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
                    val was = wasPlugged
                    if (was == false && plugged) plugHaptic(c)
                    if (plugged && lastLevel in 0..99 && level >= 100) heartbeatHaptic(c)
                    wasPlugged = plugged
                    lastLevel = level
                }
            }
        }
    }
    val f = IntentFilter(Intent.ACTION_USER_PRESENT).apply { addAction(Intent.ACTION_BATTERY_CHANGED) }
    runCatching { c.registerReceiver(r, f, Context.RECEIVER_EXPORTED) }
}
