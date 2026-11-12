/*
 * Copyright (C) 2026 bitDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.internal.util;

import android.app.Activity;
import android.content.res.TypedArray;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;

import java.util.Set;

/**
 * bitDroid: during first-time setup, every page of the setup flow (Google setup, Wi-Fi,
 * accounts, Gemini, fingerprint...) gets the Glow gradient as its window background. The
 * setup wizard's partner config makes the page layouts transparent, so the gradient shows
 * through. Once setup is done this does nothing.
 */
public final class BitSetupGlow {
    private static final Set<String> PACKAGES = Set.of(
            "com.google.android.setupwizard",
            "org.lineageos.setupwizard",
            "com.android.settings",
            "com.google.android.gms",
            "com.google.android.apps.restore",
            "com.google.android.googlequicksearchbox",
            "com.google.android.apps.bard",
            "com.android.managedprovisioning");

    private static volatile boolean sSetupDone;

    private BitSetupGlow() {}

    public static void maybeApply(Activity activity) {
        try {
            if (sSetupDone) return;
            if (!PACKAGES.contains(activity.getPackageName())) return;
            boolean done = Settings.Secure.getInt(activity.getContentResolver(),
                    Settings.Secure.USER_SETUP_COMPLETE, 0) != 0;
            if (done) {
                sSetupDone = true;
                return;
            }
            Window w = activity.getWindow();
            if (w == null || w.isFloating()) return;
            TypedArray a = activity.obtainStyledAttributes(
                    new int[] { android.R.attr.windowIsTranslucent });
            boolean translucent = a.getBoolean(0, false);
            a.recycle();
            if (translucent) return;
            w.setBackgroundDrawable(glow(activity.getResources().getDisplayMetrics()));
            clearBars(w);
            // pages keep adding views (fragments, footers), so keep clearing black backgrounds
            final View decor = w.getDecorView();
            decor.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
                clearBars(w);
                clearBlack(decor);
            });
        } catch (Throwable t) {
            // never break an app over a background
        }
    }

    /** No black strips behind the status bar and the navigation bar. */
    @SuppressWarnings("deprecation")
    private static void clearBars(Window w) {
        try {
            // let the window (and so the Glow) reach behind the status bar, the navigation bar
            // and the camera cutout; the page content still stays inside the bars
            WindowManager.LayoutParams lp = w.getAttributes();
            boolean changed = false;
            if ((lp.flags & WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS) == 0) {
                w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            }
            if ((lp.flags & (WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS
                    | WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)) != 0) {
                w.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS
                        | WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
            }
            if (lp.layoutInDisplayCutoutMode
                    == WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT) {
                lp.layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                changed = true;
            }
            if (changed) w.setAttributes(lp);
            if (w.getStatusBarColor() != 0) w.setStatusBarColor(0);
            if (w.getNavigationBarColor() != 0) w.setNavigationBarColor(0);
            w.setNavigationBarDividerColor(0);
            w.setStatusBarContrastEnforced(false);
            w.setNavigationBarContrastEnforced(false);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Any view painted solid black (or nearly) is a strip hiding the gradient: the status bar
     * background, the footer bar, the page background. Make those see-through.
     */
    private static void clearBlack(View v) {
        Drawable bg = v.getBackground();
        if (bg instanceof ColorDrawable && isBlack(((ColorDrawable) bg).getColor())) {
            v.setBackground(null);
        }
        // setupcompat draws the status bar strip itself instead of as a background
        if (v.getClass().getName().endsWith("StatusBarBackgroundLayout")) {
            try {
                v.getClass().getMethod("setStatusBarBackground", Drawable.class).invoke(v, (Object) null);
            } catch (Throwable ignored) {
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) clearBlack(g.getChildAt(i));
        }
    }

    private static boolean isBlack(int c) {
        if (Color.alpha(c) < 0xF0) return false;
        return Color.red(c) < 0x24 && Color.green(c) < 0x24 && Color.blue(c) < 0x24;
    }

    private static Drawable glow(DisplayMetrics dm) {
        float r = Math.max(dm.widthPixels, dm.heightPixels);
        Drawable[] layers = {
            new ColorDrawable(0xFF0B0A10),
            blob(0xD95B3FC8, 0.18f, 0.12f, r * 0.62f),
            blob(0xE60F5C63, 0.88f, 0.78f, r * 0.58f),
            blob(0xB35A2346, 0.62f, 0.45f, r * 0.42f),
        };
        return new LayerDrawable(layers);
    }

    private static Drawable blob(int color, float cx, float cy, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        g.setColors(new int[] { color, color & 0x00FFFFFF });
        g.setGradientCenter(cx, cy);
        g.setGradientRadius(radius);
        return g;
    }
}
