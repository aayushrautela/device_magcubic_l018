//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;

import androidx.preference.ListPreference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.SeekBarPreference;

import org.lineageos.projection.audio.EQControlWrapper;
import org.lineageos.projection.focus.FocusAutofocusService;
import org.lineageos.projection.keystone.AutoKeystoneService;
import org.lineageos.projection.keystone.KeystoneController;
import org.lineageos.projection.rotation.RotationController;
import org.lineageos.projection.utils.HardwareUtils;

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
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (mExecutor != null) {
            mExecutor.shutdown();
            mExecutor = null;
        }
    }

    private void setupEqualizer() {
        if (mExecutor != null) {
            mExecutor.shutdown();
        }
        mExecutor = Executors.newSingleThreadExecutor();
        final ExecutorService executor = mExecutor;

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
}
