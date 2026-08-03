/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#include "CoverState.h"

#include <cmath>

namespace xiaomi::keyboard {
namespace {

// Gravity parallel to the hinge gives no reliable opening angle.
bool usable(float magnitude, float y) {
    return std::isfinite(magnitude) && magnitude > 0 && std::abs(y) <= 0.98f * magnitude;
}

}  // namespace

void CoverState::reset() {
    *this = CoverState{};
}

void CoverState::updateHall(uint8_t hall) {
    // Both the lid and tablet-mode switches must be open.
    mHallOpen = hall == 0x11;
}

void CoverState::updatePad(float x, float y, float z) {
    const float magnitude = std::sqrt(x * x + y * y + z * z);
    // Ignore motion and small sensor changes using the tablet's original thresholds.
    if (!usable(magnitude, y) || std::abs(magnitude - 9.8f) > 0.294f) {
        mPad.reset();
        return;
    }
    if (mPad && std::abs(x - mPad->x) <= 0.294f && std::abs(y - mPad->y) <= 0.196f &&
        std::abs(z - mPad->z) <= 0.588f) {
        return;
    }
    mPad = Acceleration{x, y, z};
    updateAngle();
}

void CoverState::updateKeyboard(float x, float y, float z) {
    if (!usable(std::sqrt(x * x + y * y + z * z), y)) {
        mKeyboard.reset();
        return;
    }
    mKeyboard = Acceleration{x, y, z};
    updateAngle();
}

void CoverState::updateAngle() {
    // Samples can arrive before the first Hall report or while the lid is closed.
    if (!mPad || !mKeyboard) return;

    // Rotate the keyboard gravity vector onto the negated tablet vector in the XZ plane.
    const float cross = mKeyboard->z * mPad->x - mKeyboard->x * mPad->z;
    const float dot = -mKeyboard->x * mPad->x - mKeyboard->z * mPad->z;
    constexpr double kDegreesPerRadian = 180.0 / 3.141592653589793;
    long degrees = std::lround(std::atan2(cross, dot) * kDegreesPerRadian);
    if (degrees < 0) degrees += 360;
    mAngleAllowed = degrees >= 45 && degrees < 185;
}

bool CoverState::active() const {
    return mHallOpen && mAngleAllowed;
}

}  // namespace xiaomi::keyboard
