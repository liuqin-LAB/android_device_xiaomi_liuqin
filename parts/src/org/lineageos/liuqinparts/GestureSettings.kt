// Copyright (C) 2026 The LineageOS Project
//
// SPDX-License-Identifier: Apache-2.0

package org.lineageos.liuqinparts

import android.content.ComponentName
import android.content.Context
import android.os.UserHandle
import android.provider.Settings

object GestureSettings {
    const val DOUBLE_TAP = "gesture_wakeup_option"
    const val PICKUP = "pick_up_gesture_wakeup_mode"
    const val PEN = "stylus_tap_to_wake"
    const val PEN_APP = "liuqin_stylus_tap_app"

    const val DOUBLE_TAP_OFF = 0
    const val DOUBLE_TAP_ON = 2

    private const val LEGACY_DOUBLE_TAP = "gesture_wakeup"
    private const val LEGACY_DOUBLE_TAP_ON = 1
    private const val PICKUP_ON = 1
    private const val PEN_ON = 1

    fun penApp(context: Context, user: Int = context.userId): ComponentName? =
        Settings.Secure.getStringForUser(context.contentResolver, PEN_APP, user)?.let {
            ComponentName.unflattenFromString(it)
        }

    fun setPenApp(context: Context, app: ComponentName?): Boolean {
        val saved =
            Settings.Secure.putStringForUser(
                context.contentResolver,
                PEN_APP,
                app?.flattenToString(),
                context.userId,
            )
        if (saved) notifySummaryChanged(context, PEN)
        return saved
    }

    private fun notifySummaryChanged(context: Context, key: String) {
        context.contentResolver.notifyChange(
            ConfigPanelSearchIndexablesProvider.summaryUri(key),
            null,
        )
    }

    fun enabled(context: Context, key: String, user: Int = UserHandle.USER_CURRENT): Boolean {
        val resolver = context.contentResolver
        return when (key) {
            DOUBLE_TAP -> {
                val option = Settings.System.getIntForUser(resolver, key, -1, user)
                if (option >= 0) {
                    option == DOUBLE_TAP_ON
                } else {
                    Settings.System.getIntForUser(resolver, LEGACY_DOUBLE_TAP, 0, user) ==
                        LEGACY_DOUBLE_TAP_ON
                }
            }

            PICKUP -> Settings.System.getIntForUser(resolver, key, 0, user) == PICKUP_ON

            PEN -> Settings.System.getIntForUser(resolver, key, 0, user) == PEN_ON

            else -> Settings.System.getIntForUser(resolver, key, 0, user) != 0
        }
    }

    fun set(context: Context, key: String, enabled: Boolean): Boolean {
        val resolver = context.contentResolver
        val user = context.userId
        val value =
            when {
                !enabled -> 0
                key == DOUBLE_TAP -> DOUBLE_TAP_ON
                else -> 1
            }
        val saved = Settings.System.putIntForUser(resolver, key, value, user)
        if (saved) notifySummaryChanged(context, key)
        return saved
    }
}
