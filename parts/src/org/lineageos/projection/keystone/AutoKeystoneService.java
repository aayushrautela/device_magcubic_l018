//
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection.keystone;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.IBinder;
import android.provider.Settings;
import android.util.Log;

import com.hysd.vafocus.duRYXtp;

import org.lineageos.projection.ProjectionSettings;
import org.lineageos.projection.utils.HardwareUtils;

/**
 * Auto keystone driven by the accelerometer through the stock library.
 *
 * Mirrors the stock policy: the keystone is only touched while the vertical
 * angle is at least MIN_ANGLE_DEG and only when it moved by MIN_CHANGE_DEG
 * since the last correction.
 */
public class AutoKeystoneService extends Service implements SensorEventListener {
    private static final String TAG = "AutoKeystoneService";

    private static final float MIN_ANGLE_DEG = 45f;
    private static final float MIN_CHANGE_DEG = 2f;

    /** Accelerometer reports m/s^2; the stock library expects integer counts. */
    private static final float SENSOR_SCALE = 1024f / SensorManager.GRAVITY_EARTH;

    private SensorManager mSensorManager;
    private boolean mHasApplied;
    private float mLastAppliedY;
    private int[] mPanel;
    private int mZoomScale;

    public static void start(Context context) {
        context.startService(new Intent(context, AutoKeystoneService.class));
    }

    public static void stop(Context context) {
        context.stopService(new Intent(context, AutoKeystoneService.class));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        mSensorManager = getSystemService(SensorManager.class);
        mPanel = HardwareUtils.panelSize(this);
        mZoomScale = Settings.Global.getInt(getContentResolver(), "zoom_scale", 0);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!ProjectionSettings.getAutoKeystone(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        Sensor accel = mSensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (accel == null) {
            Log.e(TAG, "accelerometer not available");
            stopSelf();
            return START_NOT_STICKY;
        }
        mSensorManager.registerListener(this, accel, SensorManager.SENSOR_DELAY_NORMAL);
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (mSensorManager != null) mSensorManager.unregisterListener(this);
        super.onDestroy();
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() != Sensor.TYPE_ACCELEROMETER) return;
        int[] map = ProjectionSettings.getAxisMap(this);
        int x = Math.round(event.values[map[0]] * SENSOR_SCALE) * map[3];
        int y = Math.round(event.values[map[1]] * SENSOR_SCALE) * map[4];
        int z = Math.round(event.values[map[2]] * SENSOR_SCALE) * map[5];

        float[] du;
        try {
            du = duRYXtp.getGsensorDu(x, y, z);
        } catch (UnsatisfiedLinkError | NoClassDefFoundError e) {
            Log.e(TAG, "stock keystone library unavailable", e);
            stopSelf();
            return;
        }
        if (du == null || du.length < 3) return;

        Log.d(TAG, "counts=(" + x + "," + y + "," + z + ") du=(" + du[0] + "," + du[1] + "," + du[2] + ")");

        float duY = du[1];
        if (Math.abs(duY) < MIN_ANGLE_DEG) return;
        if (mHasApplied && Math.abs(duY - mLastAppliedY) < MIN_CHANGE_DEG) return;

        mLastAppliedY = duY;
        mHasApplied = true;
        StockKeystone.apply(du[0], du[1], du[0], du[1], mPanel[0], mPanel[1], mZoomScale);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
