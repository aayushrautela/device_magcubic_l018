//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection.utils;

import android.content.Context;
import android.os.SystemProperties;
import android.util.DisplayMetrics;
import android.util.Log;

import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class HardwareUtils {
    private static final String TAG = "HardwareUtils";

    // Keystone
    private static final String PROP_PANEL_SIZE = "persist.vendor.disp.screensize";
    private static final Pattern SIZE_PATTERN = Pattern.compile("(\\d+)\\D+(\\d+)");

    // Brightness
    private static final String PRJ_MODE = "/sys/class/prj/mode";

    private HardwareUtils() {}

    /**
     * @param offsets 8 values, the UI's offset from each corner's home position.
     *                Order: TL x,y, TR x,y, BL x,y, BR x,y.
     */
    public static void setKeystoneCorners(Context context, int[] offsets,
                                          float zoomX, float zoomY) {
        int[] p = offsetsToPanelCorners(panelSize(context), offsets);
        DisplayConfigWrapper.keystoneSetCoordinates(
                zoomX, zoomY, p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7]);
    }

    /**
     * Pure maths, turns offsets into absolute panel pixels.
     * Zero offsets give the panel corners, which is "no keystone".
     */
    static int[] offsetsToPanelCorners(int[] panel, int[] o) {
        int w = panel[0];
        int h = panel[1];
        return new int[] {
                clamp(o[0], w),     clamp(o[1], h),      // top-left
                clamp(w + o[2], w), clamp(o[3], h),      // top-right
                clamp(o[4], w),     clamp(h + o[5], h),  // bottom-left
                clamp(w + o[6], w), clamp(h + o[7], h),  // bottom-right
        };
    }

    private static int clamp(int v, int hi) {
        return Math.clamp(v, 0, hi);
    }

    /** Returns {width, height} of the native panel, always landscape */
    public static int[] panelSize(Context context) {
        String prop = SystemProperties.get(PROP_PANEL_SIZE, "");
        Matcher m = SIZE_PATTERN.matcher(prop);
        if (m.find()) {
            return new int[] {Integer.parseInt(Objects.requireNonNull(m.group(1))),
                    Integer.parseInt(Objects.requireNonNull(m.group(2)))};
        }
        Log.w(TAG, "No " + PROP_PANEL_SIZE + ", falling back to display metrics");
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        return new int[] {Math.max(dm.widthPixels, dm.heightPixels),
                Math.min(dm.widthPixels, dm.heightPixels)};
    }

    // Rotation
    public static void setFlip(boolean horizontal, boolean vertical) {
        DisplayConfigWrapper.keystoneFlip(horizontal, vertical);
    }

    // Brightness
    public static void setPrjMode(int mode) {
        try (FileOutputStream out = new FileOutputStream(PRJ_MODE)) {
            out.write((mode + "\n").getBytes(StandardCharsets.US_ASCII));
        } catch (IOException e) {
            Log.w(TAG, "setPrjMode " + mode + " failed", e);
        }
    }
}
