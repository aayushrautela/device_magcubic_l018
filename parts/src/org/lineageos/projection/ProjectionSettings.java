//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

import org.lineageos.projection.audio.EQControlWrapper;

public final class ProjectionSettings {
    public static final String KEY_ORIENTATION = "orientation";
    public static final String ORIENTATION_NORMAL = "front";
    public static final String ORIENTATION_CEILING = "ceiling";

    // Equalizer
    public static final String KEY_EQ_PRESET = "eq_preset";
    public static final String KEY_EQ_BANDS = "eq_bands";
    public static final String EQ_PRESET_DEFAULT = EQControlWrapper.PRESET_FLAT;

    // Keystone
    public static final String KEY_KEYSTONE_CORNERS = "keystone_corners";
    public static final int CORNER_VALUE_COUNT = 8;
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

    // Equalizer
    public static String getEqPreset(Context context) {
        return prefs(context).getString(KEY_EQ_PRESET, EQ_PRESET_DEFAULT);
    }

    public static void setEqPreset(Context context, String preset) {
        prefs(context).edit().putString(KEY_EQ_PRESET, preset).apply();
    }

    /** Always returns a new array of BAND_COUNT gains; missing or bad data becomes 0. */
    public static int[] getEqBands(Context context) {
        int[] out = new int[EQControlWrapper.BAND_COUNT];
        String s = prefs(context).getString(KEY_EQ_BANDS, null);
        if (s == null) return out;

        String[] parts = s.split(",");
        for (int i = 0; i < out.length && i < parts.length; i++) {
            try {
                out[i] = EQControlWrapper.clampGain(Integer.parseInt(parts[i].trim()));
            } catch (NumberFormatException ignored) {
                // leave as 0
            }
        }
        return out;
    }

    public static void setEqBands(Context context, int[] values) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < EQControlWrapper.BAND_COUNT; i++) {
            if (i > 0) sb.append(',');
            sb.append(EQControlWrapper.clampGain(i < values.length ? values[i] : 0));
        }
        prefs(context).edit().putString(KEY_EQ_BANDS, sb.toString()).apply();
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
}
