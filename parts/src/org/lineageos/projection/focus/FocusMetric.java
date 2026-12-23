//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection.focus;

/**
 * Contrast score for a 640x480 luma image, following the published behavior of
 * the L018 vendor autofocus metric. This class deliberately has no camera or
 * motor side effects; callers supply a luma plane and may evaluate synthetic
 * frames without touching projector hardware.
 */
public final class FocusMetric {
    public static final int WIDTH = 640;
    public static final int HEIGHT = 480;

    public enum Window {
        FULL(8, 471, 8, 631),
        BAND(8, 471, 160, 479),
        CENTER(120, 359, 106, 529);

        final int firstRow;
        final int lastRow;
        final int firstColumn;
        final int lastColumn;

        Window(int firstRow, int lastRow, int firstColumn, int lastColumn) {
            this.firstRow = firstRow;
            this.lastRow = lastRow;
            this.firstColumn = firstColumn;
            this.lastColumn = lastColumn;
        }
    }

    private FocusMetric() {}

    /**
     * Computes the vendor-style unnormalised cubed-gradient score.
     *
     * @param luma unsigned 8-bit luma samples, row-major, exactly 640x480
     * @param window region to score
     * @param stride sample spacing in both axes; must be positive
     */
    public static long sharpnessSum(byte[] luma, Window window, int stride) {
        if (luma == null || luma.length != WIDTH * HEIGHT) {
            throw new IllegalArgumentException("Expected a 640x480 luma plane");
        }
        if (window == null) {
            throw new NullPointerException("window");
        }
        if (stride < 1) {
            throw new IllegalArgumentException("stride must be positive");
        }

        long total = 0;
        for (int y = window.firstRow; y <= window.lastRow; y += stride) {
            int above = (y - 1) * WIDTH;
            int center = y * WIDTH;
            int below = (y + 1) * WIDTH;
            for (int x = window.firstColumn; x <= window.lastColumn; x += stride) {
                int left = luma[center + x - 1] & 0xff;
                int mid = luma[center + x] & 0xff;
                int right = luma[center + x + 1] & 0xff;

                int horizontal = Math.abs(((left + mid) >> 1)
                        - (unsigned(luma[above + x + 1])
                        + mid + unsigned(luma[below + x + 1])) / 3) >> 1;
                int vertical = Math.abs(((unsigned(luma[above + x])
                        + mid) >> 1)
                        - (unsigned(luma[below + x - 1]) + unsigned(luma[below + x])
                        + unsigned(luma[below + x + 1])) / 3) >> 1;

                total += cubeQuarter(horizontal) + cubeQuarter(vertical);
            }
        }
        return total;
    }

    /** Divisor used by the stock metric's first-frame normalization. */
    public static long pickDivisor(long total) {
        return total < 12001 ? 10 : total / ((total & 0xfb) + 5012);
    }

    /**
     * Returns a cheap sampled luminance range for frame validity checks.
     * Sampling is intentional: the sharpness pass already examines the
     * center window in full.
     */
    public static int sampledRange(byte[] luma, int stride) {
        if (luma == null || luma.length != WIDTH * HEIGHT) {
            throw new IllegalArgumentException("Expected a 640x480 luma plane");
        }
        if (stride < 1) throw new IllegalArgumentException("stride must be positive");
        int minimum = 255;
        int maximum = 0;
        for (int y = 0; y < HEIGHT; y += stride) {
            int row = y * WIDTH;
            for (int x = 0; x < WIDTH; x += stride) {
                int value = luma[row + x] & 0xff;
                minimum = Math.min(minimum, value);
                maximum = Math.max(maximum, value);
            }
        }
        return maximum - minimum;
    }

    /** Returns the sampled mean luminance used by the camera warm-up gate. */
    public static int sampledMean(byte[] luma, int stride) {
        if (luma == null || luma.length != WIDTH * HEIGHT) {
            throw new IllegalArgumentException("Expected a 640x480 luma plane");
        }
        if (stride < 1) throw new IllegalArgumentException("stride must be positive");
        long total = 0;
        int count = 0;
        for (int y = 0; y < HEIGHT; y += stride) {
            int row = y * WIDTH;
            for (int x = 0; x < WIDTH; x += stride) {
                total += luma[row + x] & 0xff;
                count++;
            }
        }
        return count == 0 ? 0 : (int) (total / count);
    }

    /**
     * Rejects black/empty frames before they can establish the normalization
     * divisor. A real chessboard or a sufficiently detailed projected image
     * comfortably exceeds both conservative thresholds.
     */
    public static boolean hasUsablePicture(byte[] luma) {
        return sampledMean(luma, 8) >= 8 && sampledRange(luma, 8) >= 24;
    }

    private static int unsigned(byte value) {
        return value & 0xff;
    }

    private static long cubeQuarter(int value) {
        return ((long) value * value * value) >> 2;
    }
}
