//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection.picture;

import android.os.HwBinder;
import android.os.HwParcel;
import android.os.IHwBinder;
import android.os.RemoteException;
import android.util.Log;

/**
 * Raw HIDL client for the TV server picture quality (PQ) interface.
 *
 * Same approach as DisplayConfigWrapper: talk to the vendor service with
 * HwBinder directly instead of depending on the vendor Java library.
 * The service is started by the vendor init scripts and is the same one the
 * stock TV settings app uses.
 */
public final class PQControlWrapper {
    private static final String TAG = "PQControlWrapper";
    private static final boolean DEBUG = true;

    private static final String IFACE = "vendor.aw.homlet.tvsystem.tvserver@1.0::ITvServer";
    private static final String INSTANCE = "default";

    // ITvServer.hal transaction ids
    private static final int TX_SET_PQ_VALUE = 99;
    private static final int TX_GET_PQ_VALUE = 100;
    private static final int TX_SET_PICTURE_MODE_BY_NAME = 101;
    private static final int TX_GET_PICTURE_MODE_NAME = 102;

    // PQ value ids, from AwTvDisplayManager
    public static final int PQ_BRIGHTNESS = 0;
    public static final int PQ_CONTRAST = 1;
    public static final int PQ_SATURATION = 2;
    public static final int PQ_HUE = 3;
    public static final int PQ_SHARPNESS = 4;
    public static final int PQ_BACKLIGHT = 6;
    public static final int PQ_TNR = 7;
    public static final int PQ_SNR = 8;
    public static final int PQ_DCI = 9;
    public static final int PQ_BLACK_EXTENSION = 10;
    public static final int PQ_GAMMA = 11;
    public static final int PQ_COLOR_TEMPERATURE = 12;
    public static final int PQ_DYNAMIC_BACKLIGHT = 13;

    public static final int ERROR = -1;

    private static IHwBinder sService;

    private PQControlWrapper() {}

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
                Log.e(TAG, "ITvServer service not found");
                return null;
            }
            binder.linkToDeath(sDeathRecipient, 0);
            sService = binder;
        } catch (RemoteException | java.util.NoSuchElementException e) {
            Log.e(TAG, "getService failed!", e);
        }
        return sService;
    }

    public static boolean isAvailable() {
        return getService() != null;
    }

    /**
     * Sends a prepared request and returns the reply, or null on failure.
     * The caller must release the returned parcel.
     */
    private static HwParcel transact(int code, HwParcel request) {
        IHwBinder binder = getService();
        HwParcel reply = new HwParcel();
        if (binder == null) {
            request.release();
            return null;
        }
        try {
            binder.transact(code, request, reply, 0);
            reply.verifySuccess();
            return reply;
        } catch (RemoteException e) {
            Log.e(TAG, "transaction " + code + " failed!", e);
            resetService();
            reply.release();
            return null;
        } finally {
            request.releaseTemporaryStorage();
            request.release();
        }
    }

    private static HwParcel newRequest() {
        HwParcel request = new HwParcel();
        request.writeInterfaceToken(IFACE);
        return request;
    }

    /** Returns the name of the active picture mode. */
    public static String getPictureModeName() {
        HwParcel reply = transact(TX_GET_PICTURE_MODE_NAME, newRequest());
        if (reply == null) return null;
        try {
            return reply.readString();
        } finally {
            reply.release();
        }
    }

    /** Applies the preset values of the given picture mode. */
    public static int setPictureModeByName(String name) {
        HwParcel request = newRequest();
        request.writeString(name);
        HwParcel reply = transact(TX_SET_PICTURE_MODE_BY_NAME, request);
        if (reply == null) return ERROR;
        try {
            return reply.readInt32();
        } finally {
            reply.release();
        }
    }

    public static int getPQValue(int id) {
        HwParcel request = newRequest();
        request.writeInt32(id);
        HwParcel reply = transact(TX_GET_PQ_VALUE, request);
        if (reply == null) return ERROR;
        try {
            return reply.readInt32();
        } finally {
            reply.release();
        }
    }

    public static int setPQValue(int id, int value) {
        HwParcel request = newRequest();
        request.writeInt32(id);
        request.writeInt32(value);
        HwParcel reply = transact(TX_SET_PQ_VALUE, request);
        if (reply == null) return ERROR;
        try {
            return reply.readInt32();
        } finally {
            reply.release();
        }
    }
}
