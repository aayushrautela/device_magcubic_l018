//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection;

import android.os.Bundle;
import androidx.preference.PreferenceFragmentCompat;

import org.lineageos.projection.keystone.AutoKeystoneService;
import org.lineageos.projection.keystone.KeystoneController;
import org.lineageos.projection.rotation.RotationController;
import org.lineageos.projection.utils.HardwareUtils;

public class ProjectionSettingsFragment extends PreferenceFragmentCompat {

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
    }
}
