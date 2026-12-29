package com.november.mcphone.feature.settings.client;

import com.november.mcphone.core.client.FontPalette;
import com.november.mcphone.core.client.GuiUtil;
import com.november.mcphone.core.client.PhoneClientSettings;
import com.november.mcphone.core.client.PhoneKeys;
import com.november.mcphone.core.client.PhoneTheme;
import com.november.mcphone.feature.camera.client.fx.CameraEffectPreset;
import com.november.mcphone.feature.camera.client.fx.CameraEffectState;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Scrollable settings page inside PhoneScreen covering camera presets, quick shortcuts,
 * OBS-style recorder configuration, and optional held-phone interaction toggles.
 */
public final class CameraRecorderSettingsPage {

    private record Entry(String labelKey, Supplier<String> value, Runnable onClick) {}

    private static final int PAD_X = 6;
    private static final int ROW_H = 14;

    private final List<Entry> entries = new ArrayList<>();
    private int scrollPx = 0;
    private int maxScrollPx = 0;
    private int hoveredIdx = -1;

    private int listLeft, listTop, listWidth, listHeight;

    public CameraRecorderSettingsPage() {
        entries.add(new Entry("mcphone.settings.cr.quick_photo",
                () -> Component.translatable(PhoneClientSettings.quickPhotoMode().translationKey()).getString(),
                () -> PhoneClientSettings.setQuickPhotoMode(PhoneClientSettings.quickPhotoMode().next())));

        entries.add(new Entry("mcphone.settings.cr.default_preset",
                () -> Component.translatable(CameraEffectPreset.fromId(PhoneClientSettings.defaultPresetId()).translationKey()).getString(),
                () -> {
                    CameraEffectPreset next = CameraEffectPreset.fromId(PhoneClientSettings.defaultPresetId()).next();
                    CameraEffectState.applyPreset(next, true);
                }));

        entries.add(new Entry("mcphone.settings.cr.nv_intensity",
                () -> PhoneClientSettings.nightVisionIntensity() + "%",
                () -> {
                    int n = PhoneClientSettings.nightVisionIntensity() + 15;
                    if (n > 100) n = 25;
                    PhoneClientSettings.setNightVisionIntensity(n);
                }));

        entries.add(new Entry("mcphone.settings.cr.zoom_sens",
                () -> PhoneClientSettings.zoomSensitivity() + "%",
                () -> {
                    int n = PhoneClientSettings.zoomSensitivity() + 30;
                    if (n > 250) n = 40;
                    PhoneClientSettings.setZoomSensitivity(n);
                }));

        entries.add(new Entry("mcphone.settings.cr.backend",
                () -> Component.translatable(PhoneClientSettings.recorderBackend().translationKey()).getString(),
                () -> PhoneClientSettings.setRecorderBackend(PhoneClientSettings.recorderBackend().next())));

        entries.add(new Entry("mcphone.settings.cr.resolution",
                () -> Component.translatable(PhoneClientSettings.videoResolution().translationKey()).getString(),
                () -> PhoneClientSettings.setVideoResolution(PhoneClientSettings.videoResolution().next())));

        entries.add(new Entry("mcphone.settings.cr.fps",
                () -> PhoneClientSettings.videoFps() + " FPS",
                PhoneClientSettings::cycleVideoFps));

        entries.add(new Entry("mcphone.settings.cr.quality",
                () -> Component.translatable(PhoneClientSettings.videoQuality().translationKey()).getString(),
                () -> PhoneClientSettings.setVideoQuality(PhoneClientSettings.videoQuality().next())));

        entries.add(new Entry("mcphone.settings.cr.encoder",
                PhoneClientSettings::videoEncoder,
                PhoneClientSettings::cycleVideoEncoder));

        entries.add(new Entry("mcphone.settings.cr.audio",
                () -> Component.translatable(PhoneClientSettings.audioSource().translationKey()).getString(),
                () -> {
                    PhoneClientSettings.AudioSourceMode next = PhoneClientSettings.audioSource().next();
                    // Skip custom if empty unless toggling explicitly; keep cycling clean
                    PhoneClientSettings.setAudioSource(next);
                }));

        entries.add(new Entry("mcphone.settings.cr.hide_hud",
                () -> onOff(PhoneClientSettings.recordHideHud()),
                () -> PhoneClientSettings.setRecordHideHud(!PhoneClientSettings.recordHideHud())));

        entries.add(new Entry("mcphone.settings.cr.burn_fx",
                () -> onOff(PhoneClientSettings.burnEffectsIntoVideo()),
                () -> PhoneClientSettings.setBurnEffectsIntoVideo(!PhoneClientSettings.burnEffectsIntoVideo())));

        entries.add(new Entry("mcphone.settings.cr.overlay",
                () -> onOff(PhoneClientSettings.recorderOverlay()),
                () -> PhoneClientSettings.setRecorderOverlay(!PhoneClientSettings.recorderOverlay())));

        entries.add(new Entry("mcphone.settings.cr.replay_buffer",
                () -> onOff(PhoneClientSettings.replayBufferEnabled()),
                () -> PhoneClientSettings.setReplayBufferEnabled(!PhoneClientSettings.replayBufferEnabled())));

        entries.add(new Entry("mcphone.settings.cr.replay_seconds",
                () -> PhoneClientSettings.replayBufferSeconds() + "s",
                () -> {
                    int n = PhoneClientSettings.replayBufferSeconds() + 5;
                    if (n > 60) n = 5;
                    PhoneClientSettings.setReplayBufferSeconds(n);
                }));

        entries.add(new Entry("mcphone.settings.cr.hand_raise",
                () -> onOff(PhoneClientSettings.handRaiseAnimation()),
                () -> PhoneClientSettings.setHandRaiseAnimation(!PhoneClientSettings.handRaiseAnimation())));

        entries.add(new Entry("mcphone.settings.cr.hide_offhand_hud",
                () -> onOff(PhoneClientSettings.hideHudWhileHoldingPhone()),
                () -> PhoneClientSettings.setHideHudWhileHoldingPhone(!PhoneClientSettings.hideHudWhileHoldingPhone())));

        // Shortcut readout summary rows (remappable in Minecraft Options -> Controls)
        entries.add(new Entry("key.mcphone.quick_photo",
                () -> PhoneKeys.QUICK_PHOTO.translatedName().getString(), null));
        entries.add(new Entry("key.mcphone.video_record_toggle",
                () -> PhoneKeys.VIDEO_RECORD_TOGGLE.translatedName().getString(), null));
        entries.add(new Entry("key.mcphone.video_record_pause",
                () -> PhoneKeys.VIDEO_RECORD_PAUSE.translatedName().getString(), null));
        entries.add(new Entry("key.mcphone.camera_night_vision",
                () -> PhoneKeys.CAMERA_NIGHT_VISION.translatedName().getString(), null));
        entries.add(new Entry("key.mcphone.camera_preset_cycle",
                () -> PhoneKeys.CAMERA_PRESET_CYCLE.translatedName().getString(), null));
    }

    private static String onOff(boolean v) {
        return Component.translatable(v ? "mcphone.gui.on" : "mcphone.gui.off").getString();
    }

    public void open() {
        scrollPx = 0;
        hoveredIdx = -1;
    }

    public void render(GuiGraphics g, int phoneLeft, int phoneTop,
                       int screenW, int screenH, int statusH, int navH,
                       int mouseX, int mouseY, Font font) {
        int x = phoneLeft + PAD_X;
        int w = screenW - PAD_X * 2;
        int y = phoneTop + statusH + 4;

        String title = GuiUtil.truncate(font,
                Component.translatable("mcphone.settings.camera_recorder").getString(), w);
        g.drawString(font, title, x, y, FontPalette.title(), true);
        y += font.lineHeight + 4;
        g.fill(x, y, x + w, y + 1, PhoneTheme.COLOR_DIVIDER);
        y += 3;

        int bottom = phoneTop + screenH - navH - 2;
        listLeft = x;
        listTop = y;
        listWidth = w;
        listHeight = Math.max(16, bottom - y);

        int totalH = entries.size() * ROW_H;
        maxScrollPx = Math.max(0, totalH - listHeight);
        if (scrollPx > maxScrollPx) scrollPx = maxScrollPx;
        if (scrollPx < 0) scrollPx = 0;

        hoveredIdx = -1;
        boolean insideList = mouseX >= listLeft && mouseX < listLeft + listWidth
                && mouseY >= listTop && mouseY < listTop + listHeight;

        GuiUtil.clipped(g, listLeft, listTop, listLeft + listWidth, listTop + listHeight, () -> {
            for (int i = 0; i < entries.size(); i++) {
                int ry = listTop + i * ROW_H - scrollPx;
                if (ry + ROW_H < listTop || ry >= listTop + listHeight) continue;

                Entry e = entries.get(i);
                boolean hit = insideList && e.onClick() != null
                        && mouseY >= ry && mouseY < ry + ROW_H;
                if (hit) {
                    hoveredIdx = i;
                    g.fill(listLeft, ry, listLeft + listWidth, ry + ROW_H, PhoneTheme.COLOR_ROW_HOVER);
                }

                String val = e.value().get();
                int vw = font.width(val);
                int maxLabelW = Math.max(20, listWidth - vw - 8);
                String lbl = GuiUtil.truncate(font, Component.translatable(e.labelKey()).getString(), maxLabelW);

                int textY = ry + 3;
                g.drawString(font, lbl, listLeft + 2, textY,
                        e.onClick() != null ? FontPalette.body() : FontPalette.subtle(), false);
                g.drawString(font, val, listLeft + listWidth - vw - 2, textY,
                        e.onClick() != null ? FontPalette.link() : FontPalette.subtle(), false);
            }
        });

        if (maxScrollPx > 0) {
            int barX = listLeft + listWidth - 2;
            int thumbH = Math.max(10, (listHeight * listHeight) / Math.max(1, totalH));
            int thumbY = listTop + (int) (((long) scrollPx * (listHeight - thumbH)) / maxScrollPx);
            g.fill(barX, listTop, barX + 2, listTop + listHeight, 0x33FFFFFF);
            g.fill(barX, thumbY, barX + 2, thumbY + thumbH, 0xAA88CCFF);
        }
    }

    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return false;
        if (hoveredIdx >= 0 && hoveredIdx < entries.size()) {
            Runnable action = entries.get(hoveredIdx).onClick();
            if (action != null) {
                action.run();
                return true;
            }
        }
        return true;
    }

    public boolean mouseScrolled(double scrollY) {
        if (scrollY == 0 || maxScrollPx <= 0) return false;
        scrollPx = Math.max(0, Math.min(maxScrollPx, scrollPx - (int) (scrollY * ROW_H * 1.5)));
        return true;
    }
}
