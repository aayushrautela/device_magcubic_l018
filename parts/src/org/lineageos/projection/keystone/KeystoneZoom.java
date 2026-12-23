//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection.keystone;

/**
 * Stock-compatible digital zoom.
 *
 * Applies the zoom to a copy of the saved manual corner offsets so the stored
 * keystone geometry is never overwritten by the zoom transform.
 */
public final class KeystoneZoom {
    public static final int MIN_ZOOM = 0;
    public static final int MAX_ZOOM = 20;

    private KeystoneZoom() {}

    /**
     * @param offsets 8 values, TL x,y, TR x,y, BL x,y, BR x,y.
     * @param width panel width in pixels.
     * @param height panel height in pixels.
     * @param zoom 0 (off) to 20.
     * @return transformed offsets, or a copy of offsets if the transform fails.
     */
    public static int[] apply(int[] offsets, int width, int height, int zoom) {
        if (offsets == null || width <= 0 || height <= 0) {
            return offsets == null ? new int[8] : offsets.clone();
        }

        int[] base = new int[8];
        System.arraycopy(offsets, 0, base, 0, Math.min(offsets.length, base.length));

        int z = Math.clamp(zoom, MIN_ZOOM, MAX_ZOOM);
        if (z == 0) return base;

        // Source corners in panel pixels, top-down coordinates.
        double[] srcX = {
                base[0],
                width + base[2],
                base[4],
                width + base[6],
        };
        double[] srcY = {
                base[1],
                base[3],
                height + base[5],
                height + base[7],
        };

        // Centered target rectangle, top-down coordinates.
        int halfW = width / 2;
        int halfH = height / 2;
        float[] targetX = {-halfW, halfW, -halfW, halfW};
        float[] targetY = {-halfH, -halfH, halfH, halfH};

        double[][] matrix = new double[8][9];
        for (int i = 0; i < 4; i++) {
            double x = targetX[i];
            double y = targetY[i];
            double u = srcX[i];
            double v = srcY[i];

            double[] rowX = matrix[i * 2];
            rowX[0] = x;
            rowX[1] = y;
            rowX[2] = 1.0;
            rowX[6] = -x * u;
            rowX[7] = -y * u;
            rowX[8] = u;

            double[] rowY = matrix[i * 2 + 1];
            rowY[3] = x;
            rowY[4] = y;
            rowY[5] = 1.0;
            rowY[6] = -x * v;
            rowY[7] = -y * v;
            rowY[8] = v;
        }

        double[] h = solve(matrix);
        if (h == null) return base;

        float scale = (100 - 2 * z) / 100f;
        float[] px = new float[4];
        float[] py = new float[4];
        for (int i = 0; i < 4; i++) {
            double x = (int) (targetX[i] * scale);
            double y = (int) (targetY[i] * scale);
            double den = h[6] * x + h[7] * y + 1.0;
            if (den == 0.0) return base;
            px[i] = (float) ((h[0] * x + h[1] * y + h[2]) / den);
            py[i] = (float) ((h[3] * x + h[4] * y + h[5]) / den);
        }

        // Back to positive stock-style corner offsets.
        int[] stock = {
                (int) px[0],
                (int) py[0],
                (int) (width - px[1]),
                (int) py[1],
                (int) px[2],
                (int) (height - py[2]),
                (int) (width - px[3]),
                (int) (height - py[3]),
        };

        // Convert stock-style offsets to the signed UI offsets used here.
        return new int[] {
                stock[0], stock[1],
                -stock[2], stock[3],
                stock[4], -stock[5],
                -stock[6], -stock[7],
        };
    }

    private static double[] solve(double[][] a) {
        int n = 8;
        for (int col = 0; col < n; col++) {
            int pivot = col;
            for (int row = col + 1; row < n; row++) {
                if (Math.abs(a[row][col]) > Math.abs(a[pivot][col])) {
                    pivot = row;
                }
            }
            if (Math.abs(a[pivot][col]) < 1e-12) return null;
            if (pivot != col) {
                double[] tmp = a[col];
                a[col] = a[pivot];
                a[pivot] = tmp;
            }

            double div = a[col][col];
            for (int j = col; j <= n; j++) a[col][j] /= div;

            for (int row = 0; row < n; row++) {
                if (row == col) continue;
                double factor = a[row][col];
                if (factor == 0.0) continue;
                for (int j = col; j <= n; j++) {
                    a[row][j] -= factor * a[col][j];
                }
            }
        }

        double[] result = new double[n];
        for (int i = 0; i < n; i++) result[i] = a[i][n];
        return result;
    }
}
