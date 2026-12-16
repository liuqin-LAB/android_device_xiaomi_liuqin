/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#include "PenState.h"

#include <charconv>
#include <cstdint>
#include <cstdio>
#include <optional>

namespace xiaomi::pen {
namespace {

constexpr int kCharging = 4;

std::string_view trim(std::string_view value) {
    const auto last = value.find_last_not_of(" \n\r\t");
    return last == std::string_view::npos ? std::string_view{} : value.substr(0, last + 1);
}

std::optional<int> number(std::string_view text) {
    text = trim(text);
    if (text.empty()) return std::nullopt;
    int value;
    auto end = text.data() + text.size();
    auto result = std::from_chars(text.data(), end, value);
    if (result.ec != std::errc{} || result.ptr != end || value < 0) return std::nullopt;
    return value;
}

std::string addressFromMac(std::string_view text) {
    text = trim(text);
    // The 5.10 charger prints %llx, dropping leading zeroes.
    if (text.empty() || text.size() > 12) return {};
    uint64_t value;
    auto end = text.data() + text.size();
    auto result = std::from_chars(text.data(), end, value, 16);
    if (result.ec != std::errc{} || result.ptr != end || !value || value == 0xffffffffffff) {
        return {};
    }
    char address[18];
    auto octet = [value](int shift) { return static_cast<unsigned>(value >> shift) & 0xff; };
    snprintf(address, sizeof(address), "%02X:%02X:%02X:%02X:%02X:%02X", octet(40), octet(32),
             octet(24), octet(16), octet(8), octet(0));
    return address;
}

}  // namespace

void PenState::restoreAddress(std::string_view saved) {
    // A remembered pen may already be connected over BLE. It is not a pairing request.
    if (saved.size() != 17) return;
    std::string raw;
    for (size_t i = 0; i < saved.size(); ++i) {
        if (i % 3 != 2) {
            raw.push_back(saved[i]);
        } else if (saved[i] != ':') {
            return;
        }
    }
    address = addressFromMac(raw);
}

bool PenState::update(std::string_view state, std::string_view mac, std::string_view soc,
                      std::string_view hall3, std::string_view hall4, bool rawM81Soc) {
    const bool wasConfirmed = mConfirmed;
    const auto chargeState = number(state);
    if (chargeState) charging = *chargeState == kCharging;
    if (number(hall3) == 1 && number(hall4) == 1) charging = false;

    if (!charging) {
        mConfirmed = false;
        level = -1;
        return false;
    }

    auto current = addressFromMac(mac);
    const bool replaced = !current.empty() && address != current;
    if (replaced) {
        address = current;
        level = -1;
    }
    if (!current.empty()) mConfirmed = true;
    if (auto battery = number(soc); battery && *battery <= 100) {
        level = *battery + (rawM81Soc && *battery < 100 ? 1 : 0);
    }

    return mConfirmed && (!wasConfirmed || replaced);
}

}  // namespace xiaomi::pen
