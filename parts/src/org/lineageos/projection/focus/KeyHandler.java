//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection.focus;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import android.view.KeyEvent;

import com.android.internal.os.DeviceKeyHandler;

import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public class KeyHandler implements DeviceKeyHandler {
    private static final String TAG = "ProjectionKeyHandler";

    private static final String NODE = "/sys/devices/platform/motor_ctr/motor_ctrl";
    private static final long HOLD_DELAY_MS = 400;
    private static final long REPEAT_MS = 50;

    private static final int UP_TAP = 0x801, UP_HOLD = 0x882;
    private static final int DOWN_TAP = 0x901, DOWN_HOLD = 0x982;

    private final Handler mWorker;
    private final Context mContext;
    private volatile int mHoldValue;   // 0 = idle

    private final Runnable mRepeat = new Runnable() {
        @Override
        public void run() {
            int v = mHoldValue;
            if (v == 0) return;
            if (FocusCoordinator.isRunning(mContext)) {
                mHoldValue = 0;
                return;
            }
            write(v);
            mWorker.postDelayed(this, REPEAT_MS);
        }
    };

    public KeyHandler(Context context) {
        mContext = context;
        HandlerThread thread = new HandlerThread("projection-focus");
        thread.start();
        mWorker = new Handler(thread.getLooper());
    }

    @Override
    public KeyEvent handleKeyEvent(KeyEvent event) {
        final int tap, hold;
        switch (event.getKeyCode()) {
            case KeyEvent.KEYCODE_BUTTON_15:
                tap = UP_TAP;
                hold = UP_HOLD;
                break;
            case KeyEvent.KEYCODE_BUTTON_16:
                tap = DOWN_TAP;
                hold = DOWN_HOLD;
                break;
            default:
                return event;   // not ours, pass through
        }

        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            if (event.getRepeatCount() == 0) {
                if (FocusCoordinator.isRunning(mContext)) {
                    // Let the autofocus search stop and release the motor;
                    // this press is consumed as the cancel gesture.
                    FocusCoordinator.requestCancel(mContext);
                    mHoldValue = 0;
                    mWorker.removeCallbacks(mRepeat);
                    return null;
                }
                mHoldValue = hold;
                mWorker.removeCallbacks(mRepeat);
                mWorker.post(() -> write(tap));
                mWorker.postDelayed(mRepeat, HOLD_DELAY_MS);
            }
        } else if (event.getAction() == KeyEvent.ACTION_UP && mHoldValue == hold) {
            mHoldValue = 0;
            mWorker.removeCallbacks(mRepeat);
        }
        return null;   // consumed
    }

    private void write(int value) {
        try (FileOutputStream out = new FileOutputStream(NODE)) {
            out.write((value + "\n").getBytes(StandardCharsets.US_ASCII));
        } catch (IOException e) {
            Log.w(TAG, "write " + value + " failed", e);
        }
    }
}
