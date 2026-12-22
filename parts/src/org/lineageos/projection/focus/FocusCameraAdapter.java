//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection.focus;

import android.os.Handler;
import android.os.HandlerThread;

import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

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

    private final Listener mListener;
    private final HandlerThread mThread = new HandlerThread("projection-v4l2");
    private final Handler mHandler;
    private long mCapture;
    private long mDivisor;
    private boolean mRunning;
    private boolean mClosed;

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
                mRunning = true;
                mHandler.post(mReadFrame);
            } catch (IOException | SecurityException e) {
                reportError("Unable to enumerate V4L2 camera", e);
            }
        });
    }

    private final Runnable mReadFrame = new Runnable() {
        @Override
        public void run() {
            if (!mRunning || mClosed) return;
            try {
                byte[] luma = V4l2Capture.readLuma(mCapture);
                if (luma == null) throw new IOException("V4L2 frame dequeue failed");
                long score = FocusMetric.sharpnessSum(
                        luma, FocusMetric.Window.CENTER, 3);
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
            Path nameFile = entry.resolve("name");
            if (!Files.isReadable(nameFile)) continue;
            String name = Files.readString(nameFile).trim().toLowerCase();
            if (name.contains("hysd-vaf02") || name.contains("hd camera")) {
                String node = "/dev/" + entry.getFileName();
                if (V4l2Capture.canOpen(node)) return node;
            }
        }
        return null;
    }

    private void stopCapture() {
        mRunning = false;
        if (mCapture != 0) {
            V4l2Capture.close(mCapture);
            mCapture = 0;
        }
    }

    private void reportError(String message, Throwable cause) {
        mListener.onError(message, cause);
    }

    @Override
    public void close() {
        mHandler.post(() -> {
            if (mClosed) return;
            mClosed = true;
            mHandler.removeCallbacks(mReadFrame);
            stopCapture();
            mThread.quitSafely();
        });
    }
}
