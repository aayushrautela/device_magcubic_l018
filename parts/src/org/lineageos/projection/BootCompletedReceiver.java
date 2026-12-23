//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import org.lineageos.projection.keystone.AutoKeystoneService;
import org.lineageos.projection.keystone.KeystoneController;
import org.lineageos.projection.rotation.RotationController;

public class BootCompletedReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        RotationController.apply(ProjectionSettings.getOrientation(context));
        KeystoneController.applySaved(context);
        if (ProjectionSettings.getAutoKeystone(context)) {
            AutoKeystoneService.start(context);
        }
    }
}
