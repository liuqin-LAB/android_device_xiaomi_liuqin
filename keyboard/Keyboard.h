/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#pragma once

#include <aidl/vendor/lineage/accessories/Accessory.h>

#include "CoverState.h"
#include "NanoappDevice.h"
#include "PadSensor.h"
#include "Protocol.h"

namespace xiaomi::keyboard {

class Keyboard final : public aidl::vendor::lineage::accessories::Accessory {
  public:
    Keyboard();
    ndk::ScopedAStatus setEnabled(bool enabled) override;

    void start(NanoappDevice::DataCallback dataCallback, NanoappDevice::ErrorCallback errorCallback);
    void stop();
    int sendCommand(const uint8_t* data, size_t size);

  private:
    bool onReport(const uint8_t* data, size_t size);
    void pollCover();
    void onAttachmentLocked(uint32_t generation);
    void requestStateLocked();
    void applyInputLocked();
    void publishLocked();

    NanoappDevice mDevice;
    std::mutex mLock;
    uint32_t mGeneration = 0;
    bool mEnabled = true;
    bool mSleeping = false;
    bool mHasBacklight = false;
    bool mWaitingForVersion = false;
    unsigned int mVersionAttempts = 0;
    std::optional<uint32_t> mInputFlags = 0;
    std::optional<std::string> mFirmware;
    CoverState mCover;
    PadSensor mPad;
};

}  // namespace xiaomi::keyboard
