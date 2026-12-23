//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection.focus;

import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.os.SystemProperties;
import android.os.UEventObserver;
import android.util.Log;

import java.io.File;

/**
 * Owns the stock projector-motion trigger inside ProjectionParts.
 *
 * <p>The stock ROM places this policy in PhoneWindowManager and eventually
 * starts its autofocus service through an anti-shake property. This service
 * keeps the event source and policy in the ProjectionParts process, but
 * dispatches the same autofocus work through an explicit service intent.
 */
public final class FocusTriggerService extends android.app.Service {
    private static final String TAG = "ProjectionFocusTrigger";

    public static final String ACTION_FOCUS_FINISHED =
            "org.lineageos.projection.focus.action.FOCUS_FINISHED";
    public static final String EXTRA_FOCUS_RESULT =
            "org.lineageos.projection.focus.extra.RESULT";

    private static final String PROJECTOR_UEVENT_PATH =
            "/sys/devices/platform/prj343x/uevent";
    private static final String PROJECTOR_DEVPATH =
            "DEVPATH=/devices/platform/prj343x";
    private static final String BOOT_ANIMATION_PROPERTY = "init.svc.bootanim";
    private static final String SCREEN_OFF_PROPERTY = "persist.screenoff.enable";
    private static final String SCREEN_SAVER_PROPERTY = "htc.screensave.running";
    private static final String FOCUS_UP_DOWN_PROPERTY = "persist.sys.focusupdn";
    private static final String AUTO_KEYSTONE_PROPERTY = "persist.sys.tpryauto";
    private static final String KEYSTONE_DELAY_PROPERTY = "persist.sys.keystonedelay";
    private static final String FOCUS_TRIGGER_ANGLE_PROPERTY =
            "persist.sys.focus_trig_angle";
    private static final String PRE_ANGLE_PROPERTY = "persist.sys.pre_angle";
    private static final String ANGLE_DIFF_PROPERTY = "persist.sys.diff_value";
    private static final String VAFOCUS_PROPERTY = "persist.sys.vafocus";
    private static final String RUN_END_PROPERTY = "hotack.vaf.runend";

    private static final long OBSERVER_RETRY_MS = 2000;
    private static final long BOOT_RETRY_MS = 500;

    private HandlerThread mThread;
    private Handler mHandler;
    private boolean mObserving;
    private int mPreviousAngle;
    private boolean mHavePreviousAngle;

    private final Runnable mObserverRetry = this::registerProjectorObserver;
    private final Runnable mDelayedFocus = this::dispatchAutofocus;

    private final UEventObserver mProjectorObserver = new UEventObserver() {
        @Override
        public void onUEvent(UEvent event) {
            final String xsnd = event.get("XSND");
            final String sway = event.get("SWAY");
            final String angle = event.get("ANGLE");
            mHandler.post(() -> handleUEvent(xsnd, sway, angle));
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        mThread = new HandlerThread("projection-focus-trigger");
        mThread.start();
        mHandler = new Handler(mThread.getLooper());
        mPreviousAngle = SystemProperties.getInt(PRE_ANGLE_PROPERTY, 0);
        mHavePreviousAngle = true;
        registerProjectorObserver();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_FOCUS_FINISHED.equals(intent.getAction())) {
            String result = intent.getStringExtra(EXTRA_FOCUS_RESULT);
            mHandler.post(() -> onFocusFinished(result));
        }
        return START_STICKY;
    }

    @Override
    public android.os.IBinder onBind(Intent intent) {
        return null;
    }

    private void registerProjectorObserver() {
        if (mObserving) return;
        if (!new File(PROJECTOR_UEVENT_PATH).exists()) {
            Log.w(TAG, "projector uevent node is absent; retrying");
            mHandler.removeCallbacks(mObserverRetry);
            mHandler.postDelayed(mObserverRetry, OBSERVER_RETRY_MS);
            return;
        }
        try {
            mProjectorObserver.startObserving(PROJECTOR_DEVPATH);
            mObserving = true;
            Log.i(TAG, "observing " + PROJECTOR_DEVPATH);
        } catch (RuntimeException e) {
            Log.e(TAG, "cannot observe projector events", e);
            mHandler.postDelayed(mObserverRetry, OBSERVER_RETRY_MS);
        }
    }

    private void handleUEvent(String xsnd, String sway, String angle) {
        if (isScreenOff()) {
            Log.i(TAG, "ignoring projector event while screen is off");
            return;
        }

        // Stock stores XSND but does not use it to start focus or keystone.
        if (xsnd != null && !xsnd.isEmpty()) {
            return;
        }

        if (sway != null && !sway.isEmpty()) {
            handleSway();
            return;
        }

        if (angle != null && !angle.isEmpty()) {
            handleAngle(angle);
        }
    }

    private void handleSway() {
        boolean focusUpDown = "1".equals(
                SystemProperties.get(FOCUS_UP_DOWN_PROPERTY, "0"));
        if (!"1".equals(SystemProperties.get(VAFOCUS_PROPERTY, "0"))) {
            return;
        }

        boolean autoKeystone = "1".equals(
                SystemProperties.get(AUTO_KEYSTONE_PROPERTY, "1"));
        int keystoneDelay = SystemProperties.getInt(
                KEYSTONE_DELAY_PROPERTY, FocusTriggerPolicy.DEFAULT_KEYSTONE_DELAY_MS);
        long delay = FocusTriggerPolicy.swayFocusDelay(
                focusUpDown, autoKeystone, keystoneDelay);
        scheduleAutofocus(delay);
    }

    private void handleAngle(String rawAngle) {
        // ANGLE is the stock auto-keystone path and is only active when the
        // focus-up/down feature is enabled.
        if (!"1".equals(SystemProperties.get(FOCUS_UP_DOWN_PROPERTY, "0"))) {
            return;
        }
        if ("1".equals(SystemProperties.get(RUN_END_PROPERTY, "0"))) {
            return;
        }

        int angle = FocusTriggerPolicy.parseAngle(rawAngle, mPreviousAngle);
        int previous = mHavePreviousAngle ? mPreviousAngle : angle;
        mPreviousAngle = angle;
        mHavePreviousAngle = true;
        try {
            SystemProperties.set(PRE_ANGLE_PROPERTY, Integer.toString(angle));
        } catch (RuntimeException e) {
            Log.w(TAG, "unable to store the last projector angle", e);
        }

        int diff = SystemProperties.getInt(
                ANGLE_DIFF_PROPERTY, FocusTriggerPolicy.DEFAULT_ANGLE_DIFF);
        if (!FocusTriggerPolicy.angleMovedEnough(previous, angle, diff)) {
            return;
        }

        // This is the future auto-keystone hook. Keeping the threshold and
        // state here means correction can be added without changing the
        // projector event source or autofocus ownership.
        boolean shouldFocus = FocusTriggerPolicy.angleShouldFocus(
                previous, angle,
                SystemProperties.getInt(FOCUS_TRIGGER_ANGLE_PROPERTY,
                        FocusTriggerPolicy.DEFAULT_FOCUS_TRIGGER_ANGLE));
        if (shouldFocus) {
            scheduleAutofocus(FocusTriggerPolicy.ANGLE_FOCUS_DELAY_MS);
        }
    }

    private void scheduleAutofocus(long delayMs) {
        mHandler.removeCallbacks(mDelayedFocus);
        mHandler.postDelayed(mDelayedFocus, Math.max(0, delayMs));
    }

    private void dispatchAutofocus() {
        if (!"stopped".equals(SystemProperties.get(BOOT_ANIMATION_PROPERTY, "stopped"))) {
            mHandler.postDelayed(mDelayedFocus, BOOT_RETRY_MS);
            return;
        }
        if (FocusCoordinator.isRunning(this)) {
            Log.i(TAG, "autofocus is already running");
            return;
        }

        Intent intent = new Intent(this, FocusAutofocusService.class)
                .setAction(FocusAutofocusService.ACTION_START);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent);
            } else {
                startService(intent);
            }
            Log.i(TAG, "autofocus dispatched");
        } catch (RuntimeException e) {
            Log.e(TAG, "unable to dispatch autofocus", e);
        }
    }

    private boolean isScreenOff() {
        if ("1".equals(SystemProperties.get(SCREEN_OFF_PROPERTY, "0"))
                || "1".equals(SystemProperties.get(SCREEN_SAVER_PROPERTY, "0"))) {
            return true;
        }
        PowerManager power = getSystemService(PowerManager.class);
        return power != null && !power.isInteractive();
    }

    private void onFocusFinished(String result) {
        // Reserved for AutoKeystoneController. Focus completion is delivered
        // explicitly so the future correction phase can be ordered after the
        // camera/motor service has released its resources.
        Log.i(TAG, "autofocus finished: " + result);
    }

    @Override
    public void onDestroy() {
        if (mHandler != null) {
            mHandler.removeCallbacksAndMessages(null);
        }
        if (mObserving) {
            mProjectorObserver.stopObserving();
            mObserving = false;
        }
        if (mThread != null) {
            mThread.quitSafely();
        }
        super.onDestroy();
    }
}
