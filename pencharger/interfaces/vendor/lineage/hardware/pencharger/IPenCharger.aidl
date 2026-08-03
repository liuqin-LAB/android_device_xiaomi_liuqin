/*
 * Copyright (C) 2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package vendor.lineage.hardware.pencharger;

@VintfStability
interface IPenCharger {
    /** Enables or disables the transmitter for the side-mounted pen. */
    void setChargingEnabled(boolean enabled);
}
