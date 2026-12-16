/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#pragma once

#include <string>
#include <string_view>

namespace xiaomi::pen {

// Charger fields may arrive independently. Only an address confirmed in the
// current charging session may initiate pairing.
struct PenState {
    bool charging = false;
    int level = -1;
    std::string address;

    void restoreAddress(std::string_view saved);
    bool update(std::string_view state, std::string_view mac, std::string_view soc,
                std::string_view hall3, std::string_view hall4, bool rawM81Soc = false);

    bool canPair() const { return charging && mConfirmed; }

  private:
    bool mConfirmed = false;
};

}  // namespace xiaomi::pen
