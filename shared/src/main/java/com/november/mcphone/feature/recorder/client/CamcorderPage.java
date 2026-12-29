package com.november.mcphone.feature.recorder.client;

import com.november.mcphone.api.client.ui.IPhonePage;
import com.november.mcphone.api.client.ui.PhoneCanvas;
import com.november.mcphone.core.client.FontPalette;
import com.november.mcphone.core.client.PhoneClientSettings;
import com.november.mcphone.core.client.PhoneScreen;
import com.november.mcphone.core.client.PhoneTheme;
import com.november.mcphone.feature.camera.client.CameraMode;
import com.november.mcphone.feature.camera.client.fx.CameraEffectPreset;
import com.november.mcphone.feature.camera.client.fx.CameraEffectRenderer;
import com.november.mcphone.feature.camera.client.fx.CameraEffectState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.function.Supplier;

/**
 * In-phone Camcorder studio control page for live viewfinder entry, recording controls,
 * instant replay buffer export, visual effect cycling, and quick navigation to videos & settings.
 */
public final class CamcorderPage implements IPhonePage {

    private static final int PAD = 6;
    private static final int BTN_H = 15;

    private record BtnRect(int x, int y, int w, int h, Runnable action) {
        boolean hit(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final BtnRect[] buttons = new BtnRect[8];
    private int btnCount = 0;

    @Override
    public void render(PhoneCanvas c) {
        GuiGraphics g = c.graphics();
        Font font = c.font();
        int x = c.x() + PAD;
        int y = c.y() + 3;
        int w = c.width() - PAD * 2;
        btnCount = 0;

        String title = Component.translatable("mcphone.app.camcorder").getString();
        String tag = VideoRecorder.activeBackendLabel();
        g.drawString(font, title, x, y, FontPalette.title(), true);
        g.drawString(font, tag, x + w - font.width(tag), y, FontPalette.link(), false);
        y += font.lineHeight + 3;
        g.fill(x, y, x + w, y + 1, PhoneTheme.COLOR_DIVIDER);
        y += 5;

        // Live Status Card
        VideoRecorder.State st = VideoRecorder.state();
        boolean active = st == VideoRecorder.State.RECORDING || st == VideoRecorder.State.PAUSED;
        int cardH = font.lineHeight * 2 + 8;
        g.fill(x, y, x + w, y + cardH, 0x44101620);

        String stText;
        int dotCol;
        if (st == VideoRecorder.State.RECORDING) {
            stText = "REC " + CameraEffectRenderer.formatTimecode(VideoRecorder.elapsedRecordingMs());
            dotCol = ((System.currentTimeMillis() / 450L) % 2L == 0L) ? 0xFFEF4444 : 0x66991B1B;
        } else if (st == VideoRecorder.State.PAUSED) {
            stText = "PAUSED " + CameraEffectRenderer.formatTimecode(VideoRecorder.elapsedRecordingMs());
            dotCol = 0xFFFBBF24;
        } else {
            stText = Component.translatable("mcphone.camcorder.standby").getString();
            dotCol = 0xFF38BDF8;
        }
        g.fill(x + 4, y + 5, x + 9, y + 10, dotCol);
        g.drawString(font, stText, x + 13, y + 4, FontPalette.body(), false);

        String specText = PhoneClientSettings.videoResolution().id().toUpperCase()
                + " · " + PhoneClientSettings.videoFps() + "fps · "
                + Component.translatable(PhoneClientSettings.videoQuality().translationKey()).getString();
        g.drawString(font, specText, x + 4, y + font.lineHeight + 6, FontPalette.subtle(), false);
        y += cardH + 5;

        // Button 1: Enter Viewfinder
        drawButton(c, x, y, w, BTN_H,
                Component.translatable("mcphone.camcorder.viewfinder").getString(),
                () -> {
                    Minecraft mc = Minecraft.getInstance();
                    mc.setScreen(null);
                    CameraMode.enterCamcorder();
                });
        y += BTN_H + 3;

        // Buttons 2 & 3: Record Toggle + Pause
        int halfW = (w - 3) / 2;
        String recLabel = Component.translatable(active ? "mcphone.camcorder.stop" : "mcphone.camcorder.start").getString();
        drawButton(c, x, y, halfW, BTN_H, recLabel, VideoRecorder::toggleRecording);

        String pauseLabel = Component.translatable(
                st == VideoRecorder.State.PAUSED ? "mcphone.camcorder.resume" : "mcphone.camcorder.pause").getString();
        drawButton(c, x + halfW + 3, y, w - halfW - 3, BTN_H, pauseLabel, VideoRecorder::togglePause);
        y += BTN_H + 3;

        // Button 4: Save Replay
        String replayLabel = PhoneClientSettings.replayBufferEnabled()
                ? Component.translatable("mcphone.camcorder.save_replay").getString()
                : Component.translatable("mcphone.camcorder.replay_off").getString();
        drawButton(c, x, y, w, BTN_H, replayLabel, VideoRecorder::saveReplayClip);
        y += BTN_H + 4;

        // Row: Preset & Night Vision
        CameraEffectPreset preset = CameraEffectState.activePreset();
        boolean nv = CameraEffectState.isNightVisionEnabled();
        drawButton(c, x, y, halfW, BTN_H,
                "FX: " + preset.badge(),
                CameraEffectState::cyclePreset);
        drawButton(c, x + halfW + 3, y, w - halfW - 3, BTN_H,
                "NV: " + (nv ? "ON" : "OFF"),
                CameraEffectState::toggleNightVision);
        y += BTN_H + 4;

        // Bottom quick nav: Videos Tab & Settings Page
        drawButton(c, x, y, halfW, BTN_H,
                Component.translatable("mcphone.gallery.tab.videos").getString(),
                () -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc.screen instanceof PhoneScreen ps) {
                        ps.openGalleryVideos();
                    }
                });
        drawButton(c, x + halfW + 3, y, w - halfW - 3, BTN_H,
                Component.translatable("mcphone.camcorder.settings").getString(),
                () -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc.screen instanceof PhoneScreen ps) {
                        ps.navigateTo(PhoneScreen.Mode.CAMERA_RECORDER_SETTINGS);
                    }
                });
    }

    private void drawButton(PhoneCanvas c, int x, int y, int w, int h, String text, Runnable action) {
        boolean hovered = c.hovered(x, y, w, h);
        GuiGraphics g = c.graphics();
        Font font = c.font();
        g.fill(x, y, x + w, y + h, hovered ? c.style().buttonHoverColor() : c.style().buttonColor());

        String s = text;
        if (font.width(s) > w - 6) {
            s = font.plainSubstrByWidth(s, Math.max(4, w - 10)) + "...";
        }
        int tx = x + Math.max(2, (w - font.width(s)) / 2);
        int ty = y + Math.max(1, (h - font.lineHeight) / 2);
        g.drawString(font, s, tx, ty, FontPalette.body(), false);

        if (btnCount < buttons.length) {
            buttons[btnCount++] = new BtnRect(x, y, w, h, action);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) return false;
        for (int i = 0; i < btnCount; i++) {
            if (buttons[i] != null && buttons[i].hit(mouseX, mouseY)) {
                buttons[i].action().run();
                return true;
            }
        }
        return false;
    }
}
