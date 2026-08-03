/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.liuqinparts.keyboard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.IBinder
import android.os.PowerManager
import android.os.RemoteException
import android.os.ServiceManager
import android.os.SystemClock
import android.util.Log
import lineageos.accessories.AccessoryStatus
import vendor.xiaomi.hardware.keyboardnanoapp_aidl.IKeyboardNanoapp_aidl
import vendor.xiaomi.hardware.keyboardnanoapp_aidl.INanoappCallback_aidl

/** Handles display wake events and keeps the cover awake briefly after screen-on. */
class KeyboardController(context: Context, handler: Handler) : AutoCloseable {
    private val context = context.applicationContext
    private val handler = Handler(handler.looper)
    private val power = context.getSystemService(PowerManager::class.java)
    private val wakeLock =
        power?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LiuqinParts:Keyboard")?.apply {
            setReferenceCounted(false)
        }

    private var started = false
    private var connection: TransportConnection? = null
    private var enabled = false
    private var pendingAttachWake = false

    private val reconnect = Runnable { connect() }
    private val stopAwakeRunnable = Runnable { stopAwake() }
    private val keepAwake =
        object : Runnable {
            override fun run() {
                if (enabled && wakeKeyboard()) {
                    handler.postDelayed(this, WAKE_INTERVAL_MS)
                }
            }
        }

    /** Ignore callbacks still queued when a transport is replaced. */
    private inner class TransportConnection(val client: IKeyboardNanoapp_aidl) :
        IBinder.DeathRecipient {
        private val binder = client.asBinder()
        private val callback =
            object : INanoappCallback_aidl.Stub() {
                override fun dataReceive_aidl(buf: ByteArray) {
                    handler.post { if (connection === this@TransportConnection) onData(buf) }
                }

                override fun errorReceive_aidl(errorCode: Int) {
                    handler.post {
                        if (connection === this@TransportConnection) {
                            reconnectAfterLoss("error $errorCode")
                        }
                    }
                }

                override fun getInterfaceVersion(): Int = INanoappCallback_aidl.VERSION

                override fun getInterfaceHash(): String = INanoappCallback_aidl.HASH
            }

        fun register() {
            binder.linkToDeath(this, 0)
            client.setCallback_aidl(callback)
        }

        fun unlink() {
            runCatching { binder.unlinkToDeath(this, 0) }
        }

        override fun binderDied() {
            handler.post { if (connection === this) reconnectAfterLoss("binder death") }
        }
    }

    private val screenReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    Intent.ACTION_SCREEN_ON -> stayAwake()
                    Intent.ACTION_SCREEN_OFF -> stopAwake()
                }
            }
        }

    fun start() {
        if (started) return
        started = true
        context.registerReceiver(
            screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            },
            Context.RECEIVER_EXPORTED,
        )
        connect()
    }

    override fun close() {
        if (!started) return
        started = false
        handler.removeCallbacks(reconnect)
        context.unregisterReceiver(screenReceiver)
        onAccessoryStatus(AccessoryStatus.DISCONNECTED)
        connection?.unlink()
        connection = null
    }

    private fun connect() {
        if (!started || connection != null) return
        val binder = ServiceManager.checkService(IKeyboardNanoapp_aidl.DESCRIPTOR + "/default")
        if (binder == null) {
            handler.postDelayed(reconnect, RECONNECT_DELAY_MS)
            return
        }
        val transport = TransportConnection(IKeyboardNanoapp_aidl.Stub.asInterface(binder))
        try {
            transport.register()
        } catch (exception: RemoteException) {
            transport.unlink()
            Log.w(TAG, "Could not register the keyboard callback", exception)
            handler.postDelayed(reconnect, RECONNECT_DELAY_MS)
            return
        }
        connection = transport
        stayAwake()
    }

    private fun reconnectAfterLoss(reason: String) {
        Log.w(TAG, "Keyboard transport lost: $reason")
        connection?.unlink()
        connection = null
        stopAwake()
        if (started) handler.postDelayed(reconnect, RECONNECT_DELAY_MS)
    }

    private fun wakeKeyboard(): Boolean {
        val client = connection?.client ?: return false
        try {
            if (client.sendCmd_aidl(KeyboardProtocol.wakeKeyboard()) >= 0) return true
        } catch (exception: RemoteException) {
            Log.w(TAG, "Keyboard command failed", exception)
        } catch (exception: RuntimeException) {
            Log.w(TAG, "Keyboard command rejected", exception)
        }
        reconnectAfterLoss("command failed")
        return false
    }

    fun onAccessoryStatus(status: Byte) {
        val value = status == AccessoryStatus.ENABLED
        if (enabled == value) return
        enabled = value
        pendingAttachWake = value
        if (enabled) stayAwake() else stopAwake()
    }

    private fun stayAwake() {
        if (!enabled || connection == null) return
        wakeLock?.acquire(STAY_AWAKE_MS)
        handler.removeCallbacks(stopAwakeRunnable)
        handler.postDelayed(stopAwakeRunnable, STAY_AWAKE_MS)
        handler.removeCallbacks(keepAwake)
        handler.post(keepAwake)
    }

    private fun stopAwake() {
        handler.removeCallbacks(keepAwake)
        handler.removeCallbacks(stopAwakeRunnable)
        if (wakeLock?.isHeld == true) wakeLock.release()
    }

    private fun onData(buffer: ByteArray) {
        if (!enabled) return
        val payload = KeyboardProtocol.unwrap(buffer) ?: return
        if (pendingAttachWake) {
            // Only the first Hall report after attachment may wake the tablet.
            KeyboardProtocol.parseCoverOpen(payload)?.let { open ->
                pendingAttachWake = false
                if (open) wakeDisplay("Liuqin keyboard attached", PowerManager.WAKE_REASON_UNKNOWN)
                return
            }
        }
        if (KeyboardProtocol.parseNfcTouched(payload) == true && power?.isInteractive == false) {
            wakeDisplay("Liuqin keyboard NFC touch", PowerManager.WAKE_REASON_GESTURE)
        }
    }

    private fun wakeDisplay(details: String, wakeReason: Int) {
        try {
            power?.wakeUp(SystemClock.uptimeMillis(), wakeReason, details)
        } catch (exception: RuntimeException) {
            Log.w(TAG, "Could not wake the display ($details)", exception)
        }
    }

    companion object {
        private const val TAG = "LiuqinKeyboard"
        private const val WAKE_INTERVAL_MS = 12_000L
        private const val STAY_AWAKE_MS = 120_000L
        private const val RECONNECT_DELAY_MS = 2_000L
    }
}
