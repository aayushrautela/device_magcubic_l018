//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection.focus;

import android.content.ContentResolver;
import android.content.Context;
import android.provider.Settings;

/**
 * Cross-process handshake between the ProjectionParts autofocus service and
 * the manual focus keys handled in system_server by {@link KeyHandler}.
 *
 * <p>Settings.Global is used instead of a custom system property so no extra
 * property context is needed on this device. The keys are plain integers:
 * {@code running=1} while an automatic search owns the motor and
 * {@code cancel=1} asks that search to stop before the next manual move.
 */
public final class FocusCoordinator {
    public static final String SETTING_RUNNING = "projection_autofocus_running";
    public static final String SETTING_CANCEL = "projection_autofocus_cancel";

    private FocusCoordinator() {}

    public static boolean isRunning(Context context) {
        try {
            return Settings.Global.getInt(context.getContentResolver(),
                    SETTING_RUNNING, 0) != 0;
        } catch (RuntimeException e) {
            return false;
        }
    }

    public static void setRunning(Context context, boolean running) {
        try {
            Settings.Global.putInt(context.getContentResolver(),
                    SETTING_RUNNING, running ? 1 : 0);
        } catch (RuntimeException e) {
            // Settings may be unavailable during early boot; the caller's
            // search still runs, only manual-key coordination is lost.
        }
    }

    public static void requestCancel(Context context) {
        try {
            Settings.Global.putInt(context.getContentResolver(), SETTING_CANCEL, 1);
        } catch (RuntimeException e) {
            // Ignore; see setRunning.
        }
    }

    public static boolean consumeCancel(Context context) {
        ContentResolver resolver = context.getContentResolver();
        try {
            boolean requested = Settings.Global.getInt(resolver, SETTING_CANCEL, 0) != 0;
            if (requested) {
                Settings.Global.putInt(resolver, SETTING_CANCEL, 0);
            }
            return requested;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
