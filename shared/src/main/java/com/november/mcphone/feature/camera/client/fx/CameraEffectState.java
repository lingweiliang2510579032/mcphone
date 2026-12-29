package com.november.mcphone.feature.camera.client.fx;

import com.november.mcphone.core.client.PhoneClientSettings;

/**
 * Tracks the currently active camera/camcorder visual effect preset and night-vision override.
 */
public final class CameraEffectState {

    private static CameraEffectPreset preset = CameraEffectPreset.STANDARD;
    private static boolean nightVisionOverride = false;
    private static boolean initializedFromSettings = false;

    private CameraEffectState() {}

    public static synchronized void ensureInitialized() {
        if (initializedFromSettings) return;
        initializedFromSettings = true;
        applyPreset(CameraEffectPreset.fromId(PhoneClientSettings.defaultPresetId()), false);
    }

    public static synchronized CameraEffectPreset activePreset() {
        ensureInitialized();
        return preset;
    }

    public static synchronized void applyPreset(CameraEffectPreset next, boolean saveAsDefault) {
        CameraEffectPreset clean = next == null ? CameraEffectPreset.STANDARD : next;
        preset = clean;
        nightVisionOverride = clean.defaultNightVision();
        initializedFromSettings = true;
        if (saveAsDefault) {
            PhoneClientSettings.setDefaultPresetId(clean.name());
        }
    }

    public static synchronized CameraEffectPreset cyclePreset() {
        ensureInitialized();
        CameraEffectPreset next = preset.next();
        applyPreset(next, true);
        return next;
    }

    public static synchronized boolean isNightVisionEnabled() {
        ensureInitialized();
        return nightVisionOverride;
    }

    public static synchronized boolean toggleNightVision() {
        ensureInitialized();
        nightVisionOverride = !nightVisionOverride;
        return nightVisionOverride;
    }

    public static synchronized void setNightVision(boolean enabled) {
        ensureInitialized();
        nightVisionOverride = enabled;
    }

    public static synchronized void reloadDefaultFromSettings() {
        applyPreset(CameraEffectPreset.fromId(PhoneClientSettings.defaultPresetId()), false);
    }
}
