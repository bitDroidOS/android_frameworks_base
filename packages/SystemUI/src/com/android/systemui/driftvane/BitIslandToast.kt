package com.android.systemui.driftvane

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * bitDroid 2: toasts ("Copied to clipboard", "Saved") drop out of the top of the screen as a small
 * black island pill with the app's icon, instead of floating near the bottom. Follows
 * Enhancements › Island › Notifications in the island (Settings.System "bitdroid_island_msgs").
 */
object BitIslandToast {
    @JvmStatic
    fun enabled(context: Context): Boolean =
        runCatching { Settings.System.getInt(context.contentResolver, "bitdroid_island_msgs", 1) == 1 }.getOrDefault(true)

    @JvmStatic
    fun view(context: Context, text: CharSequence, packageName: String?): View {
        val d = context.resources.displayMetrics.density
        fun dp(v: Float) = (v * d).toInt()
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(5f), dp(5f), dp(16f), dp(5f))
            minimumHeight = dp(38f)
            background = GradientDrawable().apply {
                setColor(0xFF000000.toInt())
                cornerRadius = 100f * d
            }
            elevation = 6f * d
        }
        val icon = runCatching { packageName?.let { context.packageManager.getApplicationIcon(it) } }.getOrNull()
        if (icon != null) {
            row.addView(ImageView(context).apply {
                setImageDrawable(icon)
                clipToOutline = true
                outlineProvider = object : android.view.ViewOutlineProvider() {
                    override fun getOutline(v: View, o: android.graphics.Outline) {
                        o.setRoundRect(0, 0, v.width, v.height, v.width * 0.34f)
                    }
                }
            }, LinearLayout.LayoutParams(dp(28f), dp(28f)).apply { marginEnd = dp(10f) })
        } else {
            row.setPadding(dp(16f), dp(5f), dp(16f), dp(5f))
        }
        row.addView(TextView(context).apply {
            this.text = text
            setTextColor(0xFFFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            maxWidth = dp(280f)
            typeface = android.graphics.Typeface.create("google-sans-text-medium", android.graphics.Typeface.NORMAL)
        })
        return row
    }

    @JvmStatic
    fun gravity(): Int = Gravity.TOP or Gravity.CENTER_HORIZONTAL

    /** Just under the status bar, so it looks like it fell out of the island. */
    @JvmStatic
    fun yOffset(context: Context): Int = (6 * context.resources.displayMetrics.density).toInt()
}
