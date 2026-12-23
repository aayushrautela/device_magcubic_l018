//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

public final class ProjectionSettings {
    public static final String KEY_ORIENTATION = "orientation";
    public static final String ORIENTATION_NORMAL = "front";
    public static final String ORIENTATION_CEILING = "ceiling";

    // Keystone
    public static final String KEY_KEYSTONE_CORNERS = "keystone_corners";
    public static final String KEY_KEYSTONE_ZOOM = "keystone_zoom";
    public static final int CORNER_VALUE_COUNT = 8;
    public static final int MIN_ZOOM = 0;
    public static final int MAX_ZOOM = 20;
    public static final int LIMIT_X = 320;
    public static final int LIMIT_Y = 180;
    // Index order: TL x,y  TR x,y  BL x,y  BR x,y
    private static final int[] CORNER_MIN = {0, 0, -LIMIT_X, 0, 0, -LIMIT_Y, -LIMIT_X, -LIMIT_Y};
    private static final int[] CORNER_MAX = {LIMIT_X, LIMIT_Y, 0, LIMIT_Y, LIMIT_X, 0, 0, 0};


    private ProjectionSettings() {}

    private static SharedPreferences prefs(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context);
    }

    // Orientation
    public static String getOrientation(Context context) {
        return prefs(context).getString(KEY_ORIENTATION, ORIENTATION_NORMAL);
    }

    // Keystone
    /** Always returns a new array of 8 values; missing or bad data becomes 0. */
    public static int[] getCorners(Context context) {
        int[] out = new int[CORNER_VALUE_COUNT];
        String s = prefs(context).getString(KEY_KEYSTONE_CORNERS, null);
        if (s == null) return out;

        String[] parts = s.split(",");
        for (int i = 0; i < CORNER_VALUE_COUNT && i < parts.length; i++) {
            try {
                out[i] = clampCorner(i, Integer.parseInt(parts[i].trim()));
            } catch (NumberFormatException ignored) {
                // leave as 0
            }
        }
        return out;
    }

    // Clamps each value and saves
    public static void setCorners(Context context, int[] values) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < CORNER_VALUE_COUNT; i++) {
            if (i > 0) sb.append(',');
            sb.append(clampCorner(i, i < values.length ? values[i] : 0));
        }
        prefs(context).edit().putString(KEY_KEYSTONE_CORNERS, sb.toString()).apply();
    }

    public static int clampCorner(int index, int value) {
        return Math.max(CORNER_MIN[index], Math.min(CORNER_MAX[index], value));
    }

    // Digital zoom
    public static int getZoom(Context context) {
        Object value = prefs(context).getAll().get(KEY_KEYSTONE_ZOOM);
        if (value instanceof Integer) {
            return clampZoom((Integer) value);
        }
        if (value instanceof String) {
            try {
                return clampZoom(Integer.parseInt((String) value));
            } catch (NumberFormatException ignored) {
                // fall through
            }
        }
        return MIN_ZOOM;
    }

    public static void setZoom(Context context, int zoom) {
        prefs(context).edit()
                .putInt(KEY_KEYSTONE_ZOOM, clampZoom(zoom))
                .apply();
    }

    public static int clampZoom(int zoom) {
        return Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom));
    }

    // Auto keystone
    public static final String KEY_AUTO_KEYSTONE = "auto_keystone";

    public static boolean getAutoKeystone(Context context) {
        return prefs(context).getBoolean(KEY_AUTO_KEYSTONE, false);
    }

    public static void setAutoKeystone(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_AUTO_KEYSTONE, enabled).apply();
    }

    // Accelerometer axis mapping
    public static final String KEY_AXIS_MAP = "sensor_axis_map";
    /**
     * {srcX, srcY, srcZ, signX, signY, signZ}. The stock library expects the
     * raw driver axes the stock app reads from xyz_data; the Android sensor
     * HAL (gsensor.cfg: xy_revert=true, direct_z=false) reports chip values
     * with x/y swapped and z inverted, so we invert that here.
     */
    public static final int[] DEFAULT_AXIS_MAP = {1, 0, 2, 1, 1, -1};

    /**
     * Returns {srcX, srcY, srcZ, signX, signY, signZ}: for each output axis, the
     * index of the sensor value to use and its sign. Falls back to the identity
     * map when the stored value is malformed or not a permutation.
     */
    public static int[] getAxisMap(Context context) {
        String s = prefs(context).getString(KEY_AXIS_MAP, null);
        if (s == null) return DEFAULT_AXIS_MAP.clone();

        String[] parts = s.split(",");
        if (parts.length != 6) return DEFAULT_AXIS_MAP.clone();

        int[] out = new int[6];
        try {
            for (int i = 0; i < 6; i++) {
                out[i] = Integer.parseInt(parts[i].trim());
            }
        } catch (NumberFormatException ignored) {
            return DEFAULT_AXIS_MAP.clone();
        }

        for (int i = 0; i < 3; i++) {
            if (out[i] < 0 || out[i] > 2) return DEFAULT_AXIS_MAP.clone();
        }
        if (out[0] == out[1] || out[0] == out[2] || out[1] == out[2]) {
            return DEFAULT_AXIS_MAP.clone();
        }
        for (int i = 3; i < 6; i++) {
            out[i] = out[i] < 0 ? -1 : 1;
        }
        return out;
    }
}
