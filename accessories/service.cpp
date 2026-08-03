/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#include <aidl/vendor/lineage/accessories/Accessories.h>
#include <android-base/logging.h>
#include <android/binder_manager.h>
#include <android/binder_process.h>

#include "KeyboardNanoapp.h"
#include "Pen.h"

using aidl::vendor::lineage::accessories::Accessories;
using xiaomi::keyboard::Keyboard;
using xiaomi::keyboard::KeyboardNanoapp;

namespace {

class LiuqinAccessories final : public Accessories {
  public:
    explicit LiuqinAccessories(const std::shared_ptr<Keyboard>& keyboard) {
        addAccessory(keyboard);
        addAccessory(ndk::SharedRefBase::make<xiaomi::pen::Pen>());
    }
};

template <typename T>
void registerService(const std::shared_ptr<T>& service) {
    const std::string instance = std::string(T::descriptor) + "/default";
    CHECK_EQ(AServiceManager_addService(service->asBinder().get(), instance.c_str()), STATUS_OK)
            << "Failed to register " << instance;
}

}  // namespace

int main() {
    ABinderProcess_setThreadPoolMaxThreadCount(4);

    // One reader owns /dev/nanodev0. Parts uses the callback for wake events.
    auto keyboard = ndk::SharedRefBase::make<Keyboard>();
    registerService(ndk::SharedRefBase::make<KeyboardNanoapp>(keyboard));
    registerService(ndk::SharedRefBase::make<LiuqinAccessories>(keyboard));

    ABinderProcess_joinThreadPool();
    return EXIT_FAILURE;
}
