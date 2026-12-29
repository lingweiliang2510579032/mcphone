package com.november.mcphone.feature.warehouse;

import com.november.mcphone.core.PhoneSavedData;
import com.november.mcphone.platform.StackCodecs;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * World-level persistent storage for per-player multi-page Cloud Warehouse inventories.
 */
public final class CloudWarehouseSavedData extends PhoneSavedData {

    public static final int SLOTS_PER_PAGE = 54;
    public static final int MAX_PAGES = 8;
    private static final String DATA_NAME = "mcphone_cloud_warehouse";

    private final RegistryAccess registries;
    private final Map<UUID, SimpleContainer[]> vaults = new HashMap<>();

    private CloudWarehouseSavedData(RegistryAccess registries) {
        this.registries = registries;
    }

    public static CloudWarehouseSavedData get(MinecraftServer server) {
        RegistryAccess reg = server.registryAccess();
        return getOrCreate(
                server,
                DATA_NAME,
                () -> new CloudWarehouseSavedData(reg),
                tag -> load(tag, reg));
    }

    public SimpleContainer getPage(UUID playerId, int pageIndex) {
        int clamped = Math.max(0, Math.min(MAX_PAGES - 1, pageIndex));
        SimpleContainer[] pages = vaults.computeIfAbsent(playerId, id -> createPages());
        return pages[clamped];
    }

    public int getUsedCount(UUID playerId, int pageIndex) {
        SimpleContainer container = getPage(playerId, pageIndex);
        int count = 0;
        for (int i = 0; i < container.getContainerSize(); i++) {
            if (!container.getItem(i).isEmpty()) count++;
        }
        return count;
    }

    public void sortPage(UUID playerId, int pageIndex) {
        SimpleContainer container = getPage(playerId, pageIndex);
        List<ItemStack> merged = new ArrayList<>();
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack stack = container.getItem(i);
            if (stack.isEmpty()) continue;
            ItemStack remaining = stack.copy();
            for (ItemStack existing : merged) {
                if (existing.getCount() >= existing.getMaxStackSize()) continue;
                if (canMerge(existing, remaining)) {
                    int space = existing.getMaxStackSize() - existing.getCount();
                    int move = Math.min(space, remaining.getCount());
                    existing.grow(move);
                    remaining.shrink(move);
                    if (remaining.isEmpty()) break;
                }
            }
            while (!remaining.isEmpty()) {
                int take = Math.min(remaining.getMaxStackSize(), remaining.getCount());
                ItemStack part = remaining.copy();
                part.setCount(take);
                merged.add(part);
                remaining.shrink(take);
            }
        }

        merged.sort(Comparator
                .comparing((ItemStack s) -> BuiltInRegistries.ITEM.getKey(s.getItem()).toString())
                .thenComparingInt(ItemStack::getDamageValue)
                .thenComparing((ItemStack a, ItemStack b) -> Integer.compare(b.getCount(), a.getCount())));

        for (int i = 0; i < container.getContainerSize(); i++) {
            container.setItem(i, i < merged.size() ? merged.get(i) : ItemStack.EMPTY);
        }
        container.setChanged();
        setDirty();
    }

    private boolean canMerge(ItemStack a, ItemStack b) {
        if (!ItemStack.isSameItem(a, b)) return false;
        ItemStack ca = a.copy();
        ItemStack cb = b.copy();
        ca.setCount(1);
        cb.setCount(1);
        return StackCodecs.saveToTag(ca, registries).equals(StackCodecs.saveToTag(cb, registries));
    }

    private SimpleContainer[] createPages() {
        SimpleContainer[] pages = new SimpleContainer[MAX_PAGES];
        for (int i = 0; i < MAX_PAGES; i++) {
            SimpleContainer c = new SimpleContainer(SLOTS_PER_PAGE);
            c.addListener(ignored -> setDirty());
            pages[i] = c;
        }
        return pages;
    }

    @Override
    protected CompoundTag write(CompoundTag root) {
        CompoundTag playersTag = new CompoundTag();
        for (Map.Entry<UUID, SimpleContainer[]> entry : vaults.entrySet()) {
            CompoundTag playerTag = new CompoundTag();
            SimpleContainer[] pages = entry.getValue();
            for (int p = 0; p < pages.length; p++) {
                SimpleContainer container = pages[p];
                ListTag itemsTag = new ListTag();
                for (int s = 0; s < container.getContainerSize(); s++) {
                    ItemStack stack = container.getItem(s);
                    if (stack.isEmpty()) continue;
                    CompoundTag slotTag = new CompoundTag();
                    slotTag.putByte("Slot", (byte) s);
                    slotTag.put("Stack", StackCodecs.saveToTag(stack, registries));
                    itemsTag.add(slotTag);
                }
                if (!itemsTag.isEmpty()) {
                    playerTag.put("Page_" + p, itemsTag);
                }
            }
            if (!playerTag.isEmpty()) {
                playersTag.put(entry.getKey().toString(), playerTag);
            }
        }
        root.put("Players", playersTag);
        return root;
    }

    private static CloudWarehouseSavedData load(CompoundTag root, RegistryAccess registries) {
        CloudWarehouseSavedData data = new CloudWarehouseSavedData(registries);
        if (!root.contains("Players", Tag.TAG_COMPOUND)) return data;
        CompoundTag playersTag = root.getCompound("Players");
        for (String uuidKey : playersTag.getAllKeys()) {
            UUID playerId;
            try {
                playerId = UUID.fromString(uuidKey);
            } catch (IllegalArgumentException ignored) {
                continue;
            }
            CompoundTag playerTag = playersTag.getCompound(uuidKey);
            SimpleContainer[] pages = data.createPages();
            for (int p = 0; p < MAX_PAGES; p++) {
                String key = "Page_" + p;
                if (!playerTag.contains(key, Tag.TAG_LIST)) continue;
                ListTag itemsTag = playerTag.getList(key, Tag.TAG_COMPOUND);
                SimpleContainer container = pages[p];
                for (int i = 0; i < itemsTag.size(); i++) {
                    CompoundTag slotTag = itemsTag.getCompound(i);
                    int slot = slotTag.getByte("Slot") & 0xFF;
                    if (slot < 0 || slot >= SLOTS_PER_PAGE) continue;
                    ItemStack stack = StackCodecs.loadFromTag(slotTag.getCompound("Stack"), registries);
                    if (!stack.isEmpty()) {
                        container.setItem(slot, stack);
                    }
                }
            }
            data.vaults.put(playerId, pages);
        }
        return data;
    }
}
