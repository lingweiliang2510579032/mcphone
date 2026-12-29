package com.november.mcphone.feature.warehouse.net;

import net.minecraft.network.FriendlyByteBuf;

/**
 * C2S: Perform an action (switch page or sort current page) in the open Cloud Warehouse menu.
 */
public record CloudWarehouseActionPacket(Action action, int page) {

    public enum Action {
        SWITCH_PAGE,
        SORT_CURRENT;

        private static final Action[] VALUES = values();

        static Action decode(int ordinal) {
            return (ordinal >= 0 && ordinal < VALUES.length) ? VALUES[ordinal] : SWITCH_PAGE;
        }
    }

    public static void encode(CloudWarehouseActionPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.action().ordinal());
        buf.writeVarInt(msg.page());
    }

    public static CloudWarehouseActionPacket decode(FriendlyByteBuf buf) {
        return new CloudWarehouseActionPacket(Action.decode(buf.readVarInt()), buf.readVarInt());
    }
}
