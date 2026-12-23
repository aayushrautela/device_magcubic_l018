//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.preference.ListPreference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.SeekBarPreference;

import org.lineageos.projection.audio.EQControlWrapper;
import org.lineageos.projection.focus.FocusAutofocusService;
import org.lineageos.projection.keystone.AutoKeystoneService;
import org.lineageos.projection.keystone.KeystoneController;
import org.lineageos.projection.picture.PQControlWrapper;
import org.lineageos.projection.rotation.RotationController;
import org.lineageos.projection.utils.HardwareUtils;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ProjectionSettingsFragment extends PreferenceFragmentCompat {
    private static final String TAG = "ProjectionSettings";
    private static final String KEY_EQ_CUSTOM = "eq_custom_category";
    private static final String KEY_EQ_PRESET = "eq_preset";

    // Slider preference keys, parallel to the equalizer bands
    private static final String[] EQ_BAND_KEYS = {
            "eq_band_0", "eq_band_1", "eq_band_2", "eq_band_3", "eq_band_4",
            "eq_band_5", "eq_band_6", "eq_band_7", "eq_band_8", "eq_band_9",
    };

    private static final String KEY_PICTURE = "picture_category";
    private static final String KEY_PICTURE_CUSTOM = "picture_custom_category";
    private static final String KEY_PICTURE_MODE = "picture_mode";

    private static final String MODE_CUSTOM = "custom";

    // Slider preference keys, parallel to PQ_IDS
    private static final String[] PQ_KEYS = {
            "pq_brightness", "pq_contrast", "pq_saturation", "pq_hue", "pq_sharpness",
            "pq_backlight", "pq_tnr", "pq_snr", "pq_gamma", "pq_color_temperature",
            "pq_dci", "pq_black_extension", "pq_dynamic_backlight",
    };
    private static final int[] PQ_IDS = {
            PQControlWrapper.PQ_BRIGHTNESS, PQControlWrapper.PQ_CONTRAST,
            PQControlWrapper.PQ_SATURATION, PQControlWrapper.PQ_HUE,
            PQControlWrapper.PQ_SHARPNESS, PQControlWrapper.PQ_BACKLIGHT,
            PQControlWrapper.PQ_TNR, PQControlWrapper.PQ_SNR,
            PQControlWrapper.PQ_GAMMA, PQControlWrapper.PQ_COLOR_TEMPERATURE,
            PQControlWrapper.PQ_DCI, PQControlWrapper.PQ_BLACK_EXTENSION,
            PQControlWrapper.PQ_DYNAMIC_BACKLIGHT,
    };

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private ExecutorService mExecutor;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.projection_settings, rootKey);

        findPreference(ProjectionSettings.KEY_ORIENTATION)
                .setOnPreferenceChangeListener((preference, newValue) -> {
                    RotationController.apply((String) newValue);
                    return true;
                });

        findPreference(ProjectionSettings.KEY_KEYSTONE_ZOOM)
                .setOnPreferenceChangeListener((preference, newValue) -> {
                    if (!(newValue instanceof Integer)) return false;
                    ProjectionSettings.setZoom(requireContext(), (Integer) newValue);
                    KeystoneController.applySaved(requireContext());
                    return true;
                });

        findPreference("reset_keystone")
                .setOnPreferenceClickListener(preference -> {
                    KeystoneController.reset(requireContext());
                    return true;
                });

        findPreference("test_autofocus")
                .setOnPreferenceClickListener(preference -> {
                    Intent intent = new Intent(requireContext(), FocusAutofocusService.class)
                            .setAction(FocusAutofocusService.ACTION_START);
                    try {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            requireContext().startForegroundService(intent);
                        } else {
                            requireContext().startService(intent);
                        }
                        return true;
                    } catch (RuntimeException e) {
                        Log.e(TAG, "unable to start autofocus test", e);
                        return false;
                    }
                });

        findPreference(ProjectionSettings.KEY_AUTO_KEYSTONE)
                .setOnPreferenceChangeListener((preference, newValue) -> {
                    if (Boolean.TRUE.equals(newValue)) {
                        AutoKeystoneService.start(requireContext());
                    } else {
                        AutoKeystoneService.stop(requireContext());
                    }
                    return true;
                });

        findPreference("prj_mode")
                .setOnPreferenceChangeListener((preference, newValue) -> {
                    HardwareUtils.setPrjMode(Integer.parseInt((String) newValue));
                    return true;
                });

        setupEqualizer();
        setupPicture();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (mExecutor != null) {
            mExecutor.shutdown();
            mExecutor = null;
        }
    }

    private ExecutorService executor() {
        if (mExecutor == null) {
            mExecutor = Executors.newSingleThreadExecutor();
        }
        return mExecutor;
    }

    private void setupEqualizer() {
        final ExecutorService executor = executor();

        final PreferenceCategory custom = findPreference(KEY_EQ_CUSTOM);
        final ListPreference preset = findPreference(KEY_EQ_PRESET);

        final String saved = ProjectionSettings.getEqPreset(requireContext());

        // The band sliders only matter for the custom preset
        if (custom != null) {
            custom.setVisible(EQControlWrapper.PRESET_CUSTOM.equals(saved));
        }

        if (preset != null) {
            preset.setValue(saved);
            preset.setOnPreferenceChangeListener((preference, newValue) -> {
                String name = (String) newValue;
                ProjectionSettings.setEqPreset(requireContext(), name);
                if (custom != null) {
                    custom.setVisible(EQControlWrapper.PRESET_CUSTOM.equals(name));
                }
                int[] gains = EQControlWrapper.resolveGains(name,
                        ProjectionSettings.getEqBands(requireContext()));
                executor.execute(() -> EQControlWrapper.apply(gains));
                return true;
            });
        }

        int[] bands = ProjectionSettings.getEqBands(requireContext());
        for (int band = 0; band < EQ_BAND_KEYS.length; band++) {
            final int index = band;
            SeekBarPreference pref = findPreference(EQ_BAND_KEYS[band]);
            if (pref == null) continue;
            pref.setValue(bands[band]);
            pref.setOnPreferenceChangeListener((preference, newValue) -> {
                int gain = (Integer) newValue;
                int[] values = ProjectionSettings.getEqBands(requireContext());
                values[index] = gain;
                ProjectionSettings.setEqBands(requireContext(), values);
                executor.execute(() -> EQControlWrapper.setBand(index, gain));
                return true;
            });
        }

        // Re-apply the saved preset in case the effect was lost with a process restart
        int[] savedGains = EQControlWrapper.resolveGains(saved,
                ProjectionSettings.getEqBands(requireContext()));
        executor.execute(() -> EQControlWrapper.apply(savedGains));
    }

    private void setupPicture() {
        final ExecutorService executor = executor();
        final PreferenceCategory picture = findPreference(KEY_PICTURE);
        final PreferenceCategory custom = findPreference(KEY_PICTURE_CUSTOM);
        final ListPreference mode = findPreference(KEY_PICTURE_MODE);

        // Only shown for the custom mode, and only once we know it is active
        if (custom != null) {
            custom.setVisible(false);
        }

        if (mode != null) {
            mode.setOnPreferenceChangeListener((preference, newValue) -> {
                String name = (String) newValue;
                ProjectionSettings.setPictureMode(requireContext(), name);
                executor.execute(() -> {
                    int ret = PQControlWrapper.setPictureModeByName(name);
                    Log.d(TAG, "setPictureModeByName(" + name + ") = " + ret);
                    String current = normalizeMode(PQControlWrapper.getPictureModeName());
                    boolean isCustom = MODE_CUSTOM.equals(current);
                    if (isCustom) {
                        refreshPictureValues();
                    }
                    mHandler.post(() -> {
                        if (!isAdded()) return;
                        if (current != null) mode.setValue(current);
                        updateCustomVisibility(custom, isCustom);
                    });
                });
                return true;
            });
        }

        for (int i = 0; i < PQ_KEYS.length; i++) {
            bindPqSeekBar(PQ_KEYS[i], PQ_IDS[i]);
        }

        executor.execute(() -> {
            if (!PQControlWrapper.isAvailable()) {
                Log.w(TAG, "TV server unavailable, hiding picture settings");
                mHandler.post(() -> {
                    if (!isAdded()) return;
                    if (picture != null) getPreferenceScreen().removePreference(picture);
                    if (custom != null) getPreferenceScreen().removePreference(custom);
                });
                return;
            }

            String current = normalizeMode(PQControlWrapper.getPictureModeName());
            boolean isCustom = MODE_CUSTOM.equals(current);
            mHandler.post(() -> {
                if (!isAdded()) return;
                if (mode != null && current != null) mode.setValue(current);
                updateCustomVisibility(custom, isCustom);
            });
            if (isCustom) {
                refreshPictureValues();
            }
        });
    }

    private void bindPqSeekBar(String key, int pqId) {
        SeekBarPreference pref = findPreference(key);
        if (pref == null) return;
        pref.setOnPreferenceChangeListener((preference, newValue) -> {
            int value = (Integer) newValue;
            if (mExecutor != null) {
                mExecutor.execute(() -> PQControlWrapper.setPQValue(pqId, value));
            }
            return true;
        });
    }

    /** Reads the current values from the TV server and updates the UI. */
    private void refreshPictureValues() {
        int[] values = new int[PQ_IDS.length];
        for (int i = 0; i < PQ_IDS.length; i++) {
            values[i] = PQControlWrapper.getPQValue(PQ_IDS[i]);
        }

        mHandler.post(() -> {
            if (!isAdded()) return;
            for (int i = 0; i < PQ_KEYS.length; i++) {
                SeekBarPreference pref = findPreference(PQ_KEYS[i]);
                if (pref != null && values[i] >= 0) {
                    pref.setValue(values[i]);
                }
            }
        });
    }

    private static void updateCustomVisibility(PreferenceCategory custom, boolean visible) {
        if (custom != null) {
            custom.setVisible(visible);
        }
    }

    /** The TV server reports names like "custom_hdmi1"; map them onto our mode list. */
    private static String normalizeMode(String name) {
        if (name == null) return null;
        String mode = name.toLowerCase(Locale.ROOT);
        return mode.startsWith(MODE_CUSTOM) ? MODE_CUSTOM : mode;
    }
}
