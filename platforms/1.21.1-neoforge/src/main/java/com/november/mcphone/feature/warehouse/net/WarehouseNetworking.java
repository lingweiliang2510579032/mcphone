package com.november.mcphone.feature.warehouse.net;

import com.november.mcphone.core.PhoneItem;
import com.november.mcphone.core.ServerConfig;
import com.november.mcphone.core.menu.ModMenus;
import com.november.mcphone.core.net.MCphoneNetwork;
import com.november.mcphone.core.net.RequestThrottle;
import com.november.mcphone.feature.warehouse.CloudWarehouseSavedData;
import com.november.mcphone.feature.warehouse.menu.CloudWarehouseMenu;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Server-side network registration and handlers for Cloud Warehouse.
 */
public final class WarehouseNetworking {

    private WarehouseNetworking() {}

    public static void register(PayloadRegistrar registrar) {
        MCphoneNetwork.registerToServer(
                registrar,
                OpenCloudWarehousePacket.TYPE,
                OpenCloudWarehousePacket.STREAM_CODEC,
                WarehouseNetworking::handleOpen
        );
        MCphoneNetwork.registerToServer(
                registrar,
                CloudWarehouseActionPacket.TYPE,
                CloudWarehouseActionPacket.STREAM_CODEC,
                WarehouseNetworking::handleAction
        );
    }

    private static void handleOpen(OpenCloudWarehousePacket packet, ServerPlayer player) {
        if (!PhoneItem.isCarriedBy(player)) return;
        if (!RequestThrottle.allow(player, RequestThrottle.Kind.WAREHOUSE_ACTION)) return;
        if (!ServerConfig.enableCloudWarehouse()) {
            player.displayClientMessage(Component.translatable("mcphone.warehouse.disabled"), true);
            return;
        }
        if (isDimensionBlocked(player)) {
            player.displayClientMessage(Component.translatable("mcphone.warehouse.dimension_blocked"), true);
            return;
        }

        CloudWarehouseSavedData data = CloudWarehouseSavedData.get(player.server);
        int pages = ServerConfig.cloudWarehousePages();
        player.openMenu(new SimpleMenuProvider(
                (containerId, inventory, p) -> new CloudWarehouseMenu(
                        ModMenus.CLOUD_WAREHOUSE.get(),
                        containerId,
                        inventory,
                        player,
                        data,
                        0,
                        pages,
                        () -> ServerConfig.enableCloudWarehouse() && !isDimensionBlocked(player)),
                Component.translatable("mcphone.container.cloud_warehouse")));
    }

    private static void handleAction(CloudWarehouseActionPacket packet, ServerPlayer player) {
        if (!PhoneItem.isCarriedBy(player)) return;
        if (!RequestThrottle.allow(player, RequestThrottle.Kind.WAREHOUSE_ACTION)) return;
        if (!ServerConfig.enableCloudWarehouse() || isDimensionBlocked(player)) return;
        if (!(player.containerMenu instanceof CloudWarehouseMenu menu)) return;

        switch (packet.action()) {
            case SWITCH_PAGE -> menu.switchPage(packet.page());
            case SORT_CURRENT -> menu.sortCurrentPage();
        }
    }

    private static boolean isDimensionBlocked(ServerPlayer player) {
        String dimId = player.level().dimension().location().toString();
        for (String blocked : ServerConfig.cloudWarehouseBlockedDimensions()) {
            if (dimId.equalsIgnoreCase(blocked == null ? "" : blocked.trim())) {
                return true;
            }
        }
        return false;
    }
}
