package com.november.mcphone.feature.camera.client;

import com.november.mcphone.core.client.PhoneClientSettings;
import com.november.mcphone.feature.camera.client.fx.CameraEffectState;
import com.november.mcphone.feature.camera.client.fx.CameraZoom;
import com.november.mcphone.platform.client.CameraGui;
import net.minecraft.client.Minecraft;

/**
 * Viewfinder state machine (Photo & Camcorder viewfinders). Pure client-side.
 */
public final class CameraMode {

    private static boolean active = false;
    private static boolean camcorderMode = false;

    /** Restores player's previous F1 hideGui state on exit. */
    private static boolean savedHideGui = false;

    private static long enteredAtMs = 0L;

    private static boolean pendingCapture = false;
    private static boolean cleanFrameReady = false;

    /** Last capture timestamp for flash animation. */
    private static long flashAtMs = 0L;

    private CameraMode() {}

    public static boolean isActive() { return active; }

    public static boolean isCamcorderMode() { return active && camcorderMode; }

    public static boolean shouldHideVanillaHud() {
        if (!active) return false;
        if (camcorderMode && !PhoneClientSettings.recordHideHud()) {
            return false;
        }
        return true;
    }

    public static void enter() {
        enterInternal(false);
    }

    public static void enterCamcorder() {
        enterInternal(true);
    }

    private static void enterInternal(boolean camcorder) {
        Minecraft mc = Minecraft.getInstance();
        if (active) {
            camcorderMode = camcorder;
            return;
        }
        active = true;
        camcorderMode = camcorder;
        savedHideGui = mc.options.hideGui;
        mc.options.hideGui = shouldHideVanillaHud() && CameraGui.hideGuiWhileFraming();
        enteredAtMs = System.currentTimeMillis();
        pendingCapture = false;
        cleanFrameReady = false;
        CameraEffectState.reloadDefaultFromSettings();
    }

    public static void exit() {
        if (!active) return;

        Minecraft.getInstance().options.hideGui = savedHideGui;
        active = false;
        camcorderMode = false;
        pendingCapture = false;
        cleanFrameReady = false;
        CameraZoom.reset();
    }

    public static void requestCapture() {
        if (!active || pendingCapture) return;
        pendingCapture = true;
        cleanFrameReady = false;
    }

    /** Suppresses brackets/telemetry during the single clean screenshot frame. */
    public static boolean suppressOverlay() { return pendingCapture; }

    public static void markCleanFrame() {
        if (pendingCapture) cleanFrameReady = true;
    }

    public static boolean shouldGrabNow() { return pendingCapture && cleanFrameReady; }

    public static void finishCapture() {
        pendingCapture = false;
        cleanFrameReady = false;
        flashAtMs = System.currentTimeMillis();
    }

    public static long getEnteredAtMs() { return enteredAtMs; }
    public static long getFlashAtMs() { return flashAtMs; }
}
