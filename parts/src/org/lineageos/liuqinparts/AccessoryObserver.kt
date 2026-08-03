/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.liuqinparts

import android.content.Context
import android.os.Handler
import android.os.RemoteException
import android.util.Log
import lineageos.accessories.AccessoriesInterface
import lineageos.accessories.AccessoryInfo
import lineageos.accessories.IAccessoriesCallback
import lineageos.accessories.IAccessory
import lineageos.accessories.IAccessoryCallback

/** Deliver the current HAL's state on the same thread as the input controllers. */
internal class AccessoryObserver(
    private val context: Context,
    private val handler: Handler,
    private val onChange: (String, AccessoryInfo?) -> Unit,
) : IAccessoriesCallback.Stub(), AutoCloseable {
    private val listeners = mutableMapOf<String, Listener>()
    private var closed = false

    private val register = Runnable { start() }

    fun start() {
        // Persistent apps can start before the framework publishes the service.
        if (AccessoriesInterface.getService() == null) {
            handler.postDelayed(register, 2_000)
            return
        }
        AccessoriesInterface.getInstance(context).registerCallback(this)
    }

    override fun onAccessoryAdded(accessory: IAccessory) {
        handler.post {
            if (closed) return@post
            try {
                val id = accessory.accessoryInfo.id
                if (id != KEYBOARD && id != PEN) return@post
                val listener = Listener(id, accessory)
                accessory.registerCallback(listener)
                listeners.put(id, listener)?.unregister()
            } catch (e: RemoteException) {
                Log.w(TAG, "Cannot observe accessory", e)
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Accessory disappeared during registration", e)
            }
        }
    }

    override fun onAccessoryRemoved(accessory: IAccessory) {
        handler.post {
            val listener = listeners.values.firstOrNull {
                it.accessory.asBinder() == accessory.asBinder()
            } ?: return@post
            listeners.remove(listener.id)
            listener.unregister()
            onChange(listener.id, null)
        }
    }

    override fun close() {
        closed = true
        handler.removeCallbacks(register)
        AccessoriesInterface.getInstance(context).unregisterCallback(this)
        listeners.values.forEach { it.unregister() }
        listeners.clear()
    }

    private inner class Listener(val id: String, val accessory: IAccessory) :
        IAccessoryCallback.Stub() {
        override fun onAccessoryInfoUpdated(info: AccessoryInfo?) {
            handler.post {
                if (listeners[id] === this && info != null) onChange(id, info)
            }
        }

        fun unregister() {
            runCatching { accessory.unregisterCallback(this) }
        }
    }

    companion object {
        private const val TAG = "LiuqinAccessories"
        const val KEYBOARD = "keyboard:internal:1"
        const val PEN = "active_pen:internal:1"
    }
}
