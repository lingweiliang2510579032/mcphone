package com.november.mcphone.feature.warehouse.net;

import com.november.mcphone.MCphone;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * C2S: Perform an action (switch page or sort current page) in the open Cloud Warehouse menu.
 */
public record CloudWarehouseActionPacket(Action action, int page) implements CustomPacketPayload {

    public enum Action {
        SWITCH_PAGE,
        SORT_CURRENT;

        private static final Action[] VALUES = values();

        static Action decode(int ordinal) {
            return (ordinal >= 0 && ordinal < VALUES.length) ? VALUES[ordinal] : SWITCH_PAGE;
        }
    }

    public static final CustomPacketPayload.Type<CloudWarehouseActionPacket> TYPE =
            new CustomPacketPayload.Type<>(
                    ResourceLocation.fromNamespaceAndPath(MCphone.MODID, "cloud_warehouse_action"));

    public static final StreamCodec<FriendlyByteBuf, CloudWarehouseActionPacket> STREAM_CODEC =
            StreamCodec.of((buf, msg) -> encode(msg, buf), CloudWarehouseActionPacket::decode);

    public static void encode(CloudWarehouseActionPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.action().ordinal());
        buf.writeVarInt(msg.page());
    }

    public static CloudWarehouseActionPacket decode(FriendlyByteBuf buf) {
        return new CloudWarehouseActionPacket(Action.decode(buf.readVarInt()), buf.readVarInt());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
