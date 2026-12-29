package com.november.mcphone.feature.recorder.client;

import com.november.mcphone.core.client.PhoneClientSettings;
import com.november.mcphone.feature.camera.client.CameraMode;
import com.november.mcphone.feature.camera.client.fx.CameraEffectRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Compact OBS-style corner monitor widget rendered when recording or replay buffer is active
 * outside the full viewfinder mode.
 */
public final class RecorderOverlay {

    private RecorderOverlay() {}

    public static void render(GuiGraphics g, Font font, int screenW) {
        if (!PhoneClientSettings.recorderOverlay()) return;
        if (CameraMode.isActive()) return; // Viewfinder renders its own rich HUD

        VideoRecorder.State st = VideoRecorder.state();
        boolean replayReady = PhoneClientSettings.replayBufferEnabled() && VideoRecorder.replayFrameCount() > 0;
        if (st == VideoRecorder.State.IDLE && !replayReady) return;
        if (Minecraft.getInstance().screen != null) return;

        int x = 8;
        int y = 8;

        if (st == VideoRecorder.State.IDLE) {
            String txt = "REPLAY RDY (" + PhoneClientSettings.replayBufferSeconds() + "s)";
            int boxW = font.width(txt) + 16;
            g.fill(x, y, x + boxW, y + 14, 0x90101620);
            g.fill(x + 4, y + 4, x + 9, y + 9, 0xFF38BDF8);
            g.drawString(font, txt, x + 12, y + 3, 0xFFD8ECFF, true);
            return;
        }

        boolean paused = st == VideoRecorder.State.PAUSED;
        boolean finalizing = st == VideoRecorder.State.FINALIZING;
        String tc = CameraEffectRenderer.formatTimecode(VideoRecorder.elapsedRecordingMs());
        String label = finalizing ? "SAVING..." : (paused ? "PAUSED " + tc : "REC " + tc);
        String tag = VideoRecorder.activeBackendLabel();
        String full = label + " [" + tag + "]";

        int boxW = font.width(full) + 18;
        g.fill(x, y, x + boxW, y + 15, 0xAA10141C);

        int dotCol;
        if (finalizing) dotCol = 0xFF38BDF8;
        else if (paused) dotCol = 0xFFFBBF24;
        else dotCol = (((System.currentTimeMillis() / 450L) % 2L) == 0L) ? 0xFFEF4444 : 0x557F1D1D;

        g.fill(x + 4, y + 4, x + 10, y + 10, dotCol);
        g.drawString(font, full, x + 13, y + 3, paused ? 0xFFFDE68A : 0xFFF1F5F9, true);
    }
}
