//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection.focus;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.util.Log;

import org.lineageos.projection.R;

/**
 * Owns one complete autofocus run.
 *
 * <p>FocusTriggerService starts this service after the stock-compatible
 * projector-motion policy has accepted an event. All hardware and display
 * ownership is kept on one worker thread so cleanup cannot race a camera
 * callback.
 */
public final class FocusAutofocusService extends Service {
    private static final String TAG = "ProjectionAutofocus";

    public static final String ACTION_START =
            "org.lineageos.projection.focus.action.START";
    public static final String ACTION_CANCEL =
            "org.lineageos.projection.focus.action.CANCEL";
    public static final String EXTRA_FOCUS_RESULT =
            "org.lineageos.projection.focus.extra.RESULT";

    private static final int NOTIFICATION_ID = 0x4c18;
    private static final String NOTIFICATION_CHANNEL = "projection_autofocus";
    private static final long WATCHDOG_INTERVAL_MS = 250;

    private HandlerThread mThread;
    private Handler mWorker;
    private boolean mRunActive;

    private FocusPatternOverlay mPattern;
    private FocusCameraAdapter mCamera;
    private FocusMotor mMotor;
    private FocusSearch mSearch;

    private final FocusCameraAdapter.Listener mCameraListener =
            new FocusCameraAdapter.Listener() {
                @Override
                public void onFocusScore(long rawScore, long normalizedScore) {
                    postToWorker(() -> onCameraScore(normalizedScore));
                }

                @Override
                public void onError(String message, Throwable cause) {
                    postToWorker(() -> onCameraError(message, cause));
                }
            };

    private final FocusSearch.Listener mSearchListener = new FocusSearch.Listener() {
        @Override
        public void onStateChanged(FocusSearch.State state) {
            Log.d(TAG, "state=" + state);
        }

        @Override
        public void onFinished(FocusSearch.Result result) {
            // FocusSearch has already flushed once. finishRun() repeats the
            // stop defensively and owns all other resources.
            finishRun(result);
        }
    };

    private final Runnable mWatchdog = new Runnable() {
        @Override
        public void run() {
            if (!mRunActive || mSearch == null) return;
            if (FocusCoordinator.consumeCancel(FocusAutofocusService.this)) {
                mSearch.cancel();
                return;
            }
            mSearch.checkTimeout();
            if (mRunActive) mWorker.postDelayed(this, WATCHDOG_INTERVAL_MS);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        mThread = new HandlerThread("projection-autofocus");
        mThread.start();
        mWorker = new Handler(mThread.getLooper());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_CANCEL.equals(action)) {
            postToWorker(this::cancelRun);
        } else {
            postToWorker(this::startRun);
        }
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void startRun() {
        if (mRunActive) return;
        if (FocusCoordinator.isRunning(this)) {
            Log.w(TAG, "autofocus already owns the motor");
            return;
        }

        FocusCoordinator.consumeCancel(this);
        mRunActive = true;
        FocusCoordinator.setRunning(this, true);
        try {
            startForegroundNotification();

            // This is the same full-screen overlay used by the stock
            // com.hysd.vafocus service. It must be installed before camera
            // warm-up so the camera sees the known target.
            mPattern = FocusPatternOverlay.show(this);
            mMotor = new SysfsFocusMotor();
            mSearch = new FocusSearch(
                    mMotor,
                    FocusSearch.Config.l018(),
                    () -> System.nanoTime() / 1_000_000L,
                    mSearchListener);

            mSearch.start();
            if (!mRunActive || mSearch.isFinished()) return;

            mCamera = new FocusCameraAdapter(mCameraListener);
            mCamera.start();
            mWorker.post(mWatchdog);
        } catch (RuntimeException e) {
            Log.e(TAG, "autofocus setup failed", e);
            if (mSearch != null && !mSearch.isFinished()) {
                mSearch.abort(FocusSearch.Result.ERROR);
            } else {
                finishRun(FocusSearch.Result.ERROR);
            }
        }
    }

    private void onCameraScore(long normalizedScore) {
        if (!mRunActive || mSearch == null) return;
        if (FocusCoordinator.consumeCancel(this)) {
            mSearch.cancel();
            return;
        }
        mSearch.onScore(normalizedScore);
    }

    private void onCameraError(String message, Throwable cause) {
        if (!mRunActive || mSearch == null) return;
        Log.e(TAG, message, cause);
        mSearch.abort(FocusSearch.Result.ERROR);
    }

    private void cancelRun() {
        if (!mRunActive) {
            stopSelf();
            return;
        }
        if (mSearch != null && !mSearch.isFinished()) {
            mSearch.cancel();
        } else {
            finishRun(FocusSearch.Result.CANCELLED);
        }
    }

    /**
     * Releases resources in a fixed order. This method always clears the
     * cross-process running flag, even if one individual cleanup operation
     * fails.
     */
    private void finishRun(FocusSearch.Result result) {
        if (!mRunActive) return;
        mRunActive = false;
        mWorker.removeCallbacks(mWatchdog);

        FocusCameraAdapter camera = mCamera;
        mCamera = null;
        if (camera != null) {
            try {
                camera.close();
            } catch (RuntimeException e) {
                Log.e(TAG, "camera cleanup failed", e);
            }
        }

        FocusMotor motor = mMotor;
        mMotor = null;
        if (motor != null) {
            try {
                motor.flush();
            } catch (RuntimeException e) {
                Log.e(TAG, "motor cleanup failed", e);
            }
        }

        FocusPatternOverlay pattern = mPattern;
        mPattern = null;
        if (pattern != null) {
            try {
                pattern.close();
            } catch (RuntimeException e) {
                Log.e(TAG, "pattern cleanup failed", e);
            }
        }

        mSearch = null;
        FocusCoordinator.setRunning(this, false);
        notifyTriggerFinished(result);
        stopForeground(true);
        Log.i(TAG, "autofocus finished: " + result);
        stopSelf();
    }

    private void notifyTriggerFinished(FocusSearch.Result result) {
        Intent intent = new Intent(this, FocusTriggerService.class)
                .setAction(FocusTriggerService.ACTION_FOCUS_FINISHED)
                .putExtra(FocusTriggerService.EXTRA_FOCUS_RESULT, result.toString());
        try {
            startService(intent);
        } catch (RuntimeException e) {
            Log.w(TAG, "unable to notify focus trigger", e);
        }
    }

    private void startForegroundNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                NotificationChannel channel = new NotificationChannel(
                        NOTIFICATION_CHANNEL,
                        "Projection autofocus",
                        NotificationManager.IMPORTANCE_LOW);
                manager.createNotificationChannel(channel);
            }
        }

        Notification notification;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notification = new Notification.Builder(this, NOTIFICATION_CHANNEL)
                    .setSmallIcon(R.mipmap.projection_icon)
                    .setContentTitle("Autofocusing")
                    .setContentText("Adjusting projection focus")
                    .setOngoing(true)
                    .build();
        } else {
            notification = new Notification.Builder(this)
                    .setSmallIcon(R.mipmap.projection_icon)
                    .setContentTitle("Autofocusing")
                    .setContentText("Adjusting projection focus")
                    .setOngoing(true)
                    .build();
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private void postToWorker(Runnable runnable) {
        if (mWorker == null || !mWorker.post(runnable)) {
            Log.w(TAG, "autofocus worker is unavailable");
        }
    }

    @Override
    public void onDestroy() {
        if (mWorker != null) {
            mWorker.post(this::cancelRun);
            mThread.quitSafely();
        }
        super.onDestroy();
    }
}
