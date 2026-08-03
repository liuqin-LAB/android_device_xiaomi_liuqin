/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.liuqinparts.stylus

import android.os.RemoteException
import android.os.ServiceManager
import android.util.Log
import vendor.lineage.hardware.pencharger.IPenCharger

/** Interface to the side-mounted pen transmitter. */
internal object PenCharger {
    private const val TAG = "LiuqinPenCharger"

    fun setCharging(enabled: Boolean) {
        try {
            val binder = ServiceManager.waitForDeclaredService(IPenCharger.DESCRIPTOR + "/default")
            if (binder == null) {
                Log.w(TAG, "Pen charger service is unavailable")
                return
            }
            IPenCharger.Stub.asInterface(binder).setChargingEnabled(enabled)
        } catch (e: RemoteException) {
            Log.w(TAG, "Could not reach pen charger service", e)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not set pen charging to $enabled", e)
        }
    }
}
