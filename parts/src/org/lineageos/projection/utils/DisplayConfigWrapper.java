//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection.utils;

import android.os.HwBinder;
import android.os.HwBlob;
import android.os.HwParcel;
import android.os.IHwBinder;
import android.os.RemoteException;
import android.util.Log;


public final class DisplayConfigWrapper {
    private static final String TAG = "DisplayConfigWrapper";
    private static final boolean DEBUG = true;

    private static final String IFACE = "vendor.display.config@1.0::IDisplayConfig";
    private static final String INSTANCE = "default";

    private static final int TX_KEYSTONE_SET_COORDINATES = 36;
    private static final int TX_KEYSTONE_FLIP = 39;

    private static IHwBinder sService;

    private DisplayConfigWrapper() {}

    private static final IHwBinder.DeathRecipient sDeathRecipient = cookie -> {
        if (DEBUG) Log.d(TAG, "serviceDied");
        resetService();
    };

    private static synchronized void resetService() {
        sService = null;
    }

    private static synchronized IHwBinder getService() {
        if (sService != null) return sService;
        try {
            IHwBinder binder = HwBinder.getService(IFACE, INSTANCE);
            if (binder == null) {
                Log.e(TAG, "IDisplayConfig service not found");
                return null;
            }
            binder.linkToDeath(sDeathRecipient, 0);
            sService = binder;
        } catch (RemoteException | java.util.NoSuchElementException e) {
            Log.e(TAG, "getService failed!", e);
        }
        return sService;
    }

    public static void keystoneFlip(boolean horizontal, boolean vertical) {
        IHwBinder binder = getService();
        if (binder == null) return;
        HwParcel request = new HwParcel();
        HwParcel reply = new HwParcel();
        try {
            request.writeInterfaceToken(IFACE);
            request.writeBool(horizontal);
            request.writeBool(vertical);
            binder.transact(TX_KEYSTONE_FLIP, request, reply, 0);
            reply.verifySuccess();
            request.releaseTemporaryStorage();
        } catch (RemoteException e) {
            Log.e(TAG, "keystoneFlip failed!", e);
            resetService();
        } finally {
            reply.release();
            request.release();
        }
    }

    /**
     * Sends the zoom percentage (100 = none) and the four corner positions
     * in panel pixels.
     * Order: top-left, top-right, bottom-left, bottom-right
     * Returns true on success
     */
    public static void keystoneSetCoordinates(float zoomX, float zoomY,
                                              int tlx, int tly, int trx, int try_,
                                              int blx, int bly, int brx, int bry) {
        IHwBinder binder = getService();
        if (binder == null) {
            Log.e(TAG, "keystoneSetCoordinates: service is null!");
            return;
        }
        if (DEBUG) {
            Log.d(TAG, "keystoneSetCoordinates: zoom=" + zoomX + "," + zoomY
                    + " TL=" + tlx + "," + tly + " TR=" + trx + "," + try_
                    + " BL=" + blx + "," + bly + " BR=" + brx + "," + bry);
        }

        HwParcel request = new HwParcel();
        HwParcel reply = new HwParcel();
        try {
            request.writeInterfaceToken(IFACE);
            request.writeFloat(zoomX);
            request.writeFloat(zoomY);
            writePoint(request, tlx, tly);
            writePoint(request, trx, try_);
            writePoint(request, blx, bly);
            writePoint(request, brx, bry);
            binder.transact(TX_KEYSTONE_SET_COORDINATES, request, reply, 0);
            reply.verifySuccess();
            request.releaseTemporaryStorage();
        } catch (RemoteException e) {
            Log.e(TAG, "keystoneSetCoordinates failed!", e);
            resetService();
        } finally {
            reply.release();
            request.release();
        }
    }

    private static void writePoint(HwParcel p, int x, int y) {
        HwBlob blob = new HwBlob(8);
        blob.putInt32(0, x);
        blob.putInt32(4, y);
        p.writeBuffer(blob);
    }
}
