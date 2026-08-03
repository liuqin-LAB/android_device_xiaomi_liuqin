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
import lineageos.accessories.DataLinkType
import org.lineageos.liuqinparts.keyboard.KeyboardController
import org.lineageos.liuqinparts.settings.LegacySettingsMigrator
import org.lineageos.liuqinparts.stylus.StylusController
import org.lineageos.liuqinparts.stylus.StylusDeviceListener
import org.lineageos.liuqinparts.touch.PenTapObserver
import org.lineageos.liuqinparts.touch.WakeGestureSettingsController

class PartsService : Service() {
    private lateinit var penTap: PenTapObserver
    private lateinit var wake: WakeGestureSettingsController
    private lateinit var stylus: StylusController
    private lateinit var stylusDevices: StylusDeviceListener
    private lateinit var accessories: AccessoryObserver
    private lateinit var keyboard: KeyboardController

    override fun onCreate() {
        super.onCreate()
        LegacySettingsMigrator.clear(this)
        val handler = Handler(Looper.getMainLooper())
        penTap = PenTapObserver(this, handler)
        wake = WakeGestureSettingsController(this, handler).also { it.start() }
        keyboard = KeyboardController(this, handler).also { it.start() }
        stylus = StylusController(this, handler).also { it.start() }
        stylusDevices = StylusDeviceListener(this, handler)
        accessories = AccessoryObserver(this, handler) { id, info ->
            val status = info?.status ?: AccessoryStatus.DISCONNECTED
            when (id) {
                AccessoryObserver.KEYBOARD -> keyboard.onAccessoryStatus(status)
                AccessoryObserver.PEN -> {
                    val enabled = status == AccessoryStatus.ENABLED
                    if (enabled) stylusDevices.start() else stylusDevices.close()
                    penTap.setEnabled(enabled)
                    wake.setPenEnabled(enabled)
                    stylus.setPenAddress(
                        info?.dataLinkInfo?.takeIf { it.type == DataLinkType.BLUETOOTH_LE }?.id
                    )
                }
            }
        }.also { it.start() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onBind(intent: Intent): IBinder? = null

    override fun onDestroy() {
        accessories.close()
        stylusDevices.close()
        stylus.close()
        keyboard.close()
        wake.close()
        penTap.setEnabled(false)
        super.onDestroy()
    }
}
