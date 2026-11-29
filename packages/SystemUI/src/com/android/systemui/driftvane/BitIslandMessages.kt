/*
 * Copyright (C) 2026 bitDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.driftvane

import android.app.Notification
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.StatusBarNotification
import android.view.Gravity
import android.view.WindowManager
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.android.systemui.driftvane.glance.rememberArt
import kotlinx.coroutines.delay

/**
 * bitDroid island notifications: anything that would pop up as a heads-up banner drops out of
 * the camera island instead, as a black card (app icon, who, what) with Reply or the app's first
 * button right there. Tap the card to open it. The banner itself is suppressed
 * (PeekBitIslandSuppressor), so nothing overlaps. Calls, alarms and full-screen alerts keep
 * their normal UI. Settings.System "bitdroid_island_msgs" (1 = on, default).
 */
object BitIslandMessages {
    private val main = Handler(Looper.getMainLooper())
    private var view: ComposeView? = null
    private var owner: Owner? = null
    private val seen = HashMap<String, Long>()

    private fun enabled(context: Context) =
        runCatching { Settings.System.getInt(context.contentResolver, "bitdroid_island_msgs", 1) == 1 }.getOrDefault(true)

    /**
     * Would this notification drop out of the island (and so skip its banner)? [importance] is
     * the channel importance from the ranking; only HIGH and up would have been a banner.
     */
    @JvmStatic
    fun wouldShow(context: Context, sbn: StatusBarNotification?, importance: Int): Boolean {
        sbn ?: return false
        val n = sbn.notification ?: return false
        if (importance < android.app.NotificationManager.IMPORTANCE_HIGH) return false
        if (n.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_GROUP_SUMMARY or
                Notification.FLAG_FOREGROUND_SERVICE) != 0) return false
        // calls, alarms and anything full-screen keep their own UI
        if (n.fullScreenIntent != null) return false
        if (n.category == Notification.CATEGORY_CALL || n.category == Notification.CATEGORY_ALARM ||
            n.category == Notification.CATEGORY_NAVIGATION || n.category == Notification.CATEGORY_STOPWATCH) return false
        val title = n.extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)
            ?: n.extras.getCharSequence(Notification.EXTRA_TITLE)
        val text = n.extras.getCharSequence(Notification.EXTRA_TEXT)
        if (title.isNullOrBlank() && text.isNullOrBlank() && !n.extras.containsKey(Notification.EXTRA_MESSAGES)) return false
        if (!enabled(context)) return false
        if (context.getSystemService(PowerManager::class.java)?.isInteractive != true) return false
        if (context.getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == true) return false
        return true
    }

    @JvmStatic
    fun onPosted(context: Context, sbn: StatusBarNotification?, rankingMap: android.service.notification.NotificationListenerService.RankingMap?) {
        sbn ?: return
        val n = sbn.notification ?: return
        val r = android.service.notification.NotificationListenerService.Ranking()
        val importance = if (rankingMap?.getRanking(sbn.key, r) == true) r.importance
            else android.app.NotificationManager.IMPORTANCE_DEFAULT
        if (!wouldShow(context, sbn, importance)) return
        // only something new, not a quiet re-post of the same one
        if (n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0 && seen.containsKey(sbn.key)) return
        val prev = seen.put(sbn.key, n.`when`)
        if (prev != null && prev >= n.`when` && n.extras.containsKey(Notification.EXTRA_MESSAGES)) return
        if (seen.size > 300) seen.clear()

        val who = n.extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
            ?: n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val msgs = n.extras.getParcelableArray(Notification.EXTRA_MESSAGES, android.os.Parcelable::class.java)
        val last = msgs?.lastOrNull() as? Bundle
        val text = last?.getCharSequence("text")?.toString()
            ?: n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val sender = (last?.getParcelable("sender_person", android.app.Person::class.java))?.name?.toString()
        val reply = n.actions?.firstOrNull { a -> a.remoteInputs?.any { it.allowFreeFormInput } == true }
        val other = n.actions?.firstOrNull { a -> a !== reply && a.remoteInputs.isNullOrEmpty() && a.actionIntent != null }
        val icon = runCatching { context.packageManager.getApplicationIcon(sbn.packageName) }.getOrNull()
        val title = if (sender != null && sender != who && who.isNotBlank()) "$sender · $who" else (sender ?: who)
        main.post { show(context, Msg(title.ifBlank { appName(context, sbn.packageName) }, text, icon, n.contentIntent, reply, other)) }
    }

    private fun appName(context: Context, pkg: String) = runCatching {
        context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    private class Msg(
        val who: String, val text: String, val icon: Drawable?,
        val open: android.app.PendingIntent?, val reply: Notification.Action?,
        val other: Notification.Action? = null,
    )

    private fun show(context: Context, m: Msg) {
        remove()
        val wm = context.getSystemService(WindowManager::class.java) ?: return
        val o = Owner().apply {
            handle(Lifecycle.Event.ON_CREATE); handle(Lifecycle.Event.ON_START); handle(Lifecycle.Event.ON_RESUME)
        }
        lateinit var lp: WindowManager.LayoutParams
        val v = ComposeView(context)
        v.setViewTreeLifecycleOwner(o)
        v.setViewTreeSavedStateRegistryOwner(o)
        v.setViewTreeOnBackPressedDispatcherOwner(o)
        v.setContent {
            Card(m,
                onOpen = {
                    runCatching {
                        val opts = android.app.ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
                            android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle()
                        m.open?.send(context, 0, null, null, null, null, opts)
                    }
                    remove()
                },
                onReplyMode = {
                    // the keyboard needs a focusable window
                    lp.flags = lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
                    lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
                    runCatching { wm.updateViewLayout(v, lp) }
                },
                onSend = { txt ->
                    val a = m.reply
                    if (a != null && txt.isNotBlank()) runCatching {
                        val i = Intent().addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                        val b = Bundle()
                        a.remoteInputs.filter { it.allowFreeFormInput }.forEach { b.putCharSequence(it.resultKey, txt) }
                        RemoteInput.addResultsToIntent(a.remoteInputs, i, b)
                        a.actionIntent.send(context, 0, i)
                    }
                    remove()
                },
                onDone = { remove() },
                onOther = {
                    runCatching { m.other?.actionIntent?.send(context, 0, Intent().addFlags(Intent.FLAG_RECEIVER_FOREGROUND)) }
                    remove()
                },
            )
        }
        lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_STATUS_BAR_SUB_PANEL,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP
            title = "bitDroidIslandMessage"
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            fitInsetsTypes = 0
        }
        runCatching { wm.addView(v, lp); view = v; owner = o }.onFailure { o.handle(Lifecycle.Event.ON_DESTROY) }
    }

    fun remove() {
        val v = view ?: return
        owner?.apply { handle(Lifecycle.Event.ON_PAUSE); handle(Lifecycle.Event.ON_STOP); handle(Lifecycle.Event.ON_DESTROY) }
        runCatching { v.context.getSystemService(WindowManager::class.java)?.removeViewImmediate(v) }
        view = null; owner = null
    }

    @Composable
    private fun Card(m: Msg, onOpen: () -> Unit, onReplyMode: () -> Unit, onSend: (String) -> Unit, onDone: () -> Unit, onOther: () -> Unit) {
        var replying by remember { mutableStateOf(false) }
        var txt by remember { mutableStateOf("") }
        val grow = remember { Animatable(0.4f) }
        LaunchedEffect(Unit) { grow.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 380f)) }
        LaunchedEffect(replying) { if (!replying) { delay(5500); onDone() } }
        val focus = remember { FocusRequester() }
        Box(Modifier.fillMaxWidth().padding(top = 10.dp), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(horizontal = 12.dp)
                    .graphicsLayer {
                        scaleX = grow.value; scaleY = grow.value
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
                        alpha = ((grow.value - 0.4f) / 0.6f).coerceIn(0f, 1f)
                    }
                    .clip(RoundedCornerShape(34.dp)).background(Color.Black)
                    .clickable { if (!replying) onOpen() }
                    .padding(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val img = rememberArt(m.icon)
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF1C1C22))) {
                        if (img != null) Image(img, null, Modifier.size(44.dp))
                    }
                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                        Text(m.who, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(m.text, color = Color.White.copy(alpha = 0.75f), fontSize = 15.sp,
                            maxLines = if (replying) 4 else 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (m.reply == null && m.other != null && !replying) {
                        Box(
                            Modifier.widthIn(max = 120.dp).clip(RoundedCornerShape(50)).background(Color(0xFF2A2A33))
                                .clickable { onOther() }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(m.other.title?.toString().orEmpty(), color = Color.White, fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (m.reply != null && !replying) {
                        Box(
                            Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF2A2A33))
                                .clickable { replying = true; onReplyMode() }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) { Text("Reply", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
                    }
                }
                if (replying) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f).clip(RoundedCornerShape(22.dp)).background(Color(0xFF1C1C22))
                            .padding(horizontal = 16.dp, vertical = 12.dp)) {
                            BasicTextField(
                                txt, { txt = it },
                                textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                                cursorBrush = SolidColor(Color.White),
                                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                            )
                            if (txt.isEmpty()) Text("Message", color = Color.White.copy(alpha = 0.4f), fontSize = 16.sp)
                        }
                        Spacer(Modifier.width(10.dp))
                        Box(Modifier.size(44.dp).clip(RoundedCornerShape(50)).background(Color.White)
                            .clickable { onSend(txt) }, contentAlignment = Alignment.Center) {
                            Text("↑", color = Color.Black, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                }
            }
        }
    }

    private class Owner : LifecycleOwner, SavedStateRegistryOwner, OnBackPressedDispatcherOwner {
        private val registry = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this)
        private val back = OnBackPressedDispatcher()
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry get() = saved.savedStateRegistry
        override val onBackPressedDispatcher: OnBackPressedDispatcher get() = back
        init { saved.performRestore(null) }
        fun handle(e: Lifecycle.Event) = registry.handleLifecycleEvent(e)
    }
}
