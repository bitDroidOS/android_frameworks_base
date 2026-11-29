package com.android.systemui.driftvane

import android.app.AppOpsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.provider.Settings
import android.util.Log

/**
 * bitDroid: in-app updates are on for every bitDroid app. Each one updates itself from its
 * GitHub releases, which Android only allows once "Install unknown apps" is on for that app. On
 * first boot (and when a new bitDroid version adds apps) we turn it on for the bitDroid system
 * apps that ask for it. An app the user later switches off stays off.
 */
object BitAppUpdates {
    private const val TAG = "BitAppUpdates"
    private const val DONE = "bitdroid_app_updates_granted"

    @JvmStatic
    fun grant(context: Context) {
        Thread {
            runCatching {
                val cr = context.contentResolver
                val done = (Settings.Secure.getString(cr, DONE) ?: "").split(',').filter { it.isNotBlank() }.toSet()
                val pm = context.packageManager
                val ops = context.getSystemService(AppOpsManager::class.java) ?: return@runCatching
                val granted = mutableSetOf<String>()
                for (pkg in pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))) {
                    val ai = pkg.applicationInfo ?: continue
                    val name = pkg.packageName
                    if (ai.flags and ApplicationInfo.FLAG_SYSTEM == 0) continue
                    if (!isBitDroidApp(name)) continue
                    if (pkg.requestedPermissions?.contains("android.permission.REQUEST_INSTALL_PACKAGES") != true) continue
                    granted += name
                    if (name in done) continue
                    runCatching {
                        ops.setMode(AppOpsManager.OPSTR_REQUEST_INSTALL_PACKAGES, ai.uid, name, AppOpsManager.MODE_ALLOWED)
                        Log.i(TAG, "in-app updates allowed for $name")
                    }.onFailure { Log.w(TAG, "couldn't allow installs for $name", it) }
                }
                if (granted.isNotEmpty()) Settings.Secure.putString(cr, DONE, (done + granted).joinToString(","))
            }.onFailure { Log.w(TAG, "in-app updates", it) }
        }.start()
    }

    /** The apps that come with bitDroid (not Google's or Android's own). */
    private fun isBitDroidApp(pkg: String): Boolean =
        pkg.startsWith("com.bitdroid.") || pkg.startsWith("org.driftvane.") || pkg.startsWith("com.driftvane.") ||
            pkg.contains("alexlmp", ignoreCase = true) || pkg.startsWith("com.cashhwocky.") || pkg.startsWith("com.alexdesrosier.")
}
