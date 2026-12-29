package com.november.mcphone.feature.warehouse.net;

import com.november.mcphone.MCphone;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * C2S: Request opening the player's Cloud Warehouse container screen.
 */
public record OpenCloudWarehousePacket() implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<OpenCloudWarehousePacket> TYPE =
            new CustomPacketPayload.Type<>(
                    ResourceLocation.fromNamespaceAndPath(MCphone.MODID, "open_cloud_warehouse"));

    public static final StreamCodec<ByteBuf, OpenCloudWarehousePacket> STREAM_CODEC =
            StreamCodec.unit(new OpenCloudWarehousePacket());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
