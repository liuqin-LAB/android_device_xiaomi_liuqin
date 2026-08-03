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

    private val VENDOR_HEADERS = byteArrayOf(0x22, 0x23, 0x24, 0x26)
    private val HALL_PREFIX =
        byteArrayOf(0x24, 0x20, 0x80.toByte(), 0x80.toByte(), 0xe1.toByte(), 0x01)

    /**
     * Devices answer with the vendor report directly, but the AIDL service also accepts the stock
     * `AA <length> <payload>` wrapper. Strip it before decoding.
     */
    fun unwrap(data: ByteArray): ByteArray? {
        if (data.isEmpty()) return null
        if (data[0] == 0xaa.toByte()) {
            if (data.size < 2) return null
            val length = data[1].toInt() and 0xff
            if (length == 0 || data.size < length + 2) return null
            return data.copyOfRange(2, 2 + length)
        }
        return data
    }

    /** `0xE1` Hall response: bit0 lid open, bit4 tablet-mode open. */
    fun parseCoverOpen(data: ByteArray): Boolean? {
        if (data.size < 7) return null
        for (index in HALL_PREFIX.indices) {
            if (data[index] != HALL_PREFIX[index]) return null
        }
        val state = data[6].toInt() and 0xff
        if (state and 0x11 != state) return null
        return state == 0x11
    }

    /** `0x68` physical NFC-touch report: one-byte boolean payload. */
    fun parseNfcTouched(data: ByteArray): Boolean? {
        if (
            data.size < 8 ||
                data[0] !in VENDOR_HEADERS ||
                data[1] != PROTOCOL_VERSION ||
                data[2] != KEYBOARD_ADDRESS ||
                data[3] != PAD_ADDRESS ||
                data[4].toInt() != 0x68 ||
                data[5].toInt() != 1 ||
                (data[6].toInt() and 0xff) > 1 ||
                checksum(data, 0, 7) != data[7]
        ) {
            return null
        }
        return data[6].toInt() == 1
    }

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
