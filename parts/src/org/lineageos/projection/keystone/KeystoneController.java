//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection.keystone;

import android.content.Context;

import org.lineageos.projection.ProjectionSettings;
import org.lineageos.projection.utils.HardwareUtils;

public final class KeystoneController {

    private KeystoneController() {}

    /** Sends the corner offsets to the hardware */
    public static void apply(Context context, int[] offsets) {
        float zoom = 100f - 2f * ProjectionSettings.getZoom(context);
        HardwareUtils.setKeystoneCorners(context, offsets, zoom, zoom);
    }

    /** Saves the offsets, then sends them to the hardware. */
    public static void applyAndSave(Context context, int[] offsets) {
        ProjectionSettings.setCorners(context, offsets);
        apply(context, offsets);
    }

    /** Re-applies whatever is saved */
    public static void applySaved(Context context) {
        apply(context, ProjectionSettings.getCorners(context));
    }

    /** Zeroes all corners, saves, and applies */
    public static void reset(Context context) {
        applyAndSave(context, new int[8]);
    }
}
