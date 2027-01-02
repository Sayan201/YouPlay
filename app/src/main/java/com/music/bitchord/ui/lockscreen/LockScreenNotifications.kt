/*
 * Copyright (C) 2026-2027 YouPlay contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.music.bitchord.ui.lockscreen

import android.app.Notification
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

/** Lightweight summary of an active notification shown on the lock screen player. */
internal data class LockScreenNotifItem(
    val key: String,
    val packageName: String = "",
    val appLabel: String,
    val title: String,
    val text: String,
    val postTime: Long,
    val contentIntent: PendingIntent?,
    val redacted: Boolean,
)

/**
 * In-memory holder for active lock screen notifications fed by [LockScreenNotificationService].
 * Never persists notification contents to disk and clears immediately when disconnected.
 */
internal object LockScreenNotifications {
    private val _items = MutableStateFlow<List<LockScreenNotifItem>>(emptyList())
    val items: StateFlow<List<LockScreenNotifItem>> = _items.asStateFlow()

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    @Volatile
    private var serviceRef: WeakReference<LockScreenNotificationService>? = null

    private val dismissedLock = Any()
    private val dismissedKeys = HashSet<String>()

    @Volatile
    private var lastRebindAttemptElapsedMs = -1L
    private val rebindLock = Any()
    private const val REBIND_THROTTLE_MS = 15_000L

    /**
     * Asks Android to rebind [LockScreenNotificationService] if permission is granted
     * but disconnected.
     *
     * @return `0L` when already connected, no access, or a rebind was just requested;
     *   otherwise the remaining throttle duration in milliseconds before retrying.
     */
    fun ensureBound(context: Context): Long {
        if (serviceRef?.get() != null || !hasAccess(context)) return 0L
        val remainingMs = synchronized(rebindLock) {
            val now = SystemClock.elapsedRealtime()
            val last = lastRebindAttemptElapsedMs
            val elapsed = now - last
            if (last >= 0L && elapsed >= 0L && elapsed < REBIND_THROTTLE_MS) {
                REBIND_THROTTLE_MS - elapsed
            } else {
                lastRebindAttemptElapsedMs = now
                0L
            }
        }
        if (remainingMs > 0L) return remainingMs
        runCatching {
            NotificationListenerService.requestRebind(
                ComponentName(context, LockScreenNotificationService::class.java),
            )
        }
        return 0L
    }

    fun hasAccess(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners",
        ) ?: return false
        val flat = ComponentName(context, LockScreenNotificationService::class.java).flattenToString()
        val shortFlat = ComponentName(context, LockScreenNotificationService::class.java).flattenToShortString()
        return enabled.split(':').any { entry ->
            entry.equals(flat, ignoreCase = true) || entry.equals(shortFlat, ignoreCase = true)
        }
    }

    fun openAccessSettings(context: Context) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun dismiss(key: String) {
        synchronized(dismissedLock) {
            dismissedKeys.add(key)
        }
        _items.value = _items.value.filterNot { it.key == key }
        runCatching { serviceRef?.get()?.cancelNotification(key) }
    }

    internal fun isDismissed(key: String): Boolean =
        synchronized(dismissedLock) { key in dismissedKeys }

    internal fun pruneDismissed(activeKeys: Set<String>) {
        synchronized(dismissedLock) {
            dismissedKeys.retainAll(activeKeys)
        }
    }

    internal fun onConnected(service: LockScreenNotificationService?) {
        serviceRef = service?.let(::WeakReference)
        _connected.value = service != null
        if (service == null) _items.value = emptyList()
    }

    internal fun update(list: List<LockScreenNotifItem>) {
        _items.value = if (serviceRef?.get() != null) list else emptyList()
    }

    internal fun clear() {
        _items.value = emptyList()
    }
}

/**
 * Opt-in [NotificationListenerService] used solely to surface concise notification
 * pills above the lock screen player artwork while the user has granted Notification Access.
 * Respects `VISIBILITY_SECRET` (hidden) and `VISIBILITY_PRIVATE` (uses public version / hides body).
 */
class LockScreenNotificationService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        LockScreenNotifications.onConnected(this)
        refreshActive()
    }

    override fun onListenerDisconnected() {
        LockScreenNotifications.onConnected(null)
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        refreshActive()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        refreshActive()
    }

    override fun onDestroy() {
        LockScreenNotifications.onConnected(null)
        super.onDestroy()
    }

    private fun refreshActive() {
        val raw = runCatching { activeNotifications }.getOrNull() ?: run {
            LockScreenNotifications.clear()
            return
        }
        LockScreenNotifications.pruneDismissed(raw.mapTo(HashSet()) { it.key })
        val pm = packageManager
        val selfPkg = packageName
        val mapped = raw
            .asSequence()
            .filter { sbn ->
                val n = sbn.notification ?: return@filter false
                if (LockScreenNotifications.isDismissed(sbn.key)) return@filter false
                // Skip our own media notification, ongoing system rows, and group summaries.
                if (sbn.packageName == selfPkg) return@filter false
                if (sbn.isOngoing) return@filter false
                if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return@filter false
                if ((n.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0) return@filter false
                if (n.visibility == Notification.VISIBILITY_SECRET) return@filter false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && n.category == Notification.CATEGORY_TRANSPORT) {
                    return@filter false
                }
                true
            }
            .sortedByDescending { it.postTime }
            .mapNotNull { sbn ->
                val n = sbn.notification ?: return@mapNotNull null
                val appLabel = runCatching {
                    val info = pm.getApplicationInfo(sbn.packageName, 0)
                    pm.getApplicationLabel(info).toString()
                }.getOrDefault(sbn.packageName)

                val isPrivate = n.visibility == Notification.VISIBILITY_PRIVATE
                val publicSource = if (isPrivate) n.publicVersion else null
                val extras = (publicSource ?: n).extras
                val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
                val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()

                val safeTitle: String
                val safeText: String
                val redacted: Boolean
                if (isPrivate && publicSource == null) {
                    safeTitle = appLabel
                    safeText = "Content hidden"
                    redacted = true
                } else {
                    if (title.isBlank() && text.isBlank()) return@mapNotNull null
                    safeTitle = title.ifBlank { appLabel }
                    safeText = text
                    redacted = false
                }
                LockScreenNotifItem(
                    key = sbn.key,
                    packageName = sbn.packageName,
                    appLabel = appLabel,
                    title = safeTitle,
                    text = safeText,
                    postTime = sbn.postTime,
                    contentIntent = n.contentIntent,
                    redacted = redacted,
                )
            }
            .take(MAX_NOTIFICATIONS)
            .toList()
        LockScreenNotifications.update(mapped)
    }

    private companion object {
        const val MAX_NOTIFICATIONS = 5
    }
}
