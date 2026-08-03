/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#include "CoverState.h"
#include "Protocol.h"

#include <gtest/gtest.h>

#include <numeric>

namespace xiaomi::keyboard {
namespace {

constexpr float kGravity = 9.8f;

TEST(CoverStateTest, FoldedBeforeFirstHallReport) {
    CoverState cover;
    cover.updatePad(kGravity, 0, 0);
    cover.updateKeyboard(0, 0, -kGravity);
    cover.updateHall(0x11);
    EXPECT_FALSE(cover.active());

    cover.updateKeyboard(0, 0, kGravity);
    EXPECT_TRUE(cover.active());
}

TEST(CoverStateTest, UnfoldedBeforeLidOpens) {
    CoverState cover;
    cover.updateHall(0x10);
    cover.updateKeyboard(0, 0, kGravity);
    cover.updatePad(kGravity, 0, 0);
    EXPECT_FALSE(cover.active());

    cover.updateHall(0x11);
    EXPECT_TRUE(cover.active());
    cover.updateHall(0x01);
    EXPECT_FALSE(cover.active());
}

TEST(CoverStateTest, ReplugDiscardsOldAngleAndHall) {
    CoverState cover;
    cover.updateHall(0x11);
    cover.updatePad(kGravity, 0, 0);
    cover.updateKeyboard(0, 0, -kGravity);
    EXPECT_FALSE(cover.active());

    cover.reset();
    EXPECT_FALSE(cover.active());
    // A cover without a usable accelerometer still works with the Hall switches.
    cover.updateHall(0x11);
    EXPECT_TRUE(cover.active());
    cover.updatePad(kGravity, 0, 0);
    EXPECT_TRUE(cover.active());
}

TEST(KeyboardProtocolTest, BacklightCapabilityDoesNotRequireBluetoothFields) {
    // Short firmware responses can share the same padded report size.
    std::array<uint8_t, 32> frame = {0x23, 0x30, 0x38, 0x80, 0x01};
    for (uint8_t length : {5, 7, 8, 9, 11, 12}) {
        for (uint8_t type : {0x00, 0x10, 0x20, 0x21, 0x22}) {
            frame[5] = length;
            frame[13] = type;
            frame[17] = 1;
            frame[6 + length] = std::accumulate(frame.begin(), frame.begin() + 6 + length, 0);
            const auto version = parseKeyboardVersionReport(frame.data(), frame.size());
            ASSERT_TRUE(version);
            EXPECT_EQ(version->hasBacklight(),
                      length >= 8 && (type == 0x10 || type == 0x20 || type == 0x21));
            EXPECT_EQ(version->bluetooth, length >= 12);
            ++frame[6 + length];
            EXPECT_FALSE(parseKeyboardVersionReport(frame.data(), frame.size()));
        }
    }
}

}  // namespace
}  // namespace xiaomi::keyboard
