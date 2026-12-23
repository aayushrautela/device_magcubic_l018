//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection.audio;

import android.media.audiofx.DynamicsProcessing;
import android.util.Log;

/**
 * System-wide software equalizer built on the AOSP DynamicsProcessing effect.
 *
 * The effect is attached to the global output mix (session 0), so it follows
 * whichever output is active - speaker, HDMI or Bluetooth - as long as the
 * stream is not offloaded to a hardware DSP. It runs in the audio server, so
 * keeping it around costs almost nothing on this device.
 */
public final class EQControlWrapper {
    private static final String TAG = "EQControlWrapper";

    public static final int BAND_COUNT = 10;
    public static final int MIN_GAIN = -12;
    public static final int MAX_GAIN = 12;

    public static final String PRESET_FLAT = "flat";
    public static final String PRESET_MUSIC = "music";
    public static final String PRESET_MOVIE = "movie";
    public static final String PRESET_VOICE = "voice";
    public static final String PRESET_BASS = "bass";
    public static final String PRESET_CUSTOM = "custom";

    /** Upper edge of each band in Hz, roughly centered on 31 Hz ... 16 kHz. */
    private static final float[] BAND_EDGES = {
            44, 88, 177, 354, 707, 1414, 2828, 5657, 11314, 20000,
    };

    // Preset gains in dB, parallel to BAND_EDGES. Kept mild so the limiter rarely works.
    private static final int[] PRESET_FLAT_GAINS = {0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
    private static final int[] PRESET_MUSIC_GAINS = {4, 3, 1, 0, -1, -1, 0, 1, 3, 4};
    private static final int[] PRESET_MOVIE_GAINS = {5, 4, 2, 1, 2, 3, 2, 0, 1, 2};
    private static final int[] PRESET_VOICE_GAINS = {-4, -3, -1, 1, 3, 4, 3, 2, 0, -1};
    private static final int[] PRESET_BASS_GAINS = {6, 5, 3, 1, 0, 0, 0, 0, 0, 0};

    private static DynamicsProcessing sEffect;

    private EQControlWrapper() {}

    public static int clampGain(int gain) {
        return Math.max(MIN_GAIN, Math.min(MAX_GAIN, gain));
    }

    /** Gains of a named preset; unknown names fall back to flat. */
    public static int[] getPresetGains(String preset) {
        final int[] gains;
        if (PRESET_MUSIC.equals(preset)) {
            gains = PRESET_MUSIC_GAINS;
        } else if (PRESET_MOVIE.equals(preset)) {
            gains = PRESET_MOVIE_GAINS;
        } else if (PRESET_VOICE.equals(preset)) {
            gains = PRESET_VOICE_GAINS;
        } else if (PRESET_BASS.equals(preset)) {
            gains = PRESET_BASS_GAINS;
        } else {
            gains = PRESET_FLAT_GAINS;
        }
        return gains.clone();
    }

    /** Resolves a preset name to the gains to apply; custom uses the saved bands. */
    public static int[] resolveGains(String preset, int[] customGains) {
        return PRESET_CUSTOM.equals(preset) ? customGains.clone() : getPresetGains(preset);
    }

    /** Applies every band at once. */
    public static synchronized void apply(int[] gains) {
        DynamicsProcessing effect = getEffect();
        if (effect == null) return;
        try {
            for (int band = 0; band < BAND_COUNT; band++) {
                int gain = band < gains.length ? clampGain(gains[band]) : 0;
                effect.setPreEqBandAllChannelsTo(band, newBand(band, gain));
            }
        } catch (RuntimeException e) {
            Log.e(TAG, "apply failed", e);
            releaseEffect();
        }
    }

    /** Applies a single band, for live slider changes. */
    public static synchronized void setBand(int band, int gain) {
        DynamicsProcessing effect = getEffect();
        if (effect == null || band < 0 || band >= BAND_COUNT) return;
        try {
            effect.setPreEqBandAllChannelsTo(band, newBand(band, clampGain(gain)));
        } catch (RuntimeException e) {
            Log.e(TAG, "setBand failed", e);
            releaseEffect();
        }
    }

    private static DynamicsProcessing.EqBand newBand(int band, int gain) {
        return new DynamicsProcessing.EqBand(true, BAND_EDGES[band], gain);
    }

    private static synchronized DynamicsProcessing getEffect() {
        if (sEffect != null) return sEffect;
        try {
            DynamicsProcessing.Config config = new DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    2 /* channelCount */,
                    true /* preEqInUse */, BAND_COUNT,
                    false /* mbcInUse */, 0,
                    false /* postEqInUse */, 0,
                    true /* limiterInUse */).build();
            for (int ch = 0; ch < 2; ch++) {
                DynamicsProcessing.Channel channel = config.getChannelByChannelIndex(ch);
                for (int band = 0; band < BAND_COUNT; band++) {
                    channel.setPreEqBand(band, newBand(band, 0));
                }
            }
            DynamicsProcessing effect = new DynamicsProcessing(0 /* priority */,
                    0 /* global output mix */, config);
            sEffect = effect;
            effect.setEnabled(true);
        } catch (RuntimeException e) {
            Log.e(TAG, "effect unavailable", e);
            releaseEffect();
        }
        return sEffect;
    }

    private static void releaseEffect() {
        if (sEffect != null) {
            try {
                sEffect.release();
            } catch (RuntimeException ignored) {
                // already gone
            }
            sEffect = null;
        }
    }
}
