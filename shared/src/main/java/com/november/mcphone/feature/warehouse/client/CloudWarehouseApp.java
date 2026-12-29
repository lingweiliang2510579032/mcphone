package com.november.mcphone.feature.warehouse.client;

import com.november.mcphone.core.ServerFeatureFlags;
import com.november.mcphone.core.client.PhoneApp;
import com.november.mcphone.core.net.MCphoneNetwork;
import com.november.mcphone.feature.warehouse.net.OpenCloudWarehousePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Optional portable multi-page Cloud Warehouse app (store-installable by default).
 */
public final class CloudWarehouseApp extends PhoneApp {

    public CloudWarehouseApp() {
        super("cloud_warehouse");
    }

    @Override
    public boolean isPreinstalled() {
        return false;
    }

    @Override
    public boolean isSystemApp() {
        return false;
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public boolean opensInsidePhone() {
        return false;
    }

    @Override
    public void onPress() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (!ServerFeatureFlags.cloudWarehouseEnabled()) {
            mc.player.displayClientMessage(
                    Component.translatable("mcphone.warehouse.disabled"), true);
            return;
        }
        String dimId = mc.player.level().dimension().location().toString();
        if (ServerFeatureFlags.isDimensionBlockedForWarehouse(dimId)) {
            mc.player.displayClientMessage(
                    Component.translatable("mcphone.warehouse.dimension_blocked"), true);
            return;
        }
        MCphoneNetwork.sendToServer(new OpenCloudWarehousePacket());
    }
}
