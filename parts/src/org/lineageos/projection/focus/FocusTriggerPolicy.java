//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection.focus;

/**
 * Pure stock-compatible decisions used by {@link FocusTriggerService}.
 *
 * <p>Keeping the event policy independent of Android makes the important
 * trigger gates easy to test without a device or the Android build system.
 */
public final class FocusTriggerPolicy {
    public static final long ANGLE_FOCUS_DELAY_MS = 1000;
    public static final int DEFAULT_KEYSTONE_DELAY_MS = 1500;
    public static final int DEFAULT_FOCUS_TRIGGER_ANGLE = 1;
    public static final int MIN_KEYSTONE_ANGLE = 45;
    public static final int DEFAULT_ANGLE_DIFF = 2;

    private FocusTriggerPolicy() {}

    /**
     * Returns the stock SWAY focus delay.
     *
     * <p>When focusupdn is disabled, stock raises anti_shake and the
     * PhoneWindowManager retry loop starts autofocus. ProjectionParts
     * dispatches directly, so that path is represented by zero delay here.
     */
    public static long swayFocusDelay(boolean focusUpDown, boolean autoKeystone,
            int keystoneDelayMs) {
        if (!focusUpDown) return 0;
        return autoKeystone ? Math.max(0, keystoneDelayMs) : 0;
    }

    public static boolean angleMovedEnough(int previousAngle, int angle, int diffValue) {
        return Math.abs(previousAngle - angle) >= Math.max(0, diffValue)
                && Math.abs(angle) >= MIN_KEYSTONE_ANGLE;
    }

    public static boolean angleShouldFocus(int previousAngle, int angle,
            int focusTriggerAngle) {
        return Math.abs(previousAngle - angle) >= Math.max(0, focusTriggerAngle);
    }

    public static int parseAngle(String raw, int fallback) {
        if (raw == null) return fallback;
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
