package com.november.mcphone.feature.camera.client.fx;

import com.november.mcphone.core.client.PhoneClientSettings;
import com.november.mcphone.core.client.PhoneKeys;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * Renders camera/camcorder visual effects (GLSL post-chain with safe 2D GuiGraphics fallback)
 * and the tactical / Outlast-inspired DV viewfinder HUD telemetry.
 */
public final class CameraEffectRenderer {

    public interface ShaderBackend {
        boolean apply(CameraEffectPreset preset,
                      boolean nightVision,
                      float nvIntensity,
                      float partialTick,
                      float timeSec);

        void dispose();
    }

    private static volatile ShaderBackend shaderBackend;

    private CameraEffectRenderer() {}

    public static void setShaderBackend(ShaderBackend backend) {
        shaderBackend = backend;
    }

    public static void disposeShader() {
        ShaderBackend b = shaderBackend;
        if (b != null) b.dispose();
    }

    /**
     * Applies full-screen optical visual effect (GLSL post shader when active, or 2D fallback overlay).
     */
    public static void applyPostEffect(GuiGraphics g, int w, int h, float partialTick) {
        CameraEffectPreset preset = CameraEffectState.activePreset();
        boolean nv = CameraEffectState.isNightVisionEnabled();
        if (preset == CameraEffectPreset.STANDARD && !nv) {
            return;
        }

        float nvIntensity = PhoneClientSettings.nightVisionIntensity() / 100.0f;
        float timeSec = (System.currentTimeMillis() % 1_000_000L) / 1000.0f;

        boolean shaderApplied = false;
        ShaderBackend backend = shaderBackend;
        if (backend != null) {
            g.flush();
            shaderApplied = backend.apply(preset, nv, nvIntensity, partialTick, timeSec);
        }

        if (!shaderApplied) {
            renderFallback2dFilter(g, w, h, preset, nv, nvIntensity);
        }

        // Cinema 2.39:1 widescreen matte bars always draw cleanly regardless of shader backend.
        if (preset.letterbox() > 0.5f) {
            int barH = Math.max(8, (int) (h * 0.115f));
            g.fill(0, 0, w, barH, 0xFF000000);
            g.fill(0, h - barH, w, h, 0xFF000000);
        }
    }

    private static void renderFallback2dFilter(GuiGraphics g, int w, int h,
                                               CameraEffectPreset preset,
                                               boolean nv,
                                               float nvIntensity) {
        if (nv) {
            int greenAlpha = Math.max(24, Math.min(125, (int) (46 + 62 * nvIntensity)));
            g.fill(0, 0, w, h, (greenAlpha << 24) | 0x26C84C);
        }

        switch (preset) {
            case CCTV -> g.fill(0, 0, w, h, 0x3A202428);
            case VHS_RETRO -> g.fill(0, 0, w, h, 0x26281A10);
            case CINEMA -> g.fill(0, 0, w, h, 0x1A0C1C28);
            case TACTICAL -> {
                if (!nv) g.fill(0, 0, w, h, 0x2214382E);
            }
            case OUTLAST_DV -> {
                if (!nv) g.fill(0, 0, w, h, 0x2610361C);
            }
            default -> {}
        }

        // Horizontal scanlines
        if (preset.scanline() > 0.05f) {
            int alpha = Math.max(10, Math.min(48, (int) (preset.scanline() * 44)));
            int col = (alpha << 24);
            for (int y = 0; y < h; y += 3) {
                g.fill(0, y, w, y + 1, col);
            }
        }

        // Soft rectangular perimeter vignette
        if (preset.vignette() > 0.05f) {
            int baseAlpha = Math.min(140, (int) (preset.vignette() * 115));
            int border = Math.max(12, Math.min(w, h) / 14);
            for (int step = 0; step < 3; step++) {
                int a = (baseAlpha * (3 - step)) / 5;
                int inset = (border * step) / 3;
                int thick = Math.max(4, border / 3);
                int c = (a << 24);
                g.fill(inset, inset, w - inset, inset + thick, c);
                g.fill(inset, h - inset - thick, w - inset, h - inset, c);
                g.fill(inset, inset + thick, inset + thick, h - inset - thick, c);
                g.fill(w - inset - thick, inset + thick, w - inset, h - inset - thick, c);
            }
        }
    }

    /**
     * Draws compact camcorder / Outlast-style viewfinder telemetry HUD (timecode, IR indicator,
     * zoom scale, battery bar, preset tag, key hints).
     */
    public static void renderViewfinderTelemetry(GuiGraphics g,
                                                 Font font,
                                                 int w,
                                                 int h,
                                                 boolean isRecording,
                                                 boolean isPaused,
                                                 long recordedElapsedMs,
                                                 String backendTag,
                                                 boolean camcorderMode) {
        int margin = Math.max(8, (int) (Math.min(w, h) * 0.04f)) + 6;
        CameraEffectPreset preset = CameraEffectState.activePreset();
        boolean nv = CameraEffectState.isNightVisionEnabled();
        float zoom = CameraZoom.currentZoom();

        int hudGreen = nv ? 0xFFA4FFB8 : 0xFFE6F2FF;
        int dimText = nv ? 0xFF6CD984 : 0xFF9FB4C8;

        // Top-left status + timecode
        String statusLabel;
        int statusDotColor;
        if (isRecording) {
            if (isPaused) {
                statusLabel = "PAUSED";
                statusDotColor = 0xFFFFC107;
            } else {
                boolean blink = ((System.currentTimeMillis() / 450L) % 2L) == 0L;
                statusLabel = "REC";
                statusDotColor = blink ? 0xFFFF3344 : 0x66AA1122;
            }
        } else {
            statusLabel = camcorderMode ? "STBY" : "PHOTO";
            statusDotColor = camcorderMode ? 0xFF3CE88A : 0xFF7DD3FC;
        }

        g.fill(margin, margin, margin + 6, margin + 6, statusDotColor);
        g.drawString(font, statusLabel, margin + 10, margin - 1, hudGreen, true);

        if (camcorderMode || isRecording) {
            String tc = formatTimecode(recordedElapsedMs);
            g.drawString(font, tc, margin + 10 + font.width(statusLabel) + 8, margin - 1, hudGreen, true);
        }

        // Preset badge on second line top-left
        String presetLabel = "[" + preset.badge() + "] " + Component.translatable(preset.translationKey()).getString();
        g.drawString(font, presetLabel, margin, margin + font.lineHeight + 3, dimText, true);

        // Top-right: Night-Vision pill + Battery icon + Backend badge
        String nvText = nv ? "NV:ON" : "NV:OFF";
        int nvCol = nv ? 0xFF4ADE80 : 0xFF7C8B9E;
        int rx = w - margin;
        int batW = 24;
        int batX = rx - batW;
        int batY = margin;
        // Battery shell + 4 power segments
        g.fill(batX, batY, batX + batW - 2, batY + 8, 0x8818222C);
        g.fill(batX + batW - 2, batY + 2, batX + batW, batY + 6, hudGreen);
        for (int s = 0; s < 3; s++) {
            g.fill(batX + 2 + s * 6, batY + 2, batX + 6 + s * 6, batY + 6, nv ? 0xFF56F88C : 0xFF60C8F8);
        }

        int nvX = batX - font.width(nvText) - 8;
        g.drawString(font, nvText, nvX, margin - 1, nvCol, true);
        if (camcorderMode && backendTag != null && !backendTag.isEmpty()) {
            int bx = nvX - font.width(backendTag) - 8;
            g.drawString(font, backendTag, bx, margin - 1, dimText, true);
        }

        // Bottom-left: Zoom factor & scale ticks
        int botY = h - margin - font.lineHeight;
        String zoomLabel = String.format("ZOOM %.1fx", zoom);
        g.drawString(font, zoomLabel, margin, botY, hudGreen, true);

        int barX = margin + font.width(zoomLabel) + 8;
        int barW = 54;
        int barY = botY + 3;
        g.fill(barX, barY, barX + barW, barY + 2, 0x66405468);
        float zNorm = (zoom - CameraZoom.MIN_ZOOM) / (CameraZoom.MAX_ZOOM - CameraZoom.MIN_ZOOM);
        int knobX = barX + Math.max(0, Math.min(barW - 3, (int) (zNorm * (barW - 3))));
        g.fill(knobX, barY - 2, knobX + 3, barY + 4, hudGreen);

        // Bottom-right: keybind strip
        String fxKey = PhoneKeys.CAMERA_PRESET_CYCLE.translatedName().getString();
        String nvKey = PhoneKeys.CAMERA_NIGHT_VISION.translatedName().getString();
        String strip = "[" + fxKey + "] FX  [" + nvKey + "] NV  [Scroll] Zoom";
        g.drawString(font, strip, w - margin - font.width(strip), botY, dimText, true);
    }

    public static String formatTimecode(long elapsedMs) {
        long clamped = Math.max(0L, elapsedMs);
        long totalSec = clamped / 1000L;
        long hrs = totalSec / 3600L;
        long mins = (totalSec % 3600L) / 60L;
        long secs = totalSec % 60L;
        long frames = ((clamped % 1000L) * 30L) / 1000L;
        return String.format("%02d:%02d:%02d:%02d", hrs, mins, secs, frames);
    }
}
