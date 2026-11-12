/*
 * Copyright (C) 2026 bitDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.driftvane

import android.content.Context
import android.content.res.Configuration

/**
 * bitDroid: Bloom notification cards. Conversations sit on the primary tone, everything else on
 * the secondary tone, both from the wallpaper. Dark tones in dark mode, light tones in light
 * mode, so the app's own text colors stay readable.
 */
object BitNotifColors {
    @JvmStatic
    fun card(context: Context, person: Boolean): Int {
        val night = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val id = when {
            person && night -> android.R.color.system_accent1_800
            night -> android.R.color.system_accent2_800
            person -> android.R.color.system_accent1_100
            else -> android.R.color.system_accent2_50
        }
        return runCatching { context.getColor(id) }.getOrDefault(if (night) 0xFF2B2930.toInt() else 0xFFF3EDF7.toInt())
    }
}
