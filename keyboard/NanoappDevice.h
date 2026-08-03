/*
 * Copyright (C) 2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

#pragma once

#include <android-base/unique_fd.h>

#include <atomic>
#include <cstddef>
#include <cstdint>
#include <functional>
#include <mutex>
#include <optional>
#include <thread>

#include "Protocol.h"

namespace xiaomi::keyboard {

class NanoappDevice {
  public:
    using DataCallback = std::function<void(const uint8_t*, size_t)>;
    using ErrorCallback = std::function<void(int)>;

    NanoappDevice();
    ~NanoappDevice();

    NanoappDevice(const NanoappDevice&) = delete;
    NanoappDevice& operator=(const NanoappDevice&) = delete;

    void start(DataCallback dataCallback, ErrorCallback errorCallback, std::function<void()> tick);
    void stop();
    std::optional<uint32_t> generation();
    bool setInput(uint32_t generation, uint32_t flags);
    int writeCommand(const RawCommand& command) {
        return writeCommand(command.data(), command.size());
    }
    int writeCommand(const uint8_t* data, size_t size);

  private:
    bool isOpen() const;
    void run();
    bool openDevice();
    void closeDevice(int expectedFd);
    bool waitForStop(int timeoutMs);
    void drainStopSignal();

    std::function<void()> mTick;
    DataCallback mDataCallback;
    ErrorCallback mErrorCallback;
    mutable std::mutex mDeviceMutex;
    android::base::unique_fd mDeviceFd;
    android::base::unique_fd mStopReadFd;
    android::base::unique_fd mStopWriteFd;
    std::atomic_bool mStarted = false;
    std::atomic_bool mStopping = false;
    std::thread mThread;
};

}  // namespace xiaomi::keyboard
