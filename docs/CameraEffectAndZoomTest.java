import com.november.mcphone.core.client.PhoneClientSettings;
import com.november.mcphone.feature.camera.client.fx.CameraEffectPreset;
import com.november.mcphone.feature.camera.client.fx.CameraEffectState;
import com.november.mcphone.feature.camera.client.fx.CameraZoom;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Assertions for camera/camcorder visual presets, night-vision state and optical zoom math.
 */
public final class CameraEffectAndZoomTest {

    private static int checks = 0;
    private static final List<String> failures = new ArrayList<>();

    private static void check(boolean cond, String what) {
        checks++;
        if (!cond) failures.add(what);
    }

    private static void near(double actual, double expected, double eps, String what) {
        checks++;
        if (Math.abs(actual - expected) > eps) {
            failures.add(what + " expected=" + expected + " actual=" + actual);
        }
    }

    public static void main(String[] args) {
        CameraEffectPreset[] all = CameraEffectPreset.values();
        check(all.length == 6, "6 visual presets defined");

        Set<CameraEffectPreset> seen = EnumSet.noneOf(CameraEffectPreset.class);
        CameraEffectPreset cur = CameraEffectPreset.STANDARD;
        for (int i = 0; i < all.length; i++) {
            seen.add(cur);
            check(cur.id() != null && !cur.id().isBlank(), "preset has id");
            check(cur.badge() != null && !cur.badge().isBlank(), "preset has badge");
            check(cur.translationKey().startsWith("mcphone.camera.preset."), "preset key prefix");
            cur = cur.next();
        }
        check(seen.size() == all.length, "next() covers every preset");
        check(cur == CameraEffectPreset.STANDARD, "next() wraps back to STANDARD");

        check(CameraEffectPreset.fromId(null) == CameraEffectPreset.STANDARD, "fromId(null) -> STANDARD");
        check(CameraEffectPreset.fromId("unknown_preset") == CameraEffectPreset.STANDARD, "fromId(unknown) -> STANDARD");
        check(CameraEffectPreset.fromId("outlast_dv") == CameraEffectPreset.OUTLAST_DV, "fromId(outlast_dv)");
        check(CameraEffectPreset.fromId("VHS_RETRO") == CameraEffectPreset.VHS_RETRO, "fromId(VHS_RETRO)");
        check(CameraEffectPreset.OUTLAST_DV.defaultNightVision(), "OUTLAST_DV defaults NV on");
        check(CameraEffectPreset.TACTICAL.defaultNightVision(), "TACTICAL defaults NV on");
        check(!CameraEffectPreset.STANDARD.defaultNightVision(), "STANDARD defaults NV off");

        CameraEffectState.applyPreset(CameraEffectPreset.OUTLAST_DV, false);
        check(CameraEffectState.activePreset() == CameraEffectPreset.OUTLAST_DV, "applied OUTLAST_DV");
        check(CameraEffectState.isNightVisionEnabled(), "NV active after OUTLAST_DV");
        check(!CameraEffectState.toggleNightVision(), "toggle NV off");
        check(CameraEffectState.toggleNightVision(), "toggle NV back on");

        CameraEffectState.applyPreset(CameraEffectPreset.STANDARD, false);
        PhoneClientSettings.setDefaultPresetId("standard");

        CameraZoom.reset();
        near(CameraZoom.currentZoom(), CameraZoom.MIN_ZOOM, 1e-4, "zoom reset to 1x");
        CameraZoom.onScroll(2.0, 100);
        check(CameraZoom.targetZoom() > CameraZoom.MIN_ZOOM, "positive scroll increases target zoom");

        for (int i = 0; i < 60; i++) {
            CameraZoom.onScroll(1.0, 200);
        }
        near(CameraZoom.targetZoom(), CameraZoom.MAX_ZOOM, 1e-4, "zoom clamped to MAX_ZOOM");

        for (int i = 0; i < 80; i++) {
            CameraZoom.onScroll(-1.0, 200);
        }
        near(CameraZoom.targetZoom(), CameraZoom.MIN_ZOOM, 1e-4, "zoom clamped back to MIN_ZOOM");

        CameraZoom.reset();
        CameraZoom.setTarget(2.0f);
        long t = 1_000_000_000L;
        CameraZoom.tick(t);
        float prev = CameraZoom.currentZoom();
        for (int i = 1; i <= 30; i++) {
            t += 30_000_000L;
            float z = CameraZoom.tick(t);
            check(z >= prev - 1e-5f, "zoom interpolates monotonically toward 2.0");
            prev = z;
        }
        near(CameraZoom.currentZoom(), 2.0f, 0.02, "zoom settles at 2.0x");
        near(CameraZoom.applyToFov(70.0), 35.0, 0.35, "FOV halves at 2.0x zoom");
        CameraZoom.reset();

        if (!failures.isEmpty()) {
            System.err.println("FAIL " + failures.size() + " / " + checks);
            failures.forEach(f -> System.err.println("  - " + f));
            System.exit(1);
        }
        System.out.println("CameraEffectAndZoomTest PASS (" + checks + " checks)");
    }
}
