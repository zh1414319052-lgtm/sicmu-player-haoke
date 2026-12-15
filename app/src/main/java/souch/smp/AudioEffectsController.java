/*
 * SicMu Player - Lightweight music player for Android
 * Copyright (C) 2026  Haoke Community Optimization
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package souch.smp;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;
import android.preference.PreferenceManager;
import android.util.Log;

/**
 * Lightweight native Android AudioEffect Equalizer & BassBoost controller (zero extra dependencies).
 * Provides curated presets (Off, Flat, Clear Voice for audiobooks/podcasts, Night Bass, Pop/Rock,
 * Acoustic, Custom) plus persisted 5-band custom offsets & bass boost strength.
 */
public class AudioEffectsController {
    public static final int PRESET_OFF = 0;
    public static final int PRESET_FLAT = 1;
    public static final int PRESET_VOICE = 2;
    public static final int PRESET_NIGHT_BASS = 3;
    public static final int PRESET_POP_ROCK = 4;
    public static final int PRESET_ACOUSTIC = 5;
    public static final int PRESET_CUSTOM = 6;

    private static final String KEY_EQ_PRESET = "HAOKE_EQ_PRESET";
    private static final String KEY_EQ_BASS = "HAOKE_EQ_BASS";
    private static final String KEY_EQ_CUSTOM_PREFIX = "HAOKE_EQ_BAND_";

    // Curated 5-band curves in millibels (mB, scaled cleanly to device band range)
    private static final short[][] CURVES_MB = new short[][]{
            { 0, 0, 0, 0, 0 },           // OFF
            { 0, 0, 0, 0, 0 },           // FLAT
            { -250, 50, 350, 400, 150 }, // VOICE (clear speech / audiobook / podcast)
            { 450, 250, 0, -100, -150 }, // NIGHT_BASS (warm low-volume listening)
            { 300, 150, -50, 200, 350 }, // POP_ROCK
            { 150, 100, 50, 150, 200 },  // ACOUSTIC
    };

    private final Context context;
    private Equalizer equalizer;
    private BassBoost bassBoost;
    private int attachedSessionId = -1;

    public AudioEffectsController(Context context) {
        this.context = context.getApplicationContext();
    }

    @SuppressWarnings("deprecation")
    private SharedPreferences prefs() {
        return PreferenceManager.getDefaultSharedPreferences(context);
    }

    public int getPreset() {
        return Math.max(0, Math.min(PRESET_CUSTOM, prefs().getInt(KEY_EQ_PRESET, PRESET_OFF)));
    }

    public int getBassStrength() {
        return Math.max(0, Math.min(1000, prefs().getInt(KEY_EQ_BASS, 0)));
    }

    public int getCustomBandLevel(int bandIndex, int fallbackMb) {
        return prefs().getInt(KEY_EQ_CUSTOM_PREFIX + bandIndex, fallbackMb);
    }

    public synchronized void attachToSession(int audioSessionId) {
        if (audioSessionId <= 0) return;
        if (equalizer != null && attachedSessionId == audioSessionId) {
            applyCurrentSettings();
            return;
        }
        release();
        attachedSessionId = audioSessionId;
        try {
            equalizer = new Equalizer(0, audioSessionId);
        } catch (Throwable t) {
            Log.w("AudioEffects", "Equalizer unavailable: " + t.getMessage());
            equalizer = null;
        }
        try {
            bassBoost = new BassBoost(0, audioSessionId);
        } catch (Throwable t) {
            Log.w("AudioEffects", "BassBoost unavailable: " + t.getMessage());
            bassBoost = null;
        }
        applyCurrentSettings();
    }

    public synchronized void setPreset(int preset) {
        int clamped = Math.max(0, Math.min(PRESET_CUSTOM, preset));
        prefs().edit().putInt(KEY_EQ_PRESET, clamped).apply();
        if (clamped == PRESET_NIGHT_BASS && getBassStrength() == 0) {
            prefs().edit().putInt(KEY_EQ_BASS, 400).apply();
        } else if (clamped == PRESET_OFF || clamped == PRESET_FLAT || clamped == PRESET_VOICE) {
            prefs().edit().putInt(KEY_EQ_BASS, 0).apply();
        }
        applyCurrentSettings();
    }

    public synchronized void setCustomBandLevel(short band, short levelMb) {
        prefs().edit()
                .putInt(KEY_EQ_PRESET, PRESET_CUSTOM)
                .putInt(KEY_EQ_CUSTOM_PREFIX + band, levelMb)
                .apply();
        applyCurrentSettings();
    }

    public synchronized void setBassStrength(int strength0To1000) {
        int clamped = Math.max(0, Math.min(1000, strength0To1000));
        SharedPreferences.Editor ed = prefs().edit().putInt(KEY_EQ_BASS, clamped);
        if (clamped > 0 && getPreset() == PRESET_OFF) {
            ed.putInt(KEY_EQ_PRESET, PRESET_CUSTOM);
        }
        ed.apply();
        applyCurrentSettings();
    }

    public synchronized void applyCurrentSettings() {
        int preset = getPreset();
        boolean enabled = preset != PRESET_OFF;

        if (equalizer != null) {
            try {
                equalizer.setEnabled(enabled);
                if (enabled) {
                    short numBands = equalizer.getNumberOfBands();
                    short[] range = equalizer.getBandLevelRange();
                    short minMb = range != null && range.length >= 2 ? range[0] : -1500;
                    short maxMb = range != null && range.length >= 2 ? range[1] : 1500;
                    for (short b = 0; b < numBands; b++) {
                        int desiredMb;
                        if (preset == PRESET_CUSTOM) {
                            desiredMb = getCustomBandLevel(b, 0);
                        } else {
                            short[] curve = CURVES_MB[Math.min(preset, CURVES_MB.length - 1)];
                            int idx = numBands <= 1 ? 0 : (b * (curve.length - 1)) / (numBands - 1);
                            desiredMb = curve[idx];
                        }
                        short clamped = (short) Math.max(minMb, Math.min(maxMb, desiredMb));
                        equalizer.setBandLevel(b, clamped);
                    }
                }
            } catch (Throwable t) {
                Log.w("AudioEffects", "applyEqualizer failed: " + t.getMessage());
            }
        }

        if (bassBoost != null) {
            try {
                int strength = getBassStrength();
                boolean bassOn = enabled && strength > 0;
                bassBoost.setEnabled(bassOn);
                if (bassOn && bassBoost.getStrengthSupported()) {
                    bassBoost.setStrength((short) strength);
                }
            } catch (Throwable t) {
                Log.w("AudioEffects", "applyBassBoost failed: " + t.getMessage());
            }
        }
    }

    public synchronized int getNumberOfBands() {
        if (equalizer == null) return 5;
        try {
            return Math.min(5, Math.max(1, equalizer.getNumberOfBands()));
        } catch (Throwable t) {
            return 5;
        }
    }

    public synchronized short[] getBandLevelRange() {
        if (equalizer != null) {
            try {
                short[] r = equalizer.getBandLevelRange();
                if (r != null && r.length >= 2) return r;
            } catch (Throwable ignored) {
            }
        }
        return new short[]{ -1500, 1500 };
    }

    public synchronized int getCenterFreqHz(short band) {
        if (equalizer != null) {
            try {
                return equalizer.getCenterFreq(band) / 1000;
            } catch (Throwable ignored) {
            }
        }
        int[] defaults = { 60, 230, 910, 3600, 14000 };
        return defaults[Math.max(0, Math.min(defaults.length - 1, band))];
    }

    public synchronized short getCurrentBandLevel(short band) {
        int preset = getPreset();
        if (equalizer != null && preset != PRESET_OFF) {
            try {
                return equalizer.getBandLevel(band);
            } catch (Throwable ignored) {
            }
        }
        if (preset == PRESET_CUSTOM) {
            return (short) getCustomBandLevel(band, 0);
        }
        short[] curve = CURVES_MB[Math.min(preset, CURVES_MB.length - 1)];
        return curve[Math.max(0, Math.min(curve.length - 1, band))];
    }

    public synchronized void release() {
        if (equalizer != null) {
            try {
                equalizer.release();
            } catch (Throwable ignored) {
            }
            equalizer = null;
        }
        if (bassBoost != null) {
            try {
                bassBoost.release();
            } catch (Throwable ignored) {
            }
            bassBoost = null;
        }
        attachedSessionId = -1;
    }
}
