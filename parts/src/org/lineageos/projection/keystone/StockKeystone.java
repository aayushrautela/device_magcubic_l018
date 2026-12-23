//
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection.keystone;

import android.util.Log;

import com.hysd.vafocus.duRYXtp;

import org.lineageos.projection.utils.DisplayConfigWrapper;

/**
 * Auto keystone backed by the stock LG/Hysd library (libduRYXtp.so).
 *
 * The library returns eight corner values in the stock convention:
 * {TLx, H-1-TLy, W-1-TRx, H-1-TRy, W-1-BLx, BLy, BRx, BRy} - top corners
 * have y measured from the bottom and right corners have x measured from
 * the right. The display HAL expects plain panel pixels (x from left,
 * y from top) in TL, TR, BL, BR order, so the values are mirrored back.
 */
public final class StockKeystone {
    private static final String TAG = "StockKeystone";

    private StockKeystone() {}

    /** Computes the stock corner values for the given angles, or null. */
    public static int[] computeStockCorners(float duR, float duY, float gsX, float gsY,
                                            int width, int height, int zoomScale) {
        try {
            return duRYXtp.getRYXRatiomapDate(duR, duY, gsX, gsY, width, height, 0, zoomScale);
        } catch (UnsatisfiedLinkError | NoClassDefFoundError e) {
            Log.e(TAG, "stock keystone library unavailable", e);
            return null;
        }
    }

    /** Converts the stock corner convention to panel pixels in TL, TR, BL, BR order. */
    public static int[] toPanelCorners(int[] stock, int width, int height) {
        if (stock == null || stock.length < 8) return null;
        return new int[] {
                stock[0], height - 1 - stock[1],             // TL
                width - 1 - stock[2], height - 1 - stock[3], // TR
                width - 1 - stock[4], stock[5],              // BL
                stock[6], stock[7],                         // BR
        };
    }

    /**
     * Computes and applies the auto-keystone warp.
     *
     * @return true when the warp was applied
     */
    public static boolean apply(float duR, float duY, float gsX, float gsY,
                                int width, int height, int zoomScale) {
        int[] stock = computeStockCorners(duR, duY, gsX, gsY, width, height, zoomScale);
        int[] c = toPanelCorners(stock, width, height);
        if (c == null) return false;
        Log.d(TAG, "auto corners TL=" + c[0] + "," + c[1] + " TR=" + c[2] + "," + c[3]
                + " BL=" + c[4] + "," + c[5] + " BR=" + c[6] + "," + c[7]);
        // Stock passes 100/100 here: the zoom is already part of the corner values.
        DisplayConfigWrapper.keystoneSetCoordinates(100f, 100f,
                c[0], c[1], c[2], c[3], c[4], c[5], c[6], c[7]);
        return true;
    }
}
