//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import org.lineageos.projection.audio.EQControlWrapper;
import org.lineageos.projection.focus.FocusTriggerService;
import org.lineageos.projection.keystone.AutoKeystoneService;
import org.lineageos.projection.keystone.KeystoneController;
import org.lineageos.projection.rotation.RotationController;
import org.lineageos.projection.utils.HardwareUtils;

public class BootCompletedReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        RotationController.apply(ProjectionSettings.getOrientation(context));
        KeystoneController.applySaved(context);
        HardwareUtils.setPrjMode(ProjectionSettings.getPrjMode(context));
        context.startService(new Intent(context, FocusTriggerService.class));
        applySavedEqualizer(context);
        if (ProjectionSettings.getAutoKeystone(context)) {
            AutoKeystoneService.start(context);
        }
    }

    /**
     * The audio server forgets attached effects on reboot, so re-apply the
     * equalizer preset the user picked.
     */
    private static void applySavedEqualizer(Context context) {
        String preset = ProjectionSettings.getEqPreset(context);
        int[] gains = EQControlWrapper.resolveGains(preset,
                ProjectionSettings.getEqBands(context));
        new Thread(() -> EQControlWrapper.apply(gains), "equalizer-boot").start();
    }
}
