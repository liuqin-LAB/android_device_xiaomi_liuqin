/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.liuqinparts.keyboard

internal object KeyboardProtocol {
    private const val FRAME_SIZE = 68
    private const val PROTOCOL_VERSION = 0x31.toByte()
    private const val PAD_ADDRESS = 0x80.toByte()
    private const val KEYBOARD_ADDRESS = 0x38.toByte()

    fun wakeKeyboard(): ByteArray =
        ByteArray(FRAME_SIZE).apply {
            this[0] = 0xaa.toByte()
            this[1] = (FRAME_SIZE - 2).toByte()
            this[2] = 0x32
            this[4] = 0x4e
            this[5] = PROTOCOL_VERSION
            this[6] = PAD_ADDRESS
            this[7] = KEYBOARD_ADDRESS
            this[8] = 0x25
            this[9] = 1
            this[10] = 1
            this[11] = checksum(this, 4, 11)
        }

    private fun checksum(data: ByteArray, start: Int, end: Int): Byte {
        var value = 0
        for (index in start until end) {
            value = (value + (data[index].toInt() and 0xff)) and 0xff
        }
        return value.toByte()
    }
}
