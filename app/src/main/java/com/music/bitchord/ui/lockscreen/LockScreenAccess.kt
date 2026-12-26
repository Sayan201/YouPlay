/*
 * Ported from TeamBitChord/BitChord v1.12 (https://github.com/TeamBitChord/BitChord)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.music.bitchord.ui.lockscreen

import android.app.AppOpsManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings

/**
 * What the phone has to allow before the lock screen player can stand over the
 * keyguard, and where each of those switches lives:
 *
 * - **Display over other apps** (`SYSTEM_ALERT_WINDOW`): required on Android 10+
 *   so the playback service can start the activity when the screen turns off.
 * - **MIUI / HyperOS** private app-ops (`10020` "Show on lock screen" and `10021`
 *   "Display pop-up windows while running in the background").
 */
internal object LockScreenAccess {

    private const val MIUI_OP_SHOW_WHEN_LOCKED = 10020
    private const val MIUI_OP_BACKGROUND_START = 10021

    /** Whether every switch the player needs is on. */
    fun granted(context: Context): Boolean = canDrawOverlays(context) && miuiAllows(context)

    fun canDrawOverlays(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || Settings.canDrawOverlays(context)

    /** Opens the page for the first switch still off, so each tap moves one step along. */
    fun openNextMissing(context: Context) {
        when {
            !canDrawOverlays(context) -> open(
                context,
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.fromParts("package", context.packageName, null)),
            )
            !miuiAllows(context) -> openMiuiPermissions(context)
        }
    }

    private val isMiui: Boolean by lazy {
        val maker = Build.MANUFACTURER.lowercase()
        maker == "xiaomi" || maker == "redmi" || maker == "poco" || !systemProperty("ro.miui.ui.version.name").isNullOrBlank()
    }

    private fun miuiAllows(context: Context): Boolean =
        !isMiui || (miuiOpAllowed(context, MIUI_OP_SHOW_WHEN_LOCKED) && miuiOpAllowed(context, MIUI_OP_BACKGROUND_START))

    private fun miuiOpAllowed(context: Context, op: Int): Boolean = try {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val check = AppOpsManager::class.java.getMethod(
            "checkOpNoThrow",
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
            String::class.java,
        )
        check.invoke(ops, op, Process.myUid(), context.packageName) as Int == AppOpsManager.MODE_ALLOWED
    } catch (_: Exception) {
        true
    }

    private fun openMiuiPermissions(context: Context) {
        val pkg = context.packageName
        val editors = listOf(
            "com.miui.permcenter.permissions.PermissionsEditorActivity",
            "com.miui.permcenter.permissions.AppPermissionsEditorActivity",
        ).map { page ->
            Intent("miui.intent.action.APP_PERM_EDITOR")
                .setClassName("com.miui.securitycenter", page)
                .putExtra("extra_pkgname", pkg)
        }
        val appInfo = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))
        for (intent in editors + appInfo) {
            if (open(context, intent)) return
        }
    }

    private fun open(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    private fun systemProperty(name: String): String? = runCatching {
        Class.forName("android.os.SystemProperties")
            .getMethod("get", String::class.java)
            .invoke(null, name) as? String
    }.getOrNull()
}
