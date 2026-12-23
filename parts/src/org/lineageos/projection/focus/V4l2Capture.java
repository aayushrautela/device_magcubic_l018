//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection.focus;

/** Minimal native V4L2 MMAP capture interface for the internal UVC camera. */
final class V4l2Capture {
    static {
        System.loadLibrary("projection_v4l2");
    }

    private V4l2Capture() {}

    static native boolean canOpen(String path);
    static native long open(String path);
    static native boolean setExposure(long handle, int exposure);
    static native byte[] readLuma(long handle);
    static native void close(long handle);
}
