/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#pragma once

#include <aidl/vendor/lineage/accessories/Accessory.h>
#include <aidl/vendor/lineage/accessories/UeventListener.h>

#include "PenState.h"

namespace xiaomi::pen {

class Pen final : public aidl::vendor::lineage::accessories::Accessory {
  public:
    Pen();
    ndk::ScopedAStatus setEnabled(bool enabled) override;

  private:
    using DataLinkStatus = aidl::vendor::lineage::accessories::DataLinkStatus;
    using UeventListener = aidl::vendor::lineage::accessories::UeventListener;

    void onDataLinkStatusUpdated(const std::optional<DataLinkStatus>& status) override;
    void onChargerEvent(const UeventListener::Environment& env);
    void publishLocked(bool requestConnection);

    std::mutex mLock;
    PenState mState;
    bool mEnabled = true;
    std::optional<DataLinkStatus> mLink;
    UeventListener mListener;
};

}  // namespace xiaomi::pen
