package com.november.mcphone.core;

import com.november.mcphone.MCphone;
import com.november.mcphone.platform.ResourceIds;
import net.minecraft.resources.ResourceLocation;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Shared runtime flags mirrored from {@code ServerConfig} (when loaded) so shared store filtering,
 * app launchers, and menus can check server-side feature switches cleanly without direct platform imports.
 */
public final class ServerFeatureFlags {

    public static final ResourceLocation APP_PUBLIC_CHAT = ResourceIds.create(MCphone.MODID, "public_chat");
    public static final ResourceLocation APP_CLOUD_WAREHOUSE = ResourceIds.create(MCphone.MODID, "cloud_warehouse");

    private static volatile boolean publicChatEnabled = true;
    private static volatile boolean cloudWarehouseEnabled = true;
    private static volatile int cloudWarehousePages = 4;
    private static volatile Set<String> cloudWarehouseBlockedDimensions = Set.of();

    private ServerFeatureFlags() {}

    public static void update(boolean publicChat,
                              boolean cloudWarehouse,
                              int warehousePages,
                              List<? extends String> blockedDimensions) {
        publicChatEnabled = publicChat;
        cloudWarehouseEnabled = cloudWarehouse;
        cloudWarehousePages = Math.max(1, Math.min(8, warehousePages));
        if (blockedDimensions == null || blockedDimensions.isEmpty()) {
            cloudWarehouseBlockedDimensions = Set.of();
        } else {
            Set<String> set = new HashSet<>();
            for (String s : blockedDimensions) {
                if (s != null && !s.isBlank()) {
                    set.add(s.trim());
                }
            }
            cloudWarehouseBlockedDimensions = Collections.unmodifiableSet(set);
        }
    }

    public static void resetToDefaults() {
        publicChatEnabled = true;
        cloudWarehouseEnabled = true;
        cloudWarehousePages = 4;
        cloudWarehouseBlockedDimensions = Set.of();
    }

    public static boolean publicChatEnabled() {
        return publicChatEnabled;
    }

    public static boolean cloudWarehouseEnabled() {
        return cloudWarehouseEnabled;
    }

    public static int cloudWarehousePages() {
        return cloudWarehousePages;
    }

    public static boolean isDimensionBlockedForWarehouse(String dimensionId) {
        if (dimensionId == null || dimensionId.isEmpty()) return false;
        return cloudWarehouseBlockedDimensions.contains(dimensionId);
    }

    public static boolean isAppAllowed(ResourceLocation appId) {
        if (appId == null) return false;
        if (APP_PUBLIC_CHAT.equals(appId)) return publicChatEnabled;
        if (APP_CLOUD_WAREHOUSE.equals(appId)) return cloudWarehouseEnabled;
        return true;
    }
}
