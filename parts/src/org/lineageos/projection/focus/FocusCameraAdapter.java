//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection.focus;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;

import java.io.Closeable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

/**
 * Direct V4L2 frame source for the built-in UVC camera. Capture is deliberately
 * separate from motor control; callers must provide the projected focus target.
 */
public final class FocusCameraAdapter implements Closeable {
    public interface Listener {
        void onFocusScore(long rawScore, long normalizedScore);
        void onError(String message, Throwable cause);
    }

    private static final Path VIDEO_CLASS = Path.of("/sys/class/video4linux");
    private static final int FRAME_INTERVAL_MS = 100;
    private static final String L018_USB_VENDOR = "0bda";
    private static final String L018_USB_PRODUCT = "5803";
    // camprjspe.ini: the L018 0bda:5803 low-light default exposure.
    private static final int L018_DEFAULT_EXPOSURE = 160;

    private final Listener mListener;
    private final HandlerThread mThread = new HandlerThread("projection-v4l2");
    private final Handler mHandler;
    private long mCapture;
    private long mDivisor;
    private boolean mRunning;
    private volatile boolean mClosed;

    public FocusCameraAdapter(Listener listener) {
        if (listener == null) throw new NullPointerException("listener");
        mListener = listener;
        mThread.start();
        mHandler = new Handler(mThread.getLooper());
    }

    public void start() {
        mHandler.post(() -> {
            if (mClosed || mRunning) return;
            try {
                mDivisor = 0;
                String device = findCaptureNode();
                if (device == null) {
                    reportError("No HYSD V4L2 capture node found", null);
                    return;
                }
                mCapture = V4l2Capture.open(device);
                if (mCapture == 0) {
                    reportError("Could not open " + device + " as 640x480 YUYV", null);
                    return;
                }
                // This is also what wakes the stock camera from its initial
                // black-frame state. Unsupported controls are non-fatal:
                // the stream may still provide usable frames at its default.
                V4l2Capture.setExposure(mCapture, L018_DEFAULT_EXPOSURE);
                mRunning = true;
                mHandler.post(mReadFrame);
            } catch (IOException | RuntimeException e) {
                stopCapture();
                reportError("Unable to enumerate V4L2 camera", e);
            }
        });
    }

    private final Runnable mReadFrame = new Runnable() {
        @Override
        public void run() {
            if (!mRunning || mClosed) return;
            try {
                byte[] first = V4l2Capture.readLuma(mCapture);
                byte[] second = V4l2Capture.readLuma(mCapture);
                if (first == null || second == null) {
                    stopCapture();
                    reportError("V4L2 frame dequeue failed", null);
                    return;
                }
                if (!FocusMetric.hasUsablePicture(first)
                        || !FocusMetric.hasUsablePicture(second)) {
                    mListener.onFocusScore(0, 0);
                    mHandler.postDelayed(this, FRAME_INTERVAL_MS);
                    return;
                }
                long firstScore = FocusMetric.sharpnessSum(
                        first, FocusMetric.Window.CENTER, 3);
                long secondScore = FocusMetric.sharpnessSum(
                        second, FocusMetric.Window.CENTER, 3);
                long score = (firstScore + secondScore) / 2;
                if (mDivisor == 0) mDivisor = FocusMetric.pickDivisor(score);
                mListener.onFocusScore(score, score / mDivisor);
                mHandler.postDelayed(this, FRAME_INTERVAL_MS);
            } catch (RuntimeException e) {
                stopCapture();
                reportError("V4L2 frame processing failed", e);
            }
        }
    };

    private static String findCaptureNode() throws IOException {
        if (!Files.isDirectory(VIDEO_CLASS)) return null;
        List<Path> entries = new ArrayList<>();
        try (var paths = Files.list(VIDEO_CLASS)) {
            paths.filter(p -> p.getFileName().toString().startsWith("video"))
                    .forEach(entries::add);
        }
        entries.sort(Comparator.comparing(Path::toString));
        for (Path entry : entries) {
            String node = "/dev/" + entry.getFileName();
            if (isL018UsbCamera(entry) && V4l2Capture.canOpen(node)) return node;
        }

        String fallback = null;
        for (Path entry : entries) {
            Path nameFile = entry.resolve("name");
            if (!Files.isReadable(nameFile)) continue;
            String name = new String(Files.readAllBytes(nameFile), StandardCharsets.UTF_8)
                    .trim().toLowerCase();
            if (name.contains("hysd-vaf02") || name.contains("hd camera")) {
                String node = "/dev/" + entry.getFileName();
                if (V4l2Capture.canOpen(node)) return node;
                if (fallback == null) fallback = node;
            }
        }
        // Some kernels do not expose the UVC parent identifiers through the
        // class symlink. Preserve the known-name fallback, but prefer the
        // exact L018 VID/PID whenever it is available.
        if (fallback != null && V4l2Capture.canOpen(fallback)) return fallback;
        return null;
    }

    private static boolean isL018UsbCamera(Path videoEntry) {
        Path current = videoEntry.resolve("device");
        try {
            current = current.toRealPath();
        } catch (IOException ignored) {
            // Keep the class path and try the normal parent walk below.
        }
        for (int i = 0; i < 8 && current != null; i++) {
            try {
                String vendor = new String(Files.readAllBytes(current.resolve("idVendor")),
                        StandardCharsets.UTF_8).trim();
                String product = new String(Files.readAllBytes(current.resolve("idProduct")),
                        StandardCharsets.UTF_8).trim();
                if (L018_USB_VENDOR.equalsIgnoreCase(vendor)
                        && L018_USB_PRODUCT.equalsIgnoreCase(product)) {
                    return true;
                }
            } catch (IOException ignored) {
                // Walk up through the USB/UVC parent chain.
            }
            current = current.getParent();
        }
        return false;
    }

    private void stopCapture() {
        mRunning = false;
        if (mCapture != 0) {
            V4l2Capture.close(mCapture);
            mCapture = 0;
        }
        mDivisor = 0;
    }

    private void reportError(String message, Throwable cause) {
        mListener.onError(message, cause);
    }

    @Override
    public void close() {
        if (mClosed) return;
        Runnable cleanup = () -> {
            if (mClosed) return;
            mClosed = true;
            mHandler.removeCallbacks(mReadFrame);
            stopCapture();
            mThread.quitSafely();
        };
        if (Looper.myLooper() == mThread.getLooper()) {
            cleanup.run();
            return;
        }
        FutureTask<Void> task = new FutureTask<>(() -> {
            cleanup.run();
            return null;
        });
        if (!mHandler.post(task)) {
            mClosed = true;
            mThread.quitSafely();
            return;
        }
        try {
            task.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            mThread.quitSafely();
        } catch (ExecutionException e) {
            mThread.quitSafely();
            throw new IllegalStateException("Unable to close V4L2 capture", e.getCause());
        }
    }
}
