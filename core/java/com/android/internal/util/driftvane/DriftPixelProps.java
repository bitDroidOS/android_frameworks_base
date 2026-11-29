/*
 * Copyright (C) 2026 DriftVaneOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.internal.util.driftvane;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.lang.reflect.Field;
import java.util.Iterator;

/**
 * DriftVaneOS basic Play Integrity support.
 *
 * Presents a certified Pixel build fingerprint to the Google Play services
 * "unstable" process (which runs the integrity check) and the Play Store, so
 * the device reports MEETS_BASIC_INTEGRITY.
 *
 * This deliberately does NOT touch hardware key attestation (device / strong
 * integrity): that relies on leaked keyboxes which Google revokes quickly and
 * which can get the attestation chain blacklisted. Basic integrity does not
 * need it.
 *
 * Gated by Settings.System "driftvane_pif" (1 = on, the default). The build
 * profile can be overridden at runtime with Settings.System "driftvane_pif_json"
 * (a JSON object mapping Build / Build.VERSION field names to values); if that
 * is empty the built-in Pixel profile below is used, so the fingerprint can be
 * refreshed without a rebuild when Google rotates it.
 */
public final class DriftPixelProps {

    private static final String TAG = "DriftPixelProps";
    private static final boolean DEBUG = false;

    private static final String SETTING_ENABLED = "driftvane_pif";
    private static final String SETTING_JSON = "driftvane_pif_json";

    private static final String PACKAGE_GMS = "com.google.android.gms";
    private static final String PROCESS_GMS_UNSTABLE = "com.google.android.gms.unstable";
    private static final String PACKAGE_FINSKY = "com.android.vending";

    // Built-in certified Pixel profile, used when no override JSON is set.
    private static final String[][] DEFAULT_PROFILE = {
        { "BRAND", "google" },
        { "MANUFACTURER", "Google" },
        { "DEVICE", "caiman" },
        { "PRODUCT", "caiman" },
        { "MODEL", "Pixel 9 Pro" },
        { "ID", "AP3A.241005.015" },
        { "FINGERPRINT", "google/caiman/caiman:15/AP3A.241005.015/12367899:user/release-keys" },
        { "TYPE", "user" },
        { "TAGS", "release-keys" },
    };

    // bitDroid app spoofing (Enhancements › Spoofing), all Settings.System
    private static final String SETTING_PHOTOS = "bitdroid_spoof_photos"; // 1 = on (default)
    private static final String SETTING_SNAP = "bitdroid_spoof_snap";     // 0 = off (default)
    private static final String SETTING_APPS = "bitdroid_spoof_apps";     // comma list
    private static final String PACKAGE_PHOTOS = "com.google.android.apps.photos";
    private static final String PACKAGE_SNAP = "com.snapchat.android";

    // Pixel XL: the last phone with unlimited original-quality Photos backup
    private static final String[][] PIXEL_XL = {
        { "BRAND", "google" }, { "MANUFACTURER", "Google" },
        { "DEVICE", "marlin" }, { "PRODUCT", "marlin" }, { "MODEL", "Pixel XL" },
        { "FINGERPRINT", "google/marlin/marlin:10/QP1A.191005.007.A3/5972272:user/release-keys" },
    };

    // newest Pixel, for apps that only turn features on for it
    private static final String[][] PIXEL_NEWEST = {
        { "BRAND", "google" }, { "MANUFACTURER", "Google" },
        { "DEVICE", "mustang" }, { "PRODUCT", "mustang" }, { "MODEL", "Pixel 10 Pro XL" },
    };

    private DriftPixelProps() { }

    public static void setProps(Context context) {
        if (context == null) return;

        final String packageName = context.getPackageName();
        final String processName = Application.getProcessName();
        if (TextUtils.isEmpty(packageName) || TextUtils.isEmpty(processName)) return;

        if (PACKAGE_PHOTOS.equals(packageName)) {
            if (getInt(context, SETTING_PHOTOS, 1) == 1) apply(PIXEL_XL);
            return;
        }
        if (PACKAGE_SNAP.equals(packageName)) {
            // Snapchat: never touch its device info. Showing it a different phone than the one
            // it registered (or than Play Integrity reports) breaks sign-in.
            return;
        }
        if (inList(context, packageName)) {
            apply(PIXEL_NEWEST);
            return;
        }

        if (!isEnabled(context)) return;

        final boolean isGmsUnstable = PACKAGE_GMS.equals(packageName)
                && PROCESS_GMS_UNSTABLE.equals(processName);
        final boolean isFinsky = PACKAGE_FINSKY.equals(packageName);
        if (!isGmsUnstable && !isFinsky) return;

        applyProfile(context);
    }

    private static int getInt(Context context, String key, int def) {
        try {
            return Settings.System.getInt(context.getContentResolver(), key, def);
        } catch (Throwable t) {
            return def;
        }
    }

    private static boolean inList(Context context, String pkg) {
        try {
            final String list = Settings.System.getString(context.getContentResolver(), SETTING_APPS);
            if (TextUtils.isEmpty(list)) return false;
            for (String p : list.split(",")) {
                if (pkg.equals(p.trim())) return true;
            }
        } catch (Throwable ignored) { }
        return false;
    }

    private static void apply(String[][] profile) {
        for (String[] kv : profile) setField(kv[0], kv[1]);
    }

    private static boolean isEnabled(Context context) {
        try {
            return Settings.System.getInt(
                    context.getContentResolver(), SETTING_ENABLED, 1) == 1;
        } catch (Throwable t) {
            return true;
        }
    }

    private static void applyProfile(Context context) {
        String json = null;
        try {
            json = Settings.System.getString(context.getContentResolver(), SETTING_JSON);
        } catch (Throwable ignored) { }

        if (!TextUtils.isEmpty(json)) {
            try {
                final JSONObject obj = new JSONObject(json);
                final Iterator<String> keys = obj.keys();
                while (keys.hasNext()) {
                    final String key = keys.next();
                    setField(key, obj.optString(key));
                }
                dlog("applied override profile");
                return;
            } catch (JSONException e) {
                Log.e(TAG, "bad driftvane_pif_json, falling back to the default profile", e);
            }
        }

        for (String[] kv : DEFAULT_PROFILE) {
            setField(kv[0], kv[1]);
        }
        dlog("applied default profile");
    }

    private static void setField(String key, String value) {
        if (TextUtils.isEmpty(key) || value == null) return;
        try {
            Field field;
            try {
                field = Build.class.getDeclaredField(key);
            } catch (NoSuchFieldException e) {
                field = Build.VERSION.class.getDeclaredField(key);
            }
            field.setAccessible(true);
            final Class<?> type = field.getType();
            if (type == int.class) {
                field.set(null, Integer.parseInt(value));
            } else if (type == long.class) {
                field.set(null, Long.parseLong(value));
            } else {
                field.set(null, value);
            }
            dlog("set " + key);
        } catch (Exception e) {
            dlog("could not set " + key + ": " + e.getMessage());
        }
    }

    private static void dlog(String msg) {
        if (DEBUG) Log.d(TAG, msg);
    }
}
