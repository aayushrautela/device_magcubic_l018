//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection.keystone;

/**
 * Geometry for auto-keystone, ported from the stock L018 firmware.
 *
 * <p>The warp corners are computed by the stock native library libduRYXtp.so
 * (draw_ret_map_point): the accelerometer attitude is turned into a 3D rotation,
 * the four panel corners are projected through a virtual image plane, the
 * largest axis-aligned rectangle of the panel aspect that fits inside the
 * projected quad is searched, and its corners are projected back to panel
 * pixels.
 *
 * <p>Pure Java on purpose: no Android dependencies, so it can be exercised by a
 * plain JVM test against values captured from the stock library.
 */
public final class AutoKeystoneMath {

    /** tan(half horizontal fov) with the stock built-in defaults (reset_TouSheB). */
    public static final float DEFAULT_TAN_LR_V = 0.36371600f;
    /** tan(half vertical fov) with the stock built-in defaults (reset_TouSheB). */
    public static final float DEFAULT_TAN_HP_V = 0.20353144f;

    /** Focal length of the stock projection (gfdd). */
    private static final float FOCAL = 1500.0f;
    /** Pi as the stock trig wrappers spell it. */
    private static final double PI = 3.1415926;
    /** Radians to degrees as the stock acos wrapper spells it. */
    private static final double RAD_TO_DEG = 57.29578;

    private AutoKeystoneMath() {}

    /**
     * Port of the stock get_gsensor_du(I I I)[D.
     *
     * <p>Returns three direction angles in degrees. The stock code returns all
     * zeroes when any axis reads zero, and flips the second angle when Z is
     * negative.
     *
     * @param x accelerometer X
     * @param y accelerometer Y
     * @param z accelerometer Z
     * @return three angles, pitch-like value is index 1
     */
    public static double[] getGsensorDu(int x, int y, int z) {
        double[] out = new double[3];
        if (x == 0 || y == 0 || z == 0) {
            return out;
        }
        out[0] = Math.atan(x / Math.sqrt((double) (y * y + z * z))) * RAD_TO_DEG;
        out[1] = Math.atan(y / Math.sqrt((double) (x * x + z * z))) * RAD_TO_DEG;
        out[2] = Math.atan(z / Math.sqrt((double) (x * x + y * y))) * RAD_TO_DEG;
        if (z < 0) {
            out[1] = -out[1];
        }
        return out;
    }

    /**
     * Port of the stock changeAisxByPanel([I)[I, driven by persist.sys.panelvalue.
     *
     * <p>The returned array is reordered for the mounted panel orientation.
     */
    public static int[] changeAisxByPanel(int[] in, int panelValue) {
        int[] perm;
        switch (panelValue) {
            case 1:
                perm = new int[] {2, 3, 0, 1, 6, 7, 4, 5};
                break;
            case 2:
                perm = new int[] {6, 7, 4, 5, 2, 3, 0, 1};
                break;
            case 3:
                perm = new int[] {4, 5, 6, 7, 0, 1, 2, 3};
                break;
            default:
                return in.clone();
        }
        int[] out = new int[8];
        for (int i = 0; i < 8; i++) {
            out[i] = in[perm[i]];
        }
        return out;
    }

    /**
     * Port of libduRYXtp.so draw_ret_map_point (the geometry behind the Java
     * native method getRYXRatiomapDate).
     *
     * @param r  rotation angle R in degrees (second rotation argument)
     * @param y  rotation angle Y in degrees (first rotation argument)
     * @param x  rotation angle X in degrees (third rotation argument)
     * @param gsy accelerometer Y angle, replaces the computed Y angle when
     *            within (-60, 60)
     * @param width  panel width in pixels
     * @param height panel height in pixels
     * @param aspectMode 0 (or any other value) 16:9, 1 16:10, 2 4:3
     * @return eight panel values, TL x,y, TR x,y, BL x,y, BR x,y, with the
     *         stock mirroring applied
     */
    public static int[] mapCorners(float r, float y, float x, float gsy,
                                   int width, int height, int aspectMode) {
        return mapCorners(r, y, x, gsy, width, height, aspectMode,
                DEFAULT_TAN_LR_V, DEFAULT_TAN_HP_V);
    }

    /** Same as {@link #mapCorners(float, float, float, float, int, int, int)} with
     *  explicit projection tangents (they come from camprjspe.ini on a device). */
    public static int[] mapCorners(float r, float y, float x, float gsy,
                                   int width, int height, int aspectMode,
                                   float tanLr, float tanHp) {
        // Stage 0: attitude to two angles.
        double[] m = rotateZyx(y, r, x);
        double[] axis = mul(m, new double[] {0.0, 0.0, 1.0});
        double len = Math.sqrt(axis[0] * axis[0] + axis[1] * axis[1]
                + axis[2] * axis[2]);
        double duR = angleDeg(axis[0] / len);
        double duY = angleDeg(axis[1] / len);
        if (gsy > -60.0f && gsy < 60.0f) {
            duY = -(double) gsy;
        }

        // Stage 1: project the four corner rays of the virtual image plane.
        float xLr = FOCAL * tanLr;
        float yHp = FOCAL * tanHp;
        double ylo = -yHp;
        double[] m2 = rotateYxz(duY, duR, -x);
        float[] quad = new float[8];
        float[][] rays = {
                {xLr, yHp}, {-xLr, yHp}, {xLr, -yHp}, {-xLr, -yHp},
        };
        for (int i = 0; i < 4; i++) {
            double[] v = mul(m2, new double[] {rays[i][0], rays[i][1], FOCAL});
            float t = (float) (-(double) FOCAL / (float) v[2]);
            quad[i * 2] = (float) v[0] * t;
            quad[i * 2 + 1] = (float) v[1] * t;
        }

        // Stage 2: largest inscribed rectangle of the panel aspect.
        float[] rect = maxRect(quad, aspectMode);
        if (rect == null) {
            return new int[8];
        }

        // Stage 3: back-project the rectangle corners and map to pixels.
        double[] m3 = rotateZxy(-duY, -duR, x);
        float[] px = new float[4];
        float[] py = new float[4];
        float[][] pts = {
                {rect[0], rect[2]}, {rect[1], rect[2]},
                {rect[0], rect[3]}, {rect[1], rect[3]},
        };
        for (int i = 0; i < 4; i++) {
            double[] v = mul(m3, new double[] {-pts[i][0], -pts[i][1], FOCAL});
            float t = (float) (-(double) FOCAL / (float) v[2]);
            px[i] = (float) v[0] * t;
            py[i] = (float) v[1] * t;
        }

        int[] xi = new int[4];
        int[] yi = new int[4];
        for (int i = 0; i < 4; i++) {
            xi[i] = clamp((int) ((px[i] + xLr) * (float) width / (2.0f * xLr)),
                    0, width - 1);
            yi[i] = clamp((int) ((py[i] - (float) ylo) * (float) height
                    / (2.0f * yHp)), 0, height - 1);
        }

        return new int[] {
                xi[0], height - 1 - yi[0],
                width - 1 - xi[1], height - 1 - yi[1],
                xi[2], yi[2],
                width - 1 - xi[3], yi[3],
        };
    }

    /** acos wrapper: float acos, then degrees, NaN becomes 0. */
    private static double angleDeg(double v) {
        if (Double.isNaN(v)) {
            return 0.0;
        }
        float a = (float) Math.acos((float) Math.max(-1.0, Math.min(1.0, v)));
        return 90.0 - (double) a * RAD_TO_DEG;
    }

    /** Stock sinCall/cosCall: degrees to radians with its truncated pi. */
    private static double sinDeg(double deg) {
        return Math.sin(deg * PI / 180.0);
    }

    private static double cosDeg(double deg) {
        return Math.cos(deg * PI / 180.0);
    }

    /** Row-major 3x3 rotation Rz(c) * Ry(-b) * Rx(-a), like set_rotate_zyx. */
    static double[] rotateZyx(double a, double b, double c) {
        double[] rz = {cosDeg(c), -sinDeg(c), 0, sinDeg(c), cosDeg(c), 0, 0, 0, 1};
        double[] ry = {cosDeg(-b), 0, sinDeg(-b), 0, 1, 0, -sinDeg(-b), 0, cosDeg(-b)};
        double[] rx = {1, 0, 0, 0, cosDeg(-a), -sinDeg(-a), 0, sinDeg(-a), cosDeg(-a)};
        return matMul(rz, matMul(ry, rx));
    }

    /** Row-major 3x3 rotation Ry(-b) * Rx(-a) * Rz(c), like set_rotate_yxz. */
    static double[] rotateYxz(double a, double b, double c) {
        double[] ry = {cosDeg(-b), 0, sinDeg(-b), 0, 1, 0, -sinDeg(-b), 0, cosDeg(-b)};
        double[] rx = {1, 0, 0, 0, cosDeg(-a), -sinDeg(-a), 0, sinDeg(-a), cosDeg(-a)};
        double[] rz = {cosDeg(c), -sinDeg(c), 0, sinDeg(c), cosDeg(c), 0, 0, 0, 1};
        return matMul(ry, matMul(rx, rz));
    }

    /** Row-major 3x3 rotation Rz(c) * Rx(-a) * Ry(-b), like set_rotate_zxy. */
    static double[] rotateZxy(double a, double b, double c) {
        double[] rz = {cosDeg(c), -sinDeg(c), 0, sinDeg(c), cosDeg(c), 0, 0, 0, 1};
        double[] rx = {1, 0, 0, 0, cosDeg(-a), -sinDeg(-a), 0, sinDeg(-a), cosDeg(-a)};
        double[] ry = {cosDeg(-b), 0, sinDeg(-b), 0, 1, 0, -sinDeg(-b), 0, cosDeg(-b)};
        return matMul(rz, matMul(rx, ry));
    }

    private static double[] mul(double[] m, double[] v) {
        return new double[] {
                m[0] * v[0] + m[1] * v[1] + m[2] * v[2],
                m[3] * v[0] + m[4] * v[1] + m[5] * v[2],
                m[6] * v[0] + m[7] * v[1] + m[8] * v[2],
        };
    }

    private static double[] matMul(double[] a, double[] b) {
        double[] out = new double[9];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                out[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j]
                        + a[i * 3 + 2] * b[6 + j];
            }
        }
        return out;
    }

    /**
     * Largest axis-aligned rectangle with the selected aspect that fits in the
     * projected quad.
     *
     * @return left, right, bigY, smallY or null when nothing usable fits
     */
    static float[] maxRect(float[] quad, int aspectMode) {
        double aspect = aspectMode == 1 ? 16.0 / 10.0
                : aspectMode == 2 ? 4.0 / 3.0 : 16.0 / 9.0;
        // Put the four points in polygon order (they arrive as TL, TR, BL, BR).
        double cx0 = (quad[0] + quad[2] + quad[4] + quad[6]) / 4.0;
        double cy0 = (quad[1] + quad[3] + quad[5] + quad[7]) / 4.0;
        double[] poly = new double[8];
        Integer[] order = {0, 1, 2, 3};
        java.util.Arrays.sort(order, (i, j) -> Double.compare(
                Math.atan2(quad[i * 2 + 1] - cy0, quad[i * 2] - cx0),
                Math.atan2(quad[j * 2 + 1] - cy0, quad[j * 2] - cx0)));
        for (int i = 0; i < 4; i++) {
            poly[i * 2] = quad[order[i] * 2];
            poly[i * 2 + 1] = quad[order[i] * 2 + 1];
        }
        double minY = Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            minY = Math.min(minY, poly[i * 2 + 1]);
            maxY = Math.max(maxY, poly[i * 2 + 1]);
        }
        int row0 = (int) Math.ceil(minY);
        int row1 = (int) Math.floor(maxY);
        int rows = row1 - row0 + 1;
        if (rows < 31) {
            return null;
        }
        float[] left = new float[rows];
        float[] right = new float[rows];
        double[] xs = new double[4];
        for (int r = 0; r < rows; r++) {
            double yy = row0 + r;
            int n = 0;
            for (int e = 0; e < 4; e++) {
                double x1 = poly[e * 2];
                double y1 = poly[e * 2 + 1];
                double x2 = poly[((e + 1) % 4) * 2];
                double y2 = poly[((e + 1) % 4) * 2 + 1];
                if ((y1 <= yy && yy <= y2) || (y2 <= yy && yy <= y1)) {
                    if (y1 == y2) {
                        xs[n++] = x1;
                        xs[n++] = x2;
                    } else {
                        xs[n++] = x1 + (yy - y1) * (x2 - x1) / (y2 - y1);
                    }
                    if (n >= 4) {
                        break;
                    }
                }
            }
            if (n < 2) {
                left[r] = right[r] = 0;
                continue;
            }
            double lo = xs[0];
            double hi = xs[0];
            for (int i = 1; i < n; i++) {
                lo = Math.min(lo, xs[i]);
                hi = Math.max(hi, xs[i]);
            }
            left[r] = (float) lo;
            right[r] = (float) hi;
        }
        // Stock's search is a coarse-to-fine heuristic, not an optimizer: it
        // keeps the tallest rect whose narrowest row still holds the aspect.
        // This mirrors that rule closely enough to stay within a few pixels
        // and can be tuned later from on-device comparisons.
        int bestTop = -1;
        int bestH = 0;
        for (int top = 0; top < rows; top++) {
            double minW = right[top] - left[top];
            for (int h = 1; top + h - 1 < rows; h++) {
                minW = Math.min(minW, right[top + h - 1] - left[top + h - 1]);
                if (minW < aspect * h) {
                    break;
                }
                if (h > bestH) {
                    bestH = h;
                    bestTop = top;
                }
            }
        }
        if (bestH == 0 || aspect * bestH < 40) {
            return null;
        }
        double w = aspect * bestH;
        double l = left[bestTop];
        double r = right[bestTop];
        for (int i = bestTop; i < bestTop + bestH; i++) {
            l = Math.max(l, left[i]);
            r = Math.min(r, right[i]);
        }
        if (r - l < w) {
            w = r - l;
        }
        double cx = (l + r) / 2.0;
        return new float[] {
                (float) (cx - w / 2.0), (float) (cx + w / 2.0),
                (float) (row0 + bestTop + bestH - 1), (float) (row0 + bestTop),
        };
    }

    private static int clamp(int value, int lo, int hi) {
        return Math.max(lo, Math.min(hi, value));
    }
}
