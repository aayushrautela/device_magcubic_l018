//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection.focus;

import android.content.Context;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;

import org.lineageos.projection.R;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

/**
 * Owns the temporary full-screen autofocus pattern used by the stock L018
 * autofocus service.
 *
 * <p>This is intentionally only the display handover. Motor and camera
 * lifetime belong to the autofocus controller so that every failure path can
 * restore the overlay independently.
 */
public final class FocusPatternOverlay implements AutoCloseable {
    // This is the value used by the stock app for its privileged overlay.
    private static final int STOCK_OVERLAY_TYPE = 2038;

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private final WindowManager mWindowManager;
    private final ImageView mPatternView;
    private boolean mShown;

    private FocusPatternOverlay(WindowManager windowManager, ImageView patternView) {
        mWindowManager = windowManager;
        mPatternView = patternView;
        mShown = true;
    }

    /**
     * Shows the exact L018 stock autofocus pattern at the physical display
     * size. WindowManager operations are marshalled to the main thread because
     * callers will normally start autofocus from a worker.
     */
    public static FocusPatternOverlay show(Context context) {
        if (context == null) throw new IllegalArgumentException("context is null");
        return runOnMain(() -> {
            Context appContext = context.getApplicationContext();
            WindowManager windowManager = (WindowManager) appContext.getSystemService(
                    Context.WINDOW_SERVICE);
            if (windowManager == null) {
                throw new IllegalStateException("WindowManager is unavailable");
            }

            DisplayMetrics metrics = new DisplayMetrics();
            windowManager.getDefaultDisplay().getMetrics(metrics);
            if (metrics.widthPixels <= 0 || metrics.heightPixels <= 0) {
                throw new IllegalStateException("Invalid display dimensions");
            }

            ImageView patternView = new ImageView(appContext);
            patternView.setImageResource(R.drawable.bg_auto_focus);
            patternView.setScaleType(ImageView.ScaleType.FIT_XY);
            patternView.setFocusable(false);
            patternView.setClickable(false);

            WindowManager.LayoutParams params = new WindowManager.LayoutParams();
            params.type = STOCK_OVERLAY_TYPE;
            params.format = PixelFormat.RGBA_8888;
            params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            params.gravity = Gravity.CENTER;
            params.width = metrics.widthPixels;
            params.height = metrics.heightPixels;
            params.setTitle("Projection autofocus pattern");

            windowManager.addView(patternView, params);
            return new FocusPatternOverlay(windowManager, patternView);
        });
    }

    /**
     * Restores the stock white transition frame and removes the overlay.
     * This method is idempotent after a successful removal.
     */
    @Override
    public void close() {
        runOnMain(() -> {
            if (!mShown) return null;
            mPatternView.setImageResource(R.drawable.bg_black_for_ani);
            mWindowManager.removeView(mPatternView);
            mShown = false;
            return null;
        });
    }

    private static <T> T runOnMain(Callable<T> callable) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            try {
                return callable.call();
            } catch (Exception e) {
                throw asRuntime(e);
            }
        }

        FutureTask<T> task = new FutureTask<>(callable);
        if (!MAIN_HANDLER.post(task)) {
            throw new IllegalStateException("Main thread is unavailable");
        }
        try {
            return task.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted waiting for display overlay", e);
        } catch (ExecutionException e) {
            throw asRuntime(e.getCause());
        }
    }

    private static RuntimeException asRuntime(Throwable throwable) {
        if (throwable instanceof RuntimeException) {
            return (RuntimeException) throwable;
        }
        if (throwable instanceof Error) {
            throw (Error) throwable;
        }
        return new IllegalStateException(throwable);
    }
}
