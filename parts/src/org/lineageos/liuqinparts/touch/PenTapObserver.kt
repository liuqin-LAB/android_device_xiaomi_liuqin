// Copyright (C) 2026 The LineageOS Project
//
// SPDX-License-Identifier: Apache-2.0

package org.lineageos.liuqinparts.touch

import android.app.ActivityManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.LauncherApps
import android.os.Handler
import android.os.PowerManager
import android.os.SystemClock
import android.os.UEventObserver
import android.os.UserHandle
import android.util.Log
import android.view.WindowManagerGlobal
import com.android.internal.policy.IKeyguardDismissCallback
import org.lineageos.liuqinparts.GestureSettings

internal class PenTapObserver(private val context: Context, private val handler: Handler) :
    UEventObserver() {
    private var enabled = false

    fun setEnabled(value: Boolean) {
        if (enabled == value) return
        enabled = value
        if (enabled) startObserving("NVT_PEN_GESTURE=single_tap") else stopObserving()
    }

    override fun onUEvent(event: UEvent) {
        handler.post(::onPenTap)
    }

    private fun onPenTap() {
        if (!enabled) return
        val user = ActivityManager.getCurrentUser()
        if (!GestureSettings.enabled(context, GestureSettings.PEN, user)) return
        val power = context.getSystemService(PowerManager::class.java)
        if (!power.isInteractive) {
            power.wakeUp(SystemClock.uptimeMillis(), PowerManager.WAKE_REASON_GESTURE, TAG)
        }
        val app = GestureSettings.penApp(context, user) ?: return
        fun launch() {
            try {
                context
                    .getSystemService(LauncherApps::class.java)
                    .startMainActivity(app, UserHandle.of(user), null, null)
            } catch (e: ActivityNotFoundException) {
                Log.w(TAG, "Stylus tap app is unavailable: $app", e)
            } catch (e: SecurityException) {
                Log.w(TAG, "Cannot launch stylus tap app: $app", e)
            }
        }

        val windowManager = WindowManagerGlobal.getWindowManagerService() ?: return
        if (windowManager.isKeyguardLocked) {
            windowManager.dismissKeyguard(
                object : IKeyguardDismissCallback.Stub() {
                    override fun onDismissSucceeded() {
                        handler.post(::launch)
                    }

                    override fun onDismissCancelled() = Unit

                    override fun onDismissError() = Unit
                },
                null,
            )
        } else {
            launch()
        }
    }

    private companion object {
        const val TAG = "LiuqinPenTap"
    }
}
