/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#pragma once

#include <functional>
#include <memory>
#include <thread>

namespace xiaomi::keyboard {

class PadSensor final {
  public:
    using Callback = std::function<void(float, float, float)>;

    explicit PadSensor(Callback callback);
    ~PadSensor();

    // Safe to call under the keyboard state lock. Sensor IPC and delivery are asynchronous.
    void setEnabled(bool enabled);

  private:
    struct State;
    class Listener;

    const std::shared_ptr<State> mState;
    std::thread mThread;
};

}  // namespace xiaomi::keyboard
