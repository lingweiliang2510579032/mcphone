package com.november.mcphone.feature.warehouse.net;

import net.minecraft.network.FriendlyByteBuf;

/**
 * C2S: Request opening the player's Cloud Warehouse container screen.
 */
public record OpenCloudWarehousePacket() {

    public static void encode(OpenCloudWarehousePacket msg, FriendlyByteBuf buf) {}

    public static OpenCloudWarehousePacket decode(FriendlyByteBuf buf) {
        return new OpenCloudWarehousePacket();
    }
}
