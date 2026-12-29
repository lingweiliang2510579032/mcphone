package com.november.mcphone.feature.recorder.client;

import com.november.mcphone.api.client.ui.IPhonePage;
import com.november.mcphone.core.client.AppOptions;
import com.november.mcphone.core.client.PhoneApp;
import com.november.mcphone.core.client.PhoneClientSettings;
import com.november.mcphone.feature.camera.client.fx.CameraEffectState;

/**
 * Optional Camcorder app for OBS-like recording, instant replay buffer,
 * and night-vision viewfinder controls (store-installable by default).
 */
public final class CamcorderApp extends PhoneApp {

    public CamcorderApp() {
        super("camcorder");

        AppOptions.register(getId(), new AppOptions.Toggle(
                "mcphone.camera.option.night_vision",
                "mcphone.gui.on",
                "mcphone.gui.off",
                CameraEffectState::isNightVisionEnabled,
                CameraEffectState::setNightVision));
        AppOptions.register(getId(), new AppOptions.Toggle(
                "mcphone.recorder.option.burn_fx",
                "mcphone.gui.on",
                "mcphone.gui.off",
                PhoneClientSettings::burnEffectsIntoVideo,
                PhoneClientSettings::setBurnEffectsIntoVideo));
        AppOptions.register(getId(), new AppOptions.Toggle(
                "mcphone.recorder.option.overlay",
                "mcphone.gui.on",
                "mcphone.gui.off",
                PhoneClientSettings::recorderOverlay,
                PhoneClientSettings::setRecorderOverlay));
    }

    @Override
    public boolean isPreinstalled() {
        return false;
    }

    @Override
    public boolean isSystemApp() {
        return false;
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public IPhonePage openPage() {
        return new CamcorderPage();
    }

    @Override
    public void onPress() {
        // Rendered via openPage() inside the phone.
    }
}
