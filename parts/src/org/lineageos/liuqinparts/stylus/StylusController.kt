/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.liuqinparts.stylus

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import java.util.ArrayDeque
import java.util.UUID
import java.util.concurrent.Executors

/** Xiaomi MIPP fault acknowledgement and transmitter control for the pen paired by Lineage. */
class StylusController(context: Context, handler: Handler) : AutoCloseable {
    private val context = context.applicationContext
    private val handler = Handler(handler.looper)
    private val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
    private var started = false
    private var closed = false
    private var address: String? = null
    private val chargerIo = Executors.newSingleThreadExecutor()
    private var lastBluetoothOff: Long? = null
    private var lastPenDisconnect: Long? = null
    private var gatt: BluetoothGatt? = null

    private enum class GattOperation {
        SUBSCRIBE,
        READ,
        ACK_ERROR,
    }

    private class GattRequest(
        val operation: GattOperation,
        val target: BluetoothGattCharacteristic,
    ) {
        var retried = false
    }

    private val pendingGatt = ArrayDeque<GattRequest>()

    private val gattTimeout = Runnable {
        Log.w(TAG, "Pen GATT operation timed out")
        closeGatt()
    }

    private val receiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                dispatch {
                    if (intent.action == BluetoothAdapter.ACTION_STATE_CHANGED) {
                        onAdapterState(intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1))
                        return@dispatch
                    }
                    val device =
                        intent.getParcelableExtra(
                            BluetoothDevice.EXTRA_DEVICE,
                            BluetoothDevice::class.java,
                        ) ?: return@dispatch
                    if (device.address != address) return@dispatch
                    when (intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)) {
                        BluetoothProfile.STATE_CONNECTED -> openGatt(device)
                        BluetoothProfile.STATE_DISCONNECTED -> {
                            lastPenDisconnect = SystemClock.elapsedRealtime()
                            closeGatt()
                        }
                    }
                }
            }
        }

    private val gattCallback =
        object : BluetoothGattCallback() {
            override fun onConnectionStateChange(client: BluetoothGatt, result: Int, state: Int) {
                dispatch {
                    if (client !== gatt) return@dispatch
                    if (
                        result == BluetoothGatt.GATT_SUCCESS &&
                            state == BluetoothProfile.STATE_CONNECTED
                    ) {
                        armGattTimeout()
                        if (!client.discoverServices()) closeGatt()
                    } else if (
                        result != BluetoothGatt.GATT_SUCCESS ||
                            state == BluetoothProfile.STATE_DISCONNECTED
                    ) {
                        closeGatt()
                    }
                }
            }

            override fun onServicesDiscovered(client: BluetoothGatt, result: Int) {
                dispatch {
                    if (client !== gatt) return@dispatch
                    if (result != BluetoothGatt.GATT_SUCCESS) {
                        closeGatt()
                        return@dispatch
                    }
                    val battery = client.getService(BATTERY_SERVICE)?.getCharacteristic(BATTERY)
                    val reports = client.getService(MIPP_SERVICE)?.getCharacteristic(MIPP_NOTIFY)
                    this@StylusController.handler.removeCallbacks(gattTimeout)
                    enqueueGatt(GattOperation.SUBSCRIBE, battery)
                    enqueueGatt(GattOperation.SUBSCRIBE, reports)
                    enqueueGatt(GattOperation.READ, battery)
                }
            }

            override fun onDescriptorWrite(
                client: BluetoothGatt,
                descriptor: BluetoothGattDescriptor,
                result: Int,
            ) {
                dispatch {
                    if (descriptor.uuid == CLIENT_CONFIG) {
                        finishGatt(
                            client,
                            GattOperation.SUBSCRIBE,
                            descriptor.characteristic,
                            result,
                        )
                    }
                }
            }

            override fun onCharacteristicWrite(
                client: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                result: Int,
            ) {
                dispatch { finishGatt(client, GattOperation.ACK_ERROR, characteristic, result) }
            }

            override fun onCharacteristicRead(
                client: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray,
                result: Int,
            ) {
                dispatch {
                    finishGatt(client, GattOperation.READ, characteristic, result) {
                        if (characteristic.uuid == BATTERY) onGattBattery(value)
                    }
                }
            }

            override fun onCharacteristicChanged(
                client: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray,
            ) {
                dispatch {
                    if (client !== gatt) return@dispatch
                    val service = characteristic.service
                    when (service.uuid) {
                        BATTERY_SERVICE -> if (characteristic.uuid == BATTERY) onGattBattery(value)
                        MIPP_SERVICE -> {
                            if (
                                characteristic.uuid != MIPP_NOTIFY ||
                                    value.size < 3 ||
                                    value[0].toInt() != 0x5d ||
                                    value[1].toInt() != 1
                            )
                                return@dispatch
                            // Report 1 means the pen's battery has not changed for an hour.
                            if (value[2].toInt() == 1) requestPenCharging(false)
                            enqueueGatt(
                                GattOperation.ACK_ERROR,
                                service.getCharacteristic(MIPP_WRITE),
                            )
                        }
                    }
                }
            }
        }

    fun start() {
        if (started || closed) return
        context.registerReceiver(
            receiver,
            IntentFilter().apply {
                addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
                addAction(HID_STATE_CHANGED)
            },
            null,
            handler,
            Context.RECEIVER_EXPORTED,
        )
        started = true
        dispatch { if (adapter?.isEnabled == true) enableChargingForBondedPen() }
    }

    fun setPenAddress(value: String?) {
        dispatch {
            if (value == address) {
                if (gatt == null) observeConnectedPen()
                return@dispatch
            }
            closeGatt()
            address = value
            observeConnectedPen()
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        if (started) context.unregisterReceiver(receiver)
        started = false
        closeGatt()
        chargerIo.shutdown()
    }

    private fun dispatch(action: () -> Unit) {
        handler.post {
            if (started) {
                try {
                    action()
                } catch (exception: RuntimeException) {
                    Log.w(TAG, "Pen Bluetooth operation failed", exception)
                }
            }
        }
    }

    private fun onAdapterState(state: Int) {
        if (state == BluetoothAdapter.STATE_ON) {
            val now = SystemClock.elapsedRealtime()
            // The stock setting has this spelling. Suppress a rapid off/on after a pen disconnect.
            val threshold = Settings.Global.getInt(context.contentResolver, "TIME_THREASHOLD", 5000)
            val lastOff = lastBluetoothOff
            val lastDisconnect = lastPenDisconnect
            if (
                lastOff == null ||
                    lastDisconnect == null ||
                    now - minOf(lastOff, lastDisconnect) > threshold
            ) {
                enableChargingForBondedPen()
            }
            observeConnectedPen()
        } else if (
            state == BluetoothAdapter.STATE_OFF || state == BluetoothAdapter.STATE_TURNING_OFF
        ) {
            if (state == BluetoothAdapter.STATE_OFF)
                lastBluetoothOff = SystemClock.elapsedRealtime()
            closeGatt()
        }
    }

    private fun observeConnectedPen() {
        val mac = address ?: return
        if (adapter?.isEnabled != true || !BluetoothAdapter.checkBluetoothAddress(mac)) return
        val device = adapter.getRemoteDevice(mac)
        if (device.isConnected) openGatt(device)
    }

    private fun openGatt(device: BluetoothDevice) {
        if (gatt != null || device.bondState != BluetoothDevice.BOND_BONDED) return
        gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        if (gatt != null) armGattTimeout()
    }

    private fun onGattBattery(value: ByteArray) {
        val level = value.firstOrNull()?.toInt()?.and(0xff) ?: return
        if (level == 80) requestPenCharging(true)
    }

    private fun enqueueGatt(operation: GattOperation, target: BluetoothGattCharacteristic?) {
        if (target == null) return
        pendingGatt.addLast(GattRequest(operation, target))
        if (pendingGatt.size == 1) startNextGatt()
    }

    private fun finishGatt(
        client: BluetoothGatt,
        operation: GattOperation,
        target: BluetoothGattCharacteristic,
        result: Int,
        onSuccess: () -> Unit = {},
    ) {
        val request = pendingGatt.peek() ?: return
        if (client !== gatt || request.operation != operation || request.target !== target) return
        if (result == BluetoothGatt.GATT_SUCCESS) onSuccess()
        else Log.w(TAG, "Pen GATT $operation failed for ${target.uuid}: $result")
        pendingGatt.removeFirst()
        startNextGatt()
    }

    private fun startNextGatt() {
        handler.removeCallbacks(gattTimeout)
        val client = gatt ?: return
        while (pendingGatt.isNotEmpty()) {
            val request = pendingGatt.first
            val submitted =
                try {
                    submitGatt(client, request)
                } catch (e: RuntimeException) {
                    Log.w(TAG, "Could not submit pen GATT ${request.operation}", e)
                    false
                }
            if (submitted) {
                armGattTimeout()
                return
            }
            if (request.operation == GattOperation.ACK_ERROR && !request.retried) {
                request.retried = true
                handler.postDelayed(
                    { if (client === gatt && pendingGatt.peek() === request) startNextGatt() },
                    100L,
                )
                return
            }
            pendingGatt.removeFirst()
        }
    }

    private fun submitGatt(client: BluetoothGatt, request: GattRequest): Boolean {
        val target = request.target
        return when (request.operation) {
            GattOperation.READ -> client.readCharacteristic(target)
            GattOperation.SUBSCRIBE -> {
                val descriptor = target.getDescriptor(CLIENT_CONFIG)
                descriptor != null &&
                    target.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0 &&
                    client.setCharacteristicNotification(target, true) &&
                    client.writeDescriptor(
                        descriptor,
                        BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE,
                    ) == BluetoothStatusCodes.SUCCESS
            }
            GattOperation.ACK_ERROR ->
                client.writeCharacteristic(target, ERROR_ACK, target.writeType) ==
                    BluetoothStatusCodes.SUCCESS
        }
    }

    private fun armGattTimeout() {
        handler.removeCallbacks(gattTimeout)
        handler.postDelayed(gattTimeout, 15_000L)
    }

    private fun closeGatt() {
        handler.removeCallbacks(gattTimeout)
        pendingGatt.clear()
        val client = gatt
        gatt = null
        if (client != null) {
            try {
                client.disconnect()
            } finally {
                client.close()
            }
        }
    }

    private fun enableChargingForBondedPen() {
        if (
            Settings.Global.getInt(context.contentResolver, "OPEN_WIRELESS_CHARGE", 1) == 1 &&
                adapter?.bondedDevices?.any { it.name == "Xiaomi Smart Pen" } == true
        ) {
            requestPenCharging(true)
        }
    }

    private fun requestPenCharging(enabled: Boolean) {
        chargerIo.execute { PenCharger.setCharging(enabled) }
    }

    companion object {
        private const val TAG = "LiuqinStylus"
        private const val HID_STATE_CHANGED =
            "android.bluetooth.input.profile.action.CONNECTION_STATE_CHANGED"
        private fun uuid(value: String) = UUID.fromString("0000$value-0000-1000-8000-00805f9b34fb")

        private val BATTERY_SERVICE = uuid("180f")
        private val BATTERY = uuid("2a19")
        private val CLIENT_CONFIG = uuid("2902")

        private fun mippUuid(value: String) =
            UUID.fromString("0000$value-aa6c-462a-964a-7f2ed5b3e512")

        private val MIPP_SERVICE = mippUuid("fe10")
        private val MIPP_WRITE = mippUuid("fe11")
        private val MIPP_NOTIFY = mippUuid("fe12")
        private val ERROR_ACK = byteArrayOf(0xdd.toByte(), 0x00)
    }
}
