package com.november.mcphone.feature.camera.client.fx;

import java.util.Locale;

/**
 * Visual filter presets available in Camera and Camcorder viewfinder modes.
 */
public enum CameraEffectPreset {
    STANDARD(
            "standard",
            "mcphone.camera.preset.standard",
            "STD",
            false,
            1.0f, 1.0f, 1.0f,
            0.0f, 0.08f, 0.0f, 0.0f, 0.0f, 0.0f),
    OUTLAST_DV(
            "outlast_dv",
            "mcphone.camera.preset.outlast_dv",
            "IR-DV",
            true,
            0.22f, 1.0f, 0.36f,
            0.35f, 0.55f, 0.30f, 0.0f, 0.25f, 0.0f),
    VHS_RETRO(
            "vhs_retro",
            "mcphone.camera.preset.vhs",
            "VHS",
            false,
            1.05f, 0.96f, 0.88f,
            0.55f, 0.36f, 0.24f, 0.55f, 0.05f, 0.0f),
    CCTV(
            "cctv",
            "mcphone.camera.preset.cctv",
            "CCTV",
            false,
            0.88f, 0.96f, 0.92f,
            0.65f, 0.44f, 0.36f, 0.0f, 1.0f, 0.0f),
    CINEMA(
            "cinema",
            "mcphone.camera.preset.cinema",
            "2.39:1",
            false,
            0.98f, 1.00f, 1.06f,
            0.0f, 0.42f, 0.05f, 0.0f, 0.08f, 1.0f),
    TACTICAL(
            "tactical",
            "mcphone.camera.preset.tactical",
            "TAC-NV",
            true,
            0.34f, 1.0f, 0.58f,
            0.20f, 0.48f, 0.14f, 0.0f, 0.15f, 0.0f);

    private final String id;
    private final String translationKey;
    private final String badge;
    private final boolean defaultNightVision;
    private final float tintR;
    private final float tintG;
    private final float tintB;
    private final float scanline;
    private final float vignette;
    private final float grain;
    private final float chromatic;
    private final float monochrome;
    private final float letterbox;

    CameraEffectPreset(String id,
                       String translationKey,
                       String badge,
                       boolean defaultNightVision,
                       float tintR,
                       float tintG,
                       float tintB,
                       float scanline,
                       float vignette,
                       float grain,
                       float chromatic,
                       float monochrome,
                       float letterbox) {
        this.id = id;
        this.translationKey = translationKey;
        this.badge = badge;
        this.defaultNightVision = defaultNightVision;
        this.tintR = tintR;
        this.tintG = tintG;
        this.tintB = tintB;
        this.scanline = scanline;
        this.vignette = vignette;
        this.grain = grain;
        this.chromatic = chromatic;
        this.monochrome = monochrome;
        this.letterbox = letterbox;
    }

    public String id() { return id; }
    public String translationKey() { return translationKey; }
    public String badge() { return badge; }
    public boolean defaultNightVision() { return defaultNightVision; }
    public float tintR() { return tintR; }
    public float tintG() { return tintG; }
    public float tintB() { return tintB; }
    public float scanline() { return scanline; }
    public float vignette() { return vignette; }
    public float grain() { return grain; }
    public float chromatic() { return chromatic; }
    public float monochrome() { return monochrome; }
    public float letterbox() { return letterbox; }

    public CameraEffectPreset next() {
        CameraEffectPreset[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    public static CameraEffectPreset fromId(String raw) {
        if (raw == null || raw.isBlank()) return STANDARD;
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (CameraEffectPreset preset : values()) {
            if (preset.name().equalsIgnoreCase(norm) || preset.id.equals(norm)) {
                return preset;
            }
        }
        return STANDARD;
    }
}
