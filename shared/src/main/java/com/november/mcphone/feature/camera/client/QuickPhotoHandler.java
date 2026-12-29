package com.november.mcphone.feature.camera.client;

import com.november.mcphone.core.PhoneLocation;
import com.november.mcphone.core.client.PhoneClientSettings;
import com.november.mcphone.core.client.PhoneKeys;
import com.november.mcphone.feature.recorder.client.VideoRecorder;
import net.minecraft.client.Minecraft;

/**
 * Global Quick Photo shortcut handler: takes a clean snapshot (or snapshot during active video
 * recording) or opens the Camera viewfinder depending on {@link PhoneClientSettings#quickPhotoMode()}.
 */
public final class QuickPhotoHandler {

    private static volatile boolean oneShotActive = false;

    private QuickPhotoHandler() {}

    public static boolean isOneShotActive() {
        return oneShotActive;
    }

    public static void clearOneShot() {
        oneShotActive = false;
    }

    public static void tick() {
        boolean pressed = false;
        while (PhoneKeys.QUICK_PHOTO.consumeClick()) {
            pressed = true;
        }
        if (!pressed) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null) return;

        if (VideoRecorder.isRecordingOrPaused() && !CameraMode.isActive()) {
            VideoRecorder.takeSnapshot();
            return;
        }

        if (CameraMode.isActive()) {
            CameraMode.requestCapture();
            return;
        }

        if (PhoneLocation.find(mc.player).isEmpty()) return;

        if (PhoneClientSettings.quickPhotoMode() == PhoneClientSettings.QuickPhotoMode.VIEWFINDER) {
            oneShotActive = false;
            CameraMode.enter();
        } else {
            oneShotActive = true;
            CameraMode.enter();
            CameraMode.requestCapture();
        }
    }
}
