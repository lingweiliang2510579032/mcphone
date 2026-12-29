package com.november.mcphone.feature.warehouse.menu;

import com.november.mcphone.core.PhoneItem;
import com.november.mcphone.core.ServerFeatureFlags;
import com.november.mcphone.feature.warehouse.CloudWarehouseSavedData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * Multi-page 54-slot Cloud Warehouse menu + player inventory.
 */
public final class CloudWarehouseMenu extends AbstractContainerMenu {

    public static final int IMAGE_WIDTH = 176;
    public static final int IMAGE_HEIGHT = 240;
    public static final int ROWS = 6;
    public static final int COLS = 9;
    public static final int WAREHOUSE_SLOTS = CloudWarehouseSavedData.SLOTS_PER_PAGE;
    public static final int WAREHOUSE_X = 8;
    public static final int WAREHOUSE_Y = 36;
    public static final int INVENTORY_LABEL_Y = 146;
    public static final int PLAYER_INV_Y = 157;
    public static final int HOTBAR_Y = 215;

    private final DelegatingContainer warehouseContainer;
    private final ServerPlayer owner;
    private final CloudWarehouseSavedData data;
    private final BooleanSupplier serverValidCheck;

    private int currentPage;
    private int pageCount;
    private final int[] clientUsedCounts = new int[CloudWarehouseSavedData.MAX_PAGES];

    /** Client constructor invoked by MenuType registration. */
    public CloudWarehouseMenu(MenuType<?> menuType, int containerId, Inventory playerInv) {
        this(menuType, containerId, playerInv, null, null, 0,
                ServerFeatureFlags.cloudWarehousePages(), () -> true);
    }

    /** Server constructor invoked via openMenu. */
    public CloudWarehouseMenu(MenuType<?> menuType,
                              int containerId,
                              Inventory playerInv,
                              ServerPlayer owner,
                              CloudWarehouseSavedData data,
                              int initialPage,
                              int pageCount,
                              BooleanSupplier serverValidCheck) {
        super(menuType, containerId);
        this.owner = owner;
        this.data = data;
        this.pageCount = Math.max(1, Math.min(CloudWarehouseSavedData.MAX_PAGES, pageCount));
        this.currentPage = Math.max(0, Math.min(this.pageCount - 1, initialPage));
        this.serverValidCheck = serverValidCheck == null ? () -> true : serverValidCheck;

        Container backing = (owner != null && data != null)
                ? data.getPage(owner.getUUID(), this.currentPage)
                : new SimpleContainer(WAREHOUSE_SLOTS);
        this.warehouseContainer = new DelegatingContainer(backing);

        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < COLS; col++) {
                int idx = col + row * COLS;
                addSlot(new Slot(warehouseContainer, idx,
                        WAREHOUSE_X + col * 18,
                        WAREHOUSE_Y + row * 18));
            }
        }

        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(playerInv, col + row * 9 + 9,
                        WAREHOUSE_X + col * 18,
                        PLAYER_INV_Y + row * 18));
            }
        }

        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(playerInv, col, WAREHOUSE_X + col * 18, HOTBAR_Y));
        }

        addDataSlot(new DataSlot() {
            @Override
            public int get() { return CloudWarehouseMenu.this.currentPage; }
            @Override
            public void set(int value) { CloudWarehouseMenu.this.currentPage = value; }
        });
        addDataSlot(new DataSlot() {
            @Override
            public int get() { return CloudWarehouseMenu.this.pageCount; }
            @Override
            public void set(int value) {
                CloudWarehouseMenu.this.pageCount = Math.max(1, Math.min(CloudWarehouseSavedData.MAX_PAGES, value));
            }
        });
        for (int p = 0; p < CloudWarehouseSavedData.MAX_PAGES; p++) {
            final int pageIdx = p;
            addDataSlot(new DataSlot() {
                @Override
                public int get() {
                    if (owner == null || data == null) return clientUsedCounts[pageIdx];
                    return data.getUsedCount(owner.getUUID(), pageIdx);
                }

                @Override
                public void set(int value) {
                    clientUsedCounts[pageIdx] = value;
                }
            });
        }
    }

    public int currentPage() { return currentPage; }
    public int pageCount() { return pageCount; }

    public int usedCount(int pageIndex) {
        if (pageIndex < 0 || pageIndex >= CloudWarehouseSavedData.MAX_PAGES) return 0;
        return clientUsedCounts[pageIndex];
    }

    public void switchPage(int pageIndex) {
        if (owner == null || data == null) return;
        int target = Math.max(0, Math.min(pageCount - 1, pageIndex));
        if (target == currentPage) return;
        currentPage = target;
        warehouseContainer.setDelegate(data.getPage(owner.getUUID(), target));
        broadcastChanges();
        broadcastFullState();
    }

    public void sortCurrentPage() {
        if (owner == null || data == null) return;
        UUID id = owner.getUUID();
        data.sortPage(id, currentPage);
        warehouseContainer.setDelegate(data.getPage(id, currentPage));
        broadcastChanges();
        broadcastFullState();
    }

    @Override
    public boolean stillValid(Player player) {
        if (owner != null) {
            return PhoneItem.isCarriedBy(player) && serverValidCheck.getAsBoolean();
        }
        return PhoneItem.isCarriedBy(player) && ServerFeatureFlags.cloudWarehouseEnabled();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        ItemStack copy = ItemStack.EMPTY;
        Slot slot = this.slots.get(index);
        if (slot != null && slot.hasItem()) {
            ItemStack raw = slot.getItem();
            copy = raw.copy();
            if (index < WAREHOUSE_SLOTS) {
                if (!this.moveItemStackTo(raw, WAREHOUSE_SLOTS, this.slots.size(), true)) {
                    return ItemStack.EMPTY;
                }
            } else if (!this.moveItemStackTo(raw, 0, WAREHOUSE_SLOTS, false)) {
                return ItemStack.EMPTY;
            }
            if (raw.isEmpty()) {
                slot.setByPlayer(ItemStack.EMPTY);
            } else {
                slot.setChanged();
            }
        }
        return copy;
    }

    private static final class DelegatingContainer implements Container {
        private Container delegate;

        DelegatingContainer(Container initial) {
            this.delegate = initial;
        }

        void setDelegate(Container next) {
            this.delegate = next;
        }

        @Override public int getContainerSize() { return WAREHOUSE_SLOTS; }
        @Override public boolean isEmpty() { return delegate.isEmpty(); }
        @Override public ItemStack getItem(int slot) { return delegate.getItem(slot); }
        @Override public ItemStack removeItem(int slot, int amount) { return delegate.removeItem(slot, amount); }
        @Override public ItemStack removeItemNoUpdate(int slot) { return delegate.removeItemNoUpdate(slot); }
        @Override public void setItem(int slot, ItemStack stack) { delegate.setItem(slot, stack); }
        @Override public int getMaxStackSize() { return delegate.getMaxStackSize(); }
        @Override public void setChanged() { delegate.setChanged(); }
        @Override public boolean stillValid(Player player) { return delegate.stillValid(player); }
        @Override public void startOpen(Player player) { delegate.startOpen(player); }
        @Override public void stopOpen(Player player) { delegate.stopOpen(player); }
        @Override public boolean canPlaceItem(int slot, ItemStack stack) { return delegate.canPlaceItem(slot, stack); }
        @Override public void clearContent() { delegate.clearContent(); }
    }
}
