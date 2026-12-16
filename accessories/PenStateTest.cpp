/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#include "PenState.h"

#include <gtest/gtest.h>

namespace xiaomi::pen {
namespace {

TEST(PenStateTest, OnlyRequestsPairingOncePerAttachment) {
    PenState pen;
    EXPECT_TRUE(pen.update("4\n", "0abc12345678", "99\n", "0", "1", true));
    EXPECT_EQ("0A:BC:12:34:56:78", pen.address);
    EXPECT_EQ(100, pen.level);
    EXPECT_FALSE(pen.update("4", "0abc12345678", "99", "0", "1"));
    EXPECT_EQ(99, pen.level);
    EXPECT_FALSE(pen.update("", "", "", "1", "1"));
    EXPECT_FALSE(pen.charging);
    EXPECT_EQ(-1, pen.level);
    EXPECT_FALSE(pen.update("4", "", "", "1", "0"));
    EXPECT_FALSE(pen.canPair());
    EXPECT_TRUE(pen.update("", "abc12345678", "", "", ""));
}

TEST(PenStateTest, IgnoresInvalidReadingsAndStaleChargingState) {
    PenState pen;
    EXPECT_FALSE(pen.update("4", "abc12345678", "54", "1", "1"));
    EXPECT_FALSE(pen.charging);
    for (auto value : {"0", "ffffffffffff", "1200zz", "1122334455667", "-1", " "}) {
        EXPECT_FALSE(pen.update("4", value, "255", "0", "0"));
        EXPECT_TRUE(pen.address.empty());
        EXPECT_EQ(-1, pen.level);
    }
}

TEST(PenStateTest, NewIdentityInvalidatesPreviousBattery) {
    PenState pen;
    EXPECT_TRUE(pen.update("4", "abc12345678", "0", "0", "1"));
    EXPECT_EQ(0, pen.level);
    EXPECT_TRUE(pen.update("4", "123456789abc", "", "0", "1"));
    EXPECT_EQ("12:34:56:78:9A:BC", pen.address);
    EXPECT_EQ(-1, pen.level);
    EXPECT_FALSE(pen.update("0", "", "", "", ""));
    EXPECT_FALSE(pen.canPair());
}

TEST(PenStateTest, RestoringLinkDoesNotPairUntilConfirmed) {
    PenState pen;
    pen.restoreAddress("00:00:00:00:00:00");
    EXPECT_TRUE(pen.address.empty());
    pen.restoreAddress("00:01:02:03:04:05");
    EXPECT_EQ("00:01:02:03:04:05", pen.address);
    EXPECT_FALSE(pen.update("4", "", "100", "0", "0", true));
    EXPECT_FALSE(pen.canPair());
    EXPECT_EQ(100, pen.level);
    EXPECT_TRUE(pen.update("4", "102030405", "", "0", "0"));
}

}  // namespace
}  // namespace xiaomi::pen
