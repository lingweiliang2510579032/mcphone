package com.november.mcphone.feature.recorder.client;

import com.november.mcphone.core.PhoneLocation;
import com.november.mcphone.core.client.PhoneKeys;
import com.november.mcphone.feature.camera.client.CameraMode;
import com.november.mcphone.feature.camera.client.fx.CameraEffectPreset;
import com.november.mcphone.feature.camera.client.fx.CameraEffectState;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Global keyboard handler for video recording toggle, pause/resume, instant replay export,
 * night vision toggle, and visual effect preset cycling.
 */
public final class VideoKeyHandler {

    private VideoKeyHandler() {}

    public static void tick() {
        boolean toggleRec = false;
        while (PhoneKeys.VIDEO_RECORD_TOGGLE.consumeClick()) toggleRec = true;

        boolean pauseRec = false;
        while (PhoneKeys.VIDEO_RECORD_PAUSE.consumeClick()) pauseRec = true;

        boolean saveReplay = false;
        while (PhoneKeys.VIDEO_SAVE_REPLAY.consumeClick()) saveReplay = true;

        boolean toggleNv = false;
        while (PhoneKeys.CAMERA_NIGHT_VISION.consumeClick()) toggleNv = true;

        boolean cyclePreset = false;
        while (PhoneKeys.CAMERA_PRESET_CYCLE.consumeClick()) cyclePreset = true;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null) return;

        if (toggleRec) {
            if (VideoRecorder.isRecordingOrPaused() || PhoneLocation.find(mc.player).isPresent() || CameraMode.isActive()) {
                VideoRecorder.toggleRecording();
            }
        }

        if (pauseRec && VideoRecorder.isRecordingOrPaused()) {
            VideoRecorder.togglePause();
        }

        if (saveReplay && (VideoRecorder.isRecordingOrPaused() || PhoneLocation.find(mc.player).isPresent())) {
            VideoRecorder.saveReplayClip();
        }

        if (toggleNv && (CameraMode.isActive() || VideoRecorder.isRecordingOrPaused())) {
            boolean enabled = CameraEffectState.toggleNightVision();
            mc.player.displayClientMessage(
                    Component.translatable(enabled ? "mcphone.camera.nv.on" : "mcphone.camera.nv.off"), true);
        }

        if (cyclePreset && (CameraMode.isActive() || VideoRecorder.isRecordingOrPaused())) {
            CameraEffectPreset preset = CameraEffectState.cyclePreset();
            mc.player.displayClientMessage(
                    Component.translatable("mcphone.camera.preset.switched",
                            Component.translatable(preset.translationKey())), true);
        }
    }
}
