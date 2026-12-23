//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection.focus;

/** Host checks for the pure projector-motion trigger policy. */
public final class FocusTriggerPolicyHostTest {
    private static int sPassed;
    private static int sFailed;

    public static void main(String[] args) {
        check("sway without focusupdn is immediate",
                FocusTriggerPolicy.swayFocusDelay(false, true, 1500) == 0);
        check("sway without auto keystone is immediate",
                FocusTriggerPolicy.swayFocusDelay(true, false, 1500) == 0);
        check("sway keystone delay",
                FocusTriggerPolicy.swayFocusDelay(true, true, 1500) == 1500);
        check("negative delay is clamped",
                FocusTriggerPolicy.swayFocusDelay(true, true, -1) == 0);

        check("small angle change is ignored",
                !FocusTriggerPolicy.angleMovedEnough(45, 46, 2));
        check("angle below keystone range is ignored",
                !FocusTriggerPolicy.angleMovedEnough(0, 2, 2));
        check("angle movement is accepted",
                FocusTriggerPolicy.angleMovedEnough(45, 48, 2));
        check("angle focus threshold",
                FocusTriggerPolicy.angleShouldFocus(48, 49, 1));
        check("angle focus threshold not reached",
                !FocusTriggerPolicy.angleShouldFocus(48, 48, 1));

        check("signed angle", FocusTriggerPolicy.parseAngle("-12", 0) == -12);
        check("invalid angle fallback", FocusTriggerPolicy.parseAngle("bad", 7) == 7);

        System.out.println("FocusTriggerPolicyHostTest: " + sPassed + " passed, "
                + sFailed + " failed");
        if (sFailed != 0) System.exit(1);
    }

    private static void check(String name, boolean condition) {
        if (condition) {
            sPassed++;
        } else {
            sFailed++;
            System.out.println("FAIL: " + name);
        }
    }
}
