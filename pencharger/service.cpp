/*
 * Copyright (C) 2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

#include <aidl/vendor/lineage/hardware/pencharger/BnPenCharger.h>
#include <android-base/file.h>
#include <android-base/logging.h>
#include <android-base/unique_fd.h>
#include <android/binder_manager.h>
#include <android/binder_process.h>
#include <fcntl.h>
#include <unistd.h>

#include <cerrno>
#include <cstdlib>
#include <string>

namespace {

using aidl::vendor::lineage::hardware::pencharger::BnPenCharger;
using ndk::ScopedAStatus;

// The 5.10 pen driver exposes the transmitter under the reverse charging ABI.
constexpr char kPenHall[] = "/sys/class/qcom-battery/pen_hall3";
constexpr char kMode[] = "/sys/class/qcom-battery/reverse_chg_mode";

class PenCharger final : public BnPenCharger {
  public:
    ScopedAStatus setChargingEnabled(bool enabled) override {
        // Do not turn on reverse charging on a device without the pen transmitter.
        std::string hall;
        if (!android::base::ReadFileToString(kPenHall, &hall) || hall.empty()) {
            return ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
        }

        android::base::unique_fd fd(TEMP_FAILURE_RETRY(open(kMode, O_WRONLY | O_CLOEXEC)));
        if (fd < 0) {
            return ScopedAStatus::fromServiceSpecificErrorWithMessage(errno, kMode);
        }
        const char mode = enabled ? '1' : '0';
        const ssize_t count = TEMP_FAILURE_RETRY(write(fd.get(), &mode, sizeof(mode)));
        if (count != sizeof(mode)) {
            return ScopedAStatus::fromServiceSpecificErrorWithMessage(count < 0 ? errno : EIO, kMode);
        }
        return ScopedAStatus::ok();
    }
};

}  // namespace

int main() {
    ABinderProcess_setThreadPoolMaxThreadCount(0);
    auto service = ndk::SharedRefBase::make<PenCharger>();
    const std::string instance = std::string(PenCharger::descriptor) + "/default";
    CHECK_EQ(AServiceManager_addService(service->asBinder().get(), instance.c_str()), STATUS_OK)
            << "Failed to register " << instance;
    ABinderProcess_joinThreadPool();
    return EXIT_FAILURE;
}
