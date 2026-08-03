/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#pragma once

#include <cstdint>
#include <optional>

namespace xiaomi::keyboard {

class CoverState {
  public:
    void reset();
    void updateHall(uint8_t hall);
    void updatePad(float x, float y, float z);
    void updateKeyboard(float x, float y, float z);
    bool active() const;

  private:
    struct Acceleration {
        float x, y, z;
    };

    void updateAngle();

    bool mHallOpen = false;
    bool mAngleAllowed = true;
    std::optional<Acceleration> mPad;
    std::optional<Acceleration> mKeyboard;
};

}  // namespace xiaomi::keyboard
