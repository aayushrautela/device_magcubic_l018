//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;

import androidx.preference.PreferenceFragmentCompat;

import org.lineageos.projection.focus.FocusAutofocusService;
import org.lineageos.projection.keystone.KeystoneController;
import org.lineageos.projection.rotation.RotationController;
import org.lineageos.projection.utils.HardwareUtils;

public class ProjectionSettingsFragment extends PreferenceFragmentCompat {
    private static final String TAG = "ProjectionSettings";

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

        findPreference("prj_mode")
                .setOnPreferenceChangeListener((preference, newValue) -> {
                    HardwareUtils.setPrjMode(Integer.parseInt((String) newValue));
                    return true;
                });
    }
}
