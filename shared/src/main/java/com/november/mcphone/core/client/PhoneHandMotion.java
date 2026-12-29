package com.november.mcphone.core.client;

import com.november.mcphone.core.PhoneItem;
import net.minecraft.world.entity.player.Player;

/**
 * Smooth first-person raise/lower progress curve for holding a phone device.
 * Enabled only when {@link PhoneClientSettings#handRaiseAnimation()} is true.
 */
public final class PhoneHandMotion {

    public static final long DURATION_NS = 300_000_000L;

    private static boolean initialized = false;
    private static boolean targetRaised = false;
    private static long beganNs = 0L;
    private static float startProgress = 0.0f;

    private PhoneHandMotion() {}

    public static boolean isHoldingPhone(Player player) {
        if (player == null) return false;
        return PhoneItem.isDevice(player.getMainHandItem()) || PhoneItem.isDevice(player.getOffhandItem());
    }

    public static void setRaised(boolean raisedNow) {
        setRaised(raisedNow, System.nanoTime());
    }

    public static synchronized void setRaised(boolean raisedNow, long nowNs) {
        if (!initialized) {
            initialized = true;
            targetRaised = raisedNow;
            startProgress = raisedNow ? 1.0f : 0.0f;
            beganNs = nowNs - DURATION_NS;
            return;
        }
        if (targetRaised == raisedNow) return;
        startProgress = progress(nowNs);
        targetRaised = raisedNow;
        beganNs = nowNs;
    }

    public static synchronized float progress() {
        return progress(System.nanoTime());
    }

    public static synchronized float progress(long nowNs) {
        if (!initialized) return 0.0f;
        float target = targetRaised ? 1.0f : 0.0f;
        long elapsed = Math.max(0L, nowNs - beganNs);
        if (elapsed >= DURATION_NS) {
            return target;
        }
        double d = Math.max(0.0, Math.min(1.0, (double) elapsed / (double) DURATION_NS));
        double smooth = d * d * (3.0 - 2.0 * d);
        return (float) (startProgress + (target - startProgress) * smooth);
    }

    public static synchronized void reset() {
        initialized = false;
        targetRaised = false;
        beganNs = 0L;
        startProgress = 0.0f;
    }
}
