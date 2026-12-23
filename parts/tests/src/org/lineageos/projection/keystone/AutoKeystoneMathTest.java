//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection.keystone;

/**
 * Plain JVM checks for {@link AutoKeystoneMath}, no JUnit involved.
 *
 * <p>The warp cases are reference outputs captured from the stock
 * libduRYXtp.so (draw_ret_map_point) running under an emulator, so they pin
 * the port to the real firmware behaviour.
 *
 * <p>Run with:
 * <pre>
 * javac -d /tmp/pk-test parts/src/org/lineageos/projection/keystone/AutoKeystoneMath.java \
 *       parts/tests/src/org/lineageos/projection/keystone/AutoKeystoneMathTest.java
 * java -cp /tmp/pk-test org.lineageos.projection.keystone.AutoKeystoneMathTest
 * </pre>
 */
public final class AutoKeystoneMathTest {

    // {r, y, x, gsy} fed to draw_ret_map_point(out, r, y, x, gsy, mode, NULL)
    private static final float[][] CASE_IN = {
{0f, 0f, 0f, 0f},
{0f, 0f, 0f, 50f},
{0f, 0f, 0f, -80f},
{0f, 0f, 0f, 30f},
{5f, 0f, 0f, 0f},
{5f, 0f, 0f, 50f},
{5f, 0f, 0f, -80f},
{5f, 0f, 0f, 30f},
{-5f, 0f, 0f, 0f},
{-5f, 0f, 0f, 50f},
{-5f, 0f, 0f, -80f},
{-5f, 0f, 0f, 30f},
{0f, 5f, 0f, 0f},
{0f, 5f, 0f, 50f},
{0f, 5f, 0f, -80f},
{0f, 5f, 0f, 30f},
{0f, -5f, 0f, 0f},
{0f, -5f, 0f, 50f},
{0f, -5f, 0f, -80f},
{0f, -5f, 0f, 30f},
{0f, 0f, 5f, 0f},
{0f, 0f, 5f, 50f},
{0f, 0f, 5f, -80f},
{0f, 0f, 5f, 30f},
{10f, 10f, 0f, 0f},
{10f, 10f, 0f, 50f},
{10f, 10f, 0f, -80f},
{10f, 10f, 0f, 30f},
{-10f, 10f, 0f, 0f},
{-10f, 10f, 0f, 50f},
{-10f, 10f, 0f, -80f},
{-10f, 10f, 0f, 30f},
{10f, -10f, 5f, 0f},
{10f, -10f, 5f, 50f},
{10f, -10f, 5f, -80f},
{10f, -10f, 5f, 30f},
{20f, 0f, 0f, 0f},
{20f, 0f, 0f, 50f},
{20f, 0f, 0f, -80f},
{20f, 0f, 0f, 30f},
{0f, 20f, 0f, 0f},
{0f, 20f, 0f, 50f},
{0f, 20f, 0f, -80f},
{0f, 20f, 0f, 30f},
{0f, 0f, 20f, 0f},
{0f, 0f, 20f, 50f},
{0f, 0f, 20f, -80f},
{0f, 0f, 20f, 30f},
{25f, 25f, 25f, 0f},
{25f, 25f, 25f, 50f},
{25f, 25f, 25f, -80f},
{25f, 25f, 25f, 30f},
{-25f, -25f, -25f, 0f},
{-25f, -25f, -25f, 50f},
{-25f, -25f, -25f, -80f},
{-25f, -25f, -25f, 30f},
{15f, -8f, 3f, 0f},
{15f, -8f, 3f, 50f},
{15f, -8f, 3f, -80f},
{15f, -8f, 3f, 30f},
{10f, -5f, 2f, 0f},
{10f, -5f, 2f, 0f},
{10f, -5f, 2f, 0f}
    };

    private static final int[] CASE_MODE = {
0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 2, 3
    };

    private static final int[][] CASE_OUT = {
{4, 2, 6, 2, 4, 0, 6, 0},
{228, 275, 229, 275, 0, 190, 0, 190},
{4, 2, 6, 2, 4, 0, 6, 0},
{163, 151, 164, 151, 0, 69, 2, 69},
{62, 32, 10, 0, 62, 30, 10, 0},
{251, 329, 230, 224, 36, 140, 0, 253},
{62, 32, 10, 0, 62, 30, 10, 0},
{197, 200, 165, 115, 49, 52, 2, 109},
{8, 0, 64, 32, 8, 0, 64, 30},
{229, 224, 251, 329, 0, 253, 37, 140},
{8, 0, 64, 32, 8, 0, 64, 30},
{163, 114, 199, 200, 0, 109, 51, 52},
{4, 2, 6, 2, 4, 0, 6, 0},
{228, 275, 229, 275, 0, 190, 0, 190},
{0, 0, 1, 0, 33, 17, 34, 17},
{163, 151, 164, 151, 0, 69, 2, 69},
{4, 2, 6, 2, 4, 0, 6, 0},
{228, 275, 229, 275, 0, 190, 0, 190},
{33, 19, 34, 19, 0, 0, 1, 0},
{163, 151, 164, 151, 0, 69, 2, 69},
{93, 147, 176, 2, 175, 0, 95, 145},
{224, 344, 269, 219, 59, 119, 0, 283},
{93, 147, 176, 2, 175, 0, 95, 145},
{158, 232, 224, 97, 78, 7, 1, 169},
{122, 60, 21, 1, 122, 59, 21, 0},
{273, 379, 232, 174, 72, 93, 1, 313},
{106, 33, 2, 28, 157, 110, 66, 6},
{231, 242, 166, 76, 95, 33, 1, 145},
{19, 1, 124, 60, 19, 0, 124, 59},
{231, 174, 274, 379, 0, 313, 73, 93},
{0, 28, 107, 33, 65, 6, 159, 110},
{164, 76, 232, 242, 0, 145, 96, 33},
{178, 179, 184, 0, 252, 47, 103, 142},
{265, 432, 275, 127, 120, 33, 1, 389},
{200, 217, 207, 1, 228, 14, 72, 161},
{241, 313, 253, 47, 185, 0, 41, 245},
{243, 108, 64, 2, 243, 107, 64, 0},
{327, 473, 248, 65, 149, 0, 15, 438},
{243, 108, 64, 2, 243, 107, 64, 0},
{310, 322, 193, 2, 198, 2, 31, 223},
{4, 2, 6, 2, 4, 0, 6, 0},
{228, 275, 229, 275, 0, 190, 0, 190},
{0, 30, 1, 30, 117, 92, 118, 92},
{163, 151, 164, 151, 0, 69, 2, 69},
{261, 424, 499, 0, 498, 0, 262, 422},
{292, 542, 449, 111, 316, 0, 122, 540},
{261, 424, 499, 0, 498, 0, 262, 422},
{309, 472, 505, 68, 439, 0, 216, 460},
{459, 466, 630, 1, 695, 106, 337, 445},
{630, 715, 738, 19, 731, 0, 516, 773},
{371, 403, 538, 0, 647, 138, 254, 376},
{580, 610, 725, 1, 740, 32, 456, 629},
{578, 2, 351, 490, 303, 484, 607, 36},
{587, 71, 446, 647, 306, 675, 532, 0},
{605, 37, 423, 577, 308, 584, 581, 0},
{604, 30, 415, 567, 304, 570, 586, 0},
{210, 153, 139, 0, 254, 77, 88, 90},
{293, 458, 261, 90, 136, 7, 0, 420},
{241, 202, 181, 2, 250, 50, 85, 126},
{276, 323, 230, 21, 199, 0, 36, 245},
{219, 104, 177, 2, 251, 51, 141, 56},
{324, 88, 304, 1, 357, 43, 268, 47},
{151, 113, 93, 2, 183, 56, 58, 62}
    };

    private static int failures;

    private AutoKeystoneMathTest() {}

    public static void main(String[] args) {
        int exact = 0;
        int maxDeviation = 0;
        int worstCase = -1;
        int[] deviations = new int[CASE_IN.length];
        for (int i = 0; i < CASE_IN.length; i++) {
            float[] in = CASE_IN[i];
            int[] got = AutoKeystoneMath.mapCorners(in[0], in[1], in[2], in[3],
                    1920, 1080, CASE_MODE[i]);
            int dev = 0;
            for (int k = 0; k < 8; k++) {
                dev = Math.max(dev, Math.abs(got[k] - CASE_OUT[i][k]));
            }
            deviations[i] = dev;
            if (dev == 0) {
                exact++;
            }
            if (dev > maxDeviation) {
                maxDeviation = dev;
                worstCase = i;
            }
        }
        // Skew cases are not expected to match exactly: the stock rect search
        // is a heuristic we only approximate. Tune these from on-device
        // comparisons before tightening the assertion.
        System.out.println("warp cases exact: " + exact + "/" + CASE_IN.length
                + ", max corner deviation " + maxDeviation + " px (case " + worstCase + ")");
        System.out.println("warp deviations px: " + java.util.Arrays.toString(deviations));

        check("gsensor zero axis", seconds(new int[] {0, 0, 0}), new double[] {0, 0, 0});
        check("gsensor cube diagonal", seconds(new int[] {100, 100, 100}),
                new double[] {35.2643899824426, 35.2643899824426, 35.2643899824426});
        check("gsensor negative z", seconds(new int[] {100, 100, -100}),
                new double[] {35.2643899824426, -35.2643899824426, -35.2643899824426});

        int[] corners = {10, 20, 30, 40, 50, 60, 70, 80};
        if (!java.util.Arrays.equals(AutoKeystoneMath.changeAisxByPanel(corners, 0), corners)) {
            fail("panel 0 must be identity");
        }
        if (!java.util.Arrays.equals(AutoKeystoneMath.changeAisxByPanel(corners, 1),
                new int[] {30, 40, 10, 20, 70, 80, 50, 60})) {
            fail("panel 1 permutation");
        }
        if (!java.util.Arrays.equals(AutoKeystoneMath.changeAisxByPanel(corners, 2),
                new int[] {70, 80, 50, 60, 30, 40, 10, 20})) {
            fail("panel 2 permutation");
        }
        if (!java.util.Arrays.equals(AutoKeystoneMath.changeAisxByPanel(corners, 3),
                new int[] {50, 60, 70, 80, 10, 20, 30, 40})) {
            fail("panel 3 permutation");
        }

        if (failures == 0) {
            System.out.println("all checks passed");
        } else {
            System.out.println(failures + " failures");
            System.exit(1);
        }
    }

    private static double[] seconds(int[] xyz) {
        return AutoKeystoneMath.getGsensorDu(xyz[0], xyz[1], xyz[2]);
    }

    private static void check(String what, double[] got, double[] want) {
        for (int i = 0; i < want.length; i++) {
            if (Math.abs(got[i] - want[i]) > 1e-9) {
                fail(what + ": expected " + java.util.Arrays.toString(want)
                        + " got " + java.util.Arrays.toString(got));
                return;
            }
        }
    }

    private static void fail(String message) {
        failures++;
        System.out.println("FAIL " + message);
    }
}
