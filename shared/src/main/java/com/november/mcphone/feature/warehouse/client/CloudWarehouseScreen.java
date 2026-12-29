package com.november.mcphone.feature.warehouse.client;

import com.november.mcphone.core.client.FontPalette;
import com.november.mcphone.core.client.PhoneChassis;
import com.november.mcphone.core.net.MCphoneNetwork;
import com.november.mcphone.feature.warehouse.menu.CloudWarehouseMenu;
import com.november.mcphone.feature.warehouse.net.CloudWarehouseActionPacket;
import com.november.mcphone.platform.client.Draw;
import com.november.mcphone.platform.client.PhoneContainerScreenBase;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * Container GUI for multi-page 54-slot Cloud Warehouse inside phone chassis styling.
 */
public final class CloudWarehouseScreen extends PhoneContainerScreenBase<CloudWarehouseMenu> {

    private static final int TAB_Y = 19;
    private static final int TAB_H = 13;
    private static final int SORT_X = 122;
    private static final int SORT_Y = 4;
    private static final int SORT_W = 46;
    private static final int SORT_H = 12;

    public CloudWarehouseScreen(CloudWarehouseMenu menu, Inventory playerInv, Component title) {
        super(menu, playerInv, title, CloudWarehouseMenu.IMAGE_WIDTH, CloudWarehouseMenu.IMAGE_HEIGHT);
        this.titleLabelX = 8;
        this.titleLabelY = 6;
        this.inventoryLabelX = 8;
        this.inventoryLabelY = CloudWarehouseMenu.INVENTORY_LABEL_Y;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        PhoneChassis.drawContainerBackdrop(g, leftPos, topPos, imageWidth, imageHeight, menu.slots);
        drawSortButton(g, mouseX, mouseY);
        drawPageTabs(g, mouseX, mouseY);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        String titleStr = this.title.getString();
        String pageTag = " (" + (menu.currentPage() + 1) + "/" + menu.pageCount() + ")";
        g.drawString(font, titleStr + pageTag, titleLabelX, titleLabelY, FontPalette.title(), false);
        g.drawString(font, this.playerInventoryTitle, inventoryLabelX, inventoryLabelY, FontPalette.subtle(), false);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Draw.screenBackground(this, g, mouseX, mouseY, partialTick);
        super.render(g, mouseX, mouseY, partialTick);
        PhoneChassis.drawFrame(g, leftPos, topPos, imageWidth, imageHeight);
        renderTooltip(g, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            int sx = leftPos + SORT_X;
            int sy = topPos + SORT_Y;
            if (hit(mouseX, mouseY, sx, sy, SORT_W, SORT_H)) {
                MCphoneNetwork.sendToServer(
                        new CloudWarehouseActionPacket(CloudWarehouseActionPacket.Action.SORT_CURRENT, menu.currentPage()));
                return true;
            }

            int pageCount = Math.max(1, menu.pageCount());
            int totalW = 160;
            int gap = 2;
            int tabW = Math.max(12, (totalW - gap * (pageCount - 1)) / pageCount);
            int startX = leftPos + 8;
            int ty = topPos + TAB_Y;
            for (int p = 0; p < pageCount; p++) {
                int tx = startX + p * (tabW + gap);
                if (hit(mouseX, mouseY, tx, ty, tabW, TAB_H)) {
                    if (p != menu.currentPage()) {
                        MCphoneNetwork.sendToServer(
                                new CloudWarehouseActionPacket(CloudWarehouseActionPacket.Action.SWITCH_PAGE, p));
                    }
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void drawSortButton(GuiGraphics g, int mouseX, int mouseY) {
        int x = leftPos + SORT_X;
        int y = topPos + SORT_Y;
        boolean hovered = hit(mouseX, mouseY, x, y, SORT_W, SORT_H);
        g.fill(x, y, x + SORT_W, y + SORT_H, hovered ? 0xCC2C6EA8 : 0xAA1F2B38);
        g.fill(x, y, x + SORT_W, y + 1, 0x667CC8FF);
        String label = Component.translatable("mcphone.warehouse.sort").getString();
        int tx = x + Math.max(2, (SORT_W - font.width(label)) / 2);
        int ty = y + (SORT_H - font.lineHeight) / 2 + 1;
        g.drawString(font, label, tx, ty, FontPalette.title(), false);
    }

    private void drawPageTabs(GuiGraphics g, int mouseX, int mouseY) {
        int pageCount = Math.max(1, menu.pageCount());
        int totalW = 160;
        int gap = 2;
        int tabW = Math.max(12, (totalW - gap * (pageCount - 1)) / pageCount);
        int startX = leftPos + 8;
        int ty = topPos + TAB_Y;

        for (int p = 0; p < pageCount; p++) {
            int tx = startX + p * (tabW + gap);
            boolean active = (p == menu.currentPage());
            boolean hovered = hit(mouseX, mouseY, tx, ty, tabW, TAB_H);
            int bg = active ? 0xCC2E82D6 : (hovered ? 0xAA293645 : 0x88141B24);
            g.fill(tx, ty, tx + tabW, ty + TAB_H, bg);
            if (active) {
                g.fill(tx, ty + TAB_H - 1, tx + tabW, ty + TAB_H, 0xFF7DD3FC);
            }
            int used = menu.usedCount(p);
            String label = pageCount <= 4 ? ((p + 1) + ":" + used) : String.valueOf(p + 1);
            int lw = font.width(label);
            int lx = tx + Math.max(1, (tabW - lw) / 2);
            int ly = ty + (TAB_H - font.lineHeight) / 2 + 1;
            g.drawString(font, label, lx, ly, active ? 0xFFFFFFFF : FontPalette.body(), false);
        }
    }

    private static boolean hit(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}
