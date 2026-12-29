package com.november.mcphone.feature.publicchat.client;

import com.november.mcphone.api.client.ui.IPhonePage;
import com.november.mcphone.api.client.ui.PhoneCanvas;
import com.november.mcphone.core.ServerFeatureFlags;
import com.november.mcphone.core.client.FontPalette;
import com.november.mcphone.core.client.PhoneTheme;
import com.november.mcphone.platform.client.EditBoxes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * In-phone Public Chat view: displays recent server/public chat messages and lets the player
 * send public messages or broadcast their current coordinates.
 */
public final class PublicChatPage implements IPhonePage {

    private static final int PAD = 5;
    private static final int INPUT_H = 14;
    private static final int ACTION_H = 14;
    private static final int MAX_MESSAGE_LEN = 200;

    private EditBox inputBox;
    private int scrollFromBottom = 0;

    private int sendX, sendY, sendW, sendH;
    private int coordX, coordY, coordW, coordH;

    @Override
    public void onOpen() {
        scrollFromBottom = 0;
        if (inputBox != null) {
            inputBox.setFocused(true);
        }
    }

    @Override
    public void onClose() {
        if (inputBox != null) {
            inputBox.setFocused(false);
        }
    }

    @Override
    public void tick() {
        if (inputBox != null) {
            EditBoxes.tick(inputBox);
        }
    }

    @Override
    public void onInputCancelled() {
        if (inputBox != null) {
            inputBox.setFocused(false);
        }
    }

    @Override
    public boolean capturesKeyboard() {
        return true;
    }

    @Override
    public void render(PhoneCanvas c) {
        GuiGraphics g = c.graphics();
        Font font = c.font();
        int x = c.x() + PAD;
        int y = c.y() + 3;
        int w = c.width() - PAD * 2;
        int bottom = c.y() + c.height() - 4;

        String title = Component.translatable("mcphone.app.public_chat").getString();
        g.drawString(font, title, x, y, FontPalette.title(), true);
        y += font.lineHeight + 3;
        g.fill(x, y, x + w, y + 1, PhoneTheme.COLOR_DIVIDER);
        y += 4;

        if (!ServerFeatureFlags.publicChatEnabled()) {
            String disabled = Component.translatable("mcphone.public_chat.disabled").getString();
            for (FormattedCharSequence line : font.split(Component.literal(disabled), w)) {
                g.drawString(font, line, x, y, FontPalette.subtle(), false);
                y += font.lineHeight + 2;
            }
            return;
        }

        int inputY = bottom - INPUT_H - ACTION_H - 3;
        int listTop = y;
        int listBottom = Math.max(listTop + 12, inputY - 3);
        int listH = listBottom - listTop;

        List<PublicChatHistory.Entry> entries = PublicChatHistory.snapshot();
        List<FormattedCharSequence> lines = new ArrayList<>();
        for (PublicChatHistory.Entry entry : entries) {
            lines.addAll(font.split(Component.literal(entry.text()), w - 4));
        }

        int lineStep = font.lineHeight + 1;
        int maxVisible = Math.max(1, listH / lineStep);
        int maxScroll = Math.max(0, lines.size() - maxVisible);
        if (scrollFromBottom > maxScroll) scrollFromBottom = maxScroll;
        if (scrollFromBottom < 0) scrollFromBottom = 0;

        int endIdx = Math.max(0, lines.size() - scrollFromBottom);
        int startIdx = Math.max(0, endIdx - maxVisible);

        g.fill(x, listTop, x + w, listBottom, 0x33000000);
        c.clipped(x + 2, listTop + 1, Math.max(1, w - 4), Math.max(1, listH - 2), () -> {
            if (lines.isEmpty()) {
                String empty = Component.translatable("mcphone.public_chat.empty").getString();
                g.drawString(font, empty, x + 2, listTop + 3, FontPalette.subtle(), false);
                return;
            }
            int ly = listTop + 2;
            for (int i = startIdx; i < endIdx; i++) {
                g.drawString(font, lines.get(i), x + 2, ly, FontPalette.body(), false);
                ly += lineStep;
            }
        });

        if (inputBox == null) {
            inputBox = new EditBox(font, x, inputY, w, INPUT_H,
                    Component.translatable("mcphone.public_chat.placeholder"));
            inputBox.setMaxLength(MAX_MESSAGE_LEN);
            inputBox.setFocused(true);
        } else {
            inputBox.setX(x);
            inputBox.setY(inputY);
            inputBox.setWidth(w);
        }
        inputBox.render(g, c.mouseX(), c.mouseY(), c.partialTick());

        int btnY = inputY + INPUT_H + 3;
        int halfGap = 3;
        int btnW = (w - halfGap) / 2;
        coordX = x;
        coordY = btnY;
        coordW = btnW;
        coordH = ACTION_H;

        sendX = x + btnW + halfGap;
        sendY = btnY;
        sendW = w - btnW - halfGap;
        sendH = ACTION_H;

        boolean hoverCoord = c.hovered(coordX, coordY, coordW, coordH);
        boolean hoverSend = c.hovered(sendX, sendY, sendW, sendH);

        g.fill(coordX, coordY, coordX + coordW, coordY + coordH,
                hoverCoord ? c.style().buttonHoverColor() : c.style().buttonColor());
        g.fill(sendX, sendY, sendX + sendW, sendY + sendH,
                hoverSend ? c.style().buttonHoverColor() : c.style().buttonColor());

        String coordText = Component.translatable("mcphone.public_chat.share_coords").getString();
        String sendText = Component.translatable("mcphone.public_chat.send").getString();
        drawCentered(g, font, coordText, coordX, coordY, coordW, coordH, FontPalette.body());
        drawCentered(g, font, sendText, sendX, sendY, sendW, sendH, FontPalette.confirm());
    }

    private static void drawCentered(GuiGraphics g, Font font, String text, int x, int y, int w, int h, int color) {
        String s = text;
        if (font.width(s) > w - 4) {
            s = font.plainSubstrByWidth(s, Math.max(4, w - 8)) + "...";
        }
        int tx = x + Math.max(1, (w - font.width(s)) / 2);
        int ty = y + Math.max(1, (h - font.lineHeight) / 2);
        g.drawString(font, s, tx, ty, color, false);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!ServerFeatureFlags.publicChatEnabled()) return true;
        if (button == 0) {
            if (hit(mouseX, mouseY, sendX, sendY, sendW, sendH)) {
                sendCurrentInput();
                return true;
            }
            if (hit(mouseX, mouseY, coordX, coordY, coordW, coordH)) {
                sendCoordinates();
                return true;
            }
        }
        if (inputBox != null) {
            boolean inside = hit(mouseX, mouseY, inputBox.getX(), inputBox.getY(), inputBox.getWidth(), INPUT_H);
            inputBox.setFocused(inside);
            if (inside) {
                inputBox.mouseClicked(mouseX, mouseY, button);
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (amount > 0) {
            scrollFromBottom += 2;
            return true;
        } else if (amount < 0) {
            scrollFromBottom = Math.max(0, scrollFromBottom - 2);
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!ServerFeatureFlags.publicChatEnabled()) return false;
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            sendCurrentInput();
            return true;
        }
        if (inputBox != null) {
            inputBox.setFocused(true);
            return inputBox.keyPressed(keyCode, scanCode, modifiers);
        }
        return false;
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (!ServerFeatureFlags.publicChatEnabled() || inputBox == null) return false;
        inputBox.setFocused(true);
        return inputBox.charTyped(codePoint, modifiers);
    }

    private void sendCurrentInput() {
        if (inputBox == null) return;
        String text = inputBox.getValue().trim();
        if (text.isEmpty()) return;
        sendPublicChat(text);
        inputBox.setValue("");
    }

    private void sendCoordinates() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        int bx = mc.player.getBlockX();
        int by = mc.player.getBlockY();
        int bz = mc.player.getBlockZ();
        String msg = Component.translatable("mcphone.public_chat.coords_format", bx, by, bz).getString();
        sendPublicChat(msg);
    }

    private void sendPublicChat(String raw) {
        if (!ServerFeatureFlags.publicChatEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.connection == null) return;
        String sanitized = raw.replace('\r', ' ').replace('\n', ' ').trim();
        if (sanitized.isEmpty()) return;
        // Strip leading slash to prevent accidental command execution from public chat box.
        while (sanitized.startsWith("/")) {
            sanitized = sanitized.substring(1).trim();
        }
        if (sanitized.isEmpty()) return;
        if (sanitized.length() > MAX_MESSAGE_LEN) {
            sanitized = sanitized.substring(0, MAX_MESSAGE_LEN);
        }
        mc.player.connection.sendChat(sanitized);
        scrollFromBottom = 0;
    }

    private static boolean hit(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}
