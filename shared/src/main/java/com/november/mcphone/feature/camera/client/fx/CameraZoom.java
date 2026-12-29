package com.november.mcphone.feature.camera.client.fx;

import com.november.mcphone.core.client.PhoneClientSettings;

/**
 * Smooth exponential optical zoom controller for Camera & Camcorder viewfinder modes.
 */
public final class CameraZoom {

    public static final float MIN_ZOOM = 1.0f;
    public static final float MAX_ZOOM = 6.0f;
    private static final float BASE_STEP = 0.25f;
    private static final float LERP_RATE = 14.0f;

    private static float targetZoom = MIN_ZOOM;
    private static float currentZoom = MIN_ZOOM;
    private static long lastStepNs = 0L;

    private CameraZoom() {}

    public static void onScroll(double scrollY) {
        onScroll(scrollY, PhoneClientSettings.zoomSensitivity());
    }

    public static synchronized void onScroll(double scrollY, int sensitivityPercent) {
        if (scrollY == 0.0) return;
        float mult = Math.max(0.4f, Math.min(2.5f, sensitivityPercent / 100.0f));
        float step = (float) (scrollY * BASE_STEP * mult);
        // Logarithmic feel at higher zoom factors
        float scaled = step * Math.max(1.0f, targetZoom * 0.55f);
        targetZoom = clamp(targetZoom + scaled);
    }

    public static synchronized void setTarget(float zoom) {
        targetZoom = clamp(zoom);
    }

    public static synchronized float tick() {
        return tick(System.nanoTime());
    }

    public static synchronized float tick(long nowNs) {
        if (lastStepNs == 0L) {
            lastStepNs = nowNs;
            currentZoom = targetZoom;
            return currentZoom;
        }
        double dt = Math.max(0.001, Math.min(0.1, (nowNs - lastStepNs) / 1.0e9));
        lastStepNs = nowNs;
        float alpha = (float) (1.0 - Math.exp(-LERP_RATE * dt));
        currentZoom += (targetZoom - currentZoom) * alpha;
        if (Math.abs(targetZoom - currentZoom) < 0.003f) {
            currentZoom = targetZoom;
        }
        return currentZoom;
    }

    public static synchronized float currentZoom() {
        return currentZoom;
    }

    public static synchronized float targetZoom() {
        return targetZoom;
    }

    public static synchronized double applyToFov(double baseFov) {
        return baseFov / Math.max(MIN_ZOOM, currentZoom);
    }

    public static synchronized void reset() {
        targetZoom = MIN_ZOOM;
        currentZoom = MIN_ZOOM;
        lastStepNs = 0L;
    }

    public static float clamp(float z) {
        return Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, z));
    }
}
