//
// SPDX-License-Identifier: Apache-2.0
//
// Thin Java binding for the stock LG/Hysd keystone library
// (libduRYXtp.so). The class and package names must match the JNI
// symbols exported by the library (Java_com_hysd_vafocus_duRYXtp_*).
//

package com.hysd.vafocus;

public final class duRYXtp {
    static {
        System.loadLibrary("duRYXtp");
    }

    private duRYXtp() {}

    /**
     * Maps the projector attitude to keystone corner values.
     *
     * @param duR rotation angle in degrees (pitch around X)
     * @param duY vertical angle in degrees
     * @param gsX X angle from the accelerometer in degrees
     * @param gsY Y angle from the accelerometer in degrees
     * @param width panel width in pixels
     * @param height panel height in pixels
     * @param obstacleEnable obstacle detection flag (0 disables)
     * @param zoomScale zoom scale
     * @return eight corner values (stock convention), or null
     */
    public static native int[] getRYXRatiomapDate(float duR, float duY, float gsX,
                                                  float gsY, int width, int height,
                                                  int obstacleEnable, int zoomScale);

    /** Stock camera/keystone subsystem init. */
    public static native int openInit(int mode);

    /** Accelerometer vector to the three stock angles (degrees). */
    public static native float[] getGsensorDu(int x, int y, int z);
}
