/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#include "Pen.h"

#include <android-base/file.h>
#include <android-base/logging.h>

namespace xiaomi::pen {

using namespace aidl::vendor::lineage::accessories;

namespace {

constexpr char kPenAddress[] = "/data/vendor/liuqin-accessories/pen_address";

void saveAddress(const std::string& address) {
    if (!android::base::WriteStringToFile(address, kPenAddress)) {
        PLOG(WARNING) << "Could not remember the paired pen";
    }
}

std::string readNode(const char* name) {
    std::string value;
    android::base::ReadFileToString(std::string("/sys/class/qcom-battery/") + name, &value);
    return value;
}

}  // namespace

Pen::Pen()
    : mListener("DEVTYPE=dev_type_xiaomi_uevent",
                [this](const auto& env) { onChargerEvent(env); }) {
    std::lock_guard lock(mLock);
    mListener.start();

    std::string saved;
    if (android::base::ReadFileToString(kPenAddress, &saved)) mState.restoreAddress(saved);

    // Seed the state before processing queued changes, including a pen docked at boot.
    // The M81 charger adds one to raw pen_soc in uevents, capped at 100.
    const bool request = mState.update(readNode("pen_chg_state"), readNode("pen_mac"),
                                       readNode("pen_soc"), readNode("pen_hall3"),
                                       readNode("pen_hall4"), true);
    if (request && saved != mState.address) saveAddress(mState.address);
    publishLocked(request);
}

ndk::ScopedAStatus Pen::setEnabled(bool enabled) {
    std::lock_guard lock(mLock);
    const bool request = enabled && !mEnabled && mState.canPair();
    mEnabled = enabled;
    publishLocked(request);
    return ndk::ScopedAStatus::ok();
}

void Pen::onDataLinkStatusUpdated(const std::optional<DataLinkStatus>& status) {
    std::lock_guard lock(mLock);
    mLink = status;
    publishLocked(false);
}

void Pen::onChargerEvent(const UeventListener::Environment& env) {
    auto field = [&](const char* name) -> std::string_view {
        const auto it = env.find(name);
        return it == env.end() ? std::string_view{} : it->second;
    };

    std::lock_guard lock(mLock);
    const auto previous = mState;
    const bool request = mState.update(
            field("POWER_SUPPLY_REVERSE_PEN_CHG_STATE"), field("POWER_SUPPLY_PEN_MAC"),
            field("POWER_SUPPLY_REVERSE_PEN_SOC"), field("POWER_SUPPLY_PEN_HALL3"),
            field("POWER_SUPPLY_PEN_HALL4"));
    if (previous.address != mState.address) {
        mLink.reset();
        saveAddress(mState.address);
    }
    if (request || previous.charging != mState.charging || previous.level != mState.level) {
        publishLocked(request);
    }
}

void Pen::publishLocked(bool requestConnection) {
    updateAccessoryInfo([&](AccessoryInfo& info) {
        info.id = "active_pen:internal:1";
        info.type = AccessoryType::ACTIVE_PEN;
        info.supportsToggling = true;
        // This switch controls pen input, including when using the pen off the charger.
        info.status = mEnabled ? AccessoryStatus::ENABLED : AccessoryStatus::DISABLED;
        info.displayName = mLink && mLink->displayName ? *mLink->displayName : "Xiaomi Smart Pen";
        info.firmwareVersion = mLink ? mLink->firmwareVersion : std::nullopt;
        if (!mState.address.empty()) {
            info.dataLinkInfo = DataLinkInfo{.type = DataLinkType::BLUETOOTH_LE,
                                             .id = mState.address};
        }
        if (mState.charging) {
            info.batteryInfo = BatteryInfo{.status = BatteryStatus::CHARGING,
                                           .levelPercentage = mState.level};
        } else if (mLink) {
            info.batteryInfo = BatteryInfo{
                    .status = BatteryStatus::DISCHARGING,
                    .levelPercentage = mLink->batteryInfo ? mLink->batteryInfo->levelPercentage
                                                         : BatteryInfo::BATTERY_LEVEL_UNKNOWN,
            };
        } else {
            info.batteryInfo.reset();
        }
    });

    // The framework must receive the new address before the pairing request.
    if (requestConnection && mEnabled && !mLink) onRequestDataLinkConnection();
}

}  // namespace xiaomi::pen
