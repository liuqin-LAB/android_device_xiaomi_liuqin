/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#include "Keyboard.h"

#include <android-base/stringprintf.h>
#include <linux/nanosic.h>

#include <utility>

namespace xiaomi::keyboard {

using namespace aidl::vendor::lineage::accessories;

Keyboard::Keyboard()
    : mPad([this](float x, float y, float z) {
          std::lock_guard lock(mLock);
          if (!mGeneration || !mEnabled || mSleeping) return;
          mCover.updatePad(x, y, z);
          applyInputLocked();
      }) {
    updateAccessoryInfo([](AccessoryInfo& info) {
        info.id = "keyboard:internal:1";
        info.type = AccessoryType::KEYBOARD;
        info.supportsToggling = true;
        info.status = AccessoryStatus::DISCONNECTED;
        info.displayName = "Xiaomi Pad 6 Keyboard";
    });
}

void Keyboard::start(NanoappDevice::DataCallback dataCallback,
                     NanoappDevice::ErrorCallback errorCallback) {
    mDevice.start(
            [this, callback = std::move(dataCallback)](const uint8_t* data, size_t size) {
                if (onReport(data, size)) callback(data, size);
            },
            [this, callback = std::move(errorCallback)](int error) {
                {
                    std::lock_guard lock(mLock);
                    onAttachmentLocked(0);
                }
                callback(error);
            },
            [this] { pollCover(); });
}

void Keyboard::stop() {
    mDevice.stop();
    std::lock_guard lock(mLock);
    onAttachmentLocked(0);
}

int Keyboard::sendCommand(const uint8_t* data, size_t size) {
    return mDevice.writeCommand(data, size);
}

ndk::ScopedAStatus Keyboard::setEnabled(bool enabled) {
    std::lock_guard lock(mLock);
    // The framework restores this preference even when the cover is detached.
    if (enabled != mEnabled) {
        mEnabled = enabled;
        mCover.reset();
        applyInputLocked();
        publishLocked();
        if (mEnabled && mGeneration) requestStateLocked();
    }
    return ndk::ScopedAStatus::ok();
}

void Keyboard::onAttachmentLocked(uint32_t generation) {
    if (generation == mGeneration) return;

    // The driver has already withdrawn all input devices of the previous generation.
    mGeneration = generation;
    mInputFlags = 0;
    mCover.reset();
    mFirmware.reset();
    mSleeping = false;
    mHasBacklight = false;
    mWaitingForVersion = false;
    mVersionAttempts = 0;
    mPad.setEnabled(mGeneration && mEnabled);
    publishLocked();
    if (!mGeneration) return;

    mWaitingForVersion = true;
    requestStateLocked();
}

void Keyboard::requestStateLocked() {
    mDevice.writeCommand(makeKeyboardVersionQuery());
    ++mVersionAttempts;
    if (mEnabled) {
        mDevice.writeCommand(makeHallQuery());
        mDevice.writeCommand(makeGsensorQuery());
    }
}

void Keyboard::pollCover() {
    std::lock_guard lock(mLock);
    const auto generation = mDevice.generation();
    if (!generation) return;
    if (*generation != mGeneration) {
        onAttachmentLocked(*generation);
        return;
    }
    if (!mGeneration) return;

    // A missing version response must not prevent typing on a legacy cover.
    mWaitingForVersion = false;
    if (!mFirmware && mVersionAttempts < 3 && !mSleeping) {
        requestStateLocked();
    } else if (mEnabled) {
        mDevice.writeCommand(makeHallQuery());
    }
    applyInputLocked();
}

bool Keyboard::onReport(const uint8_t* data, size_t size) {
    std::lock_guard lock(mLock);
    // The driver flushes its queue on detach, but a report can already be in userspace.
    // Resample the new cover instead of interpreting the old cover's last report.
    const auto generation = mDevice.generation();
    if (!generation || *generation != mGeneration) {
        if (generation) onAttachmentLocked(*generation);
        return parseStatusReport(data, size).has_value();
    }
    if (!mGeneration) return true;

    if (auto version = parseKeyboardVersionReport(data, size)) {
        mWaitingForVersion = false;
        mHasBacklight = version->hasBacklight();
        auto firmware = android::base::StringPrintf("0x%04X", version->keyboardVersion);
        if (version->touchpadVersion != 0) {
            firmware += android::base::StringPrintf(" / 0x%04X", version->touchpadVersion);
        }
        if (mFirmware != firmware) {
            mFirmware = firmware;
            publishLocked();
        }
    } else if (auto hall = parseHallReport(data, size)) {
        if (!mEnabled) return true;
        mCover.updateHall(*hall);
    } else if (auto sensor = parseGsensorReport(data, size)) {
        if (!mEnabled || mSleeping) return true;
        mCover.updateKeyboard(sensor->xMetersPerSecondSquared, sensor->yMetersPerSecondSquared,
                              sensor->zMetersPerSecondSquared);
    } else if (auto sleep = parseSleepReport(data, size)) {
        if (mSleeping == sleep->sleeping) return true;
        mSleeping = sleep->sleeping;
        if (!mSleeping && mEnabled) requestStateLocked();
    } else if (isKeyboardReinitializing(data, size)) {
        mSleeping = false;
        requestStateLocked();
    } else {
        return true;
    }
    applyInputLocked();
    return true;
}

void Keyboard::applyInputLocked() {
    mPad.setEnabled(mGeneration && mEnabled && !mSleeping);
    if (!mGeneration) return;

    uint32_t flags = 0;
    if (mEnabled && mCover.active() && !mWaitingForVersion) {
        flags = NANOSIC_INPUT_ENABLED;
        if (mHasBacklight) flags |= NANOSIC_INPUT_BACKLIGHT;
    }
    if (flags == mInputFlags) return;

    // Keep the transport and the Accessories entry alive when Android returns to tablet mode.
    if (mDevice.setInput(mGeneration, flags)) {
        mInputFlags = flags;
    } else {
        // A failed change of capabilities may already have removed the old HID devices.
        mInputFlags.reset();
    }
}

void Keyboard::publishLocked() {
    updateAccessoryInfo([&](AccessoryInfo& info) {
        info.status = !mGeneration ? AccessoryStatus::DISCONNECTED
                      : mEnabled   ? AccessoryStatus::ENABLED
                                   : AccessoryStatus::DISABLED;
        info.firmwareVersion = mFirmware;
    });
}

}  // namespace xiaomi::keyboard
