// Copyright (C) 2026 The LineageOS Project
//
// SPDX-License-Identifier: Apache-2.0

package org.lineageos.liuqinparts

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import lineageos.accessories.AccessoryStatus
import org.lineageos.liuqinparts.keyboard.KeyboardController

class PartsService : Service() {
    private lateinit var accessories: AccessoryObserver
    private lateinit var keyboard: KeyboardController

    override fun onCreate() {
        super.onCreate()
        val handler = Handler(Looper.getMainLooper())
        keyboard = KeyboardController(this, handler).also { it.start() }
        accessories = AccessoryObserver(this, handler) { id, info ->
            if (id == AccessoryObserver.KEYBOARD) {
                keyboard.onAccessoryStatus(info?.status ?: AccessoryStatus.DISCONNECTED)
            }
        }.also { it.start() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onBind(intent: Intent): IBinder? = null

    override fun onDestroy() {
        accessories.close()
        keyboard.close()
        super.onDestroy()
    }
}
