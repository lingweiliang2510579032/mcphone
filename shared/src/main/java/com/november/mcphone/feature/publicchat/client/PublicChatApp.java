package com.november.mcphone.feature.publicchat.client;

import com.november.mcphone.api.client.ui.IPhonePage;
import com.november.mcphone.core.ServerFeatureFlags;
import com.november.mcphone.core.client.PhoneApp;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Optional public server/global chat app (store-installable by default).
 */
public final class PublicChatApp extends PhoneApp {

    public PublicChatApp() {
        super("public_chat");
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
    public IPhonePage openPage() {
        if (!ServerFeatureFlags.publicChatEnabled()) return null;
        return new PublicChatPage();
    }

    @Override
    public void onPress() {
        if (!ServerFeatureFlags.publicChatEnabled()) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                mc.player.displayClientMessage(
                        Component.translatable("mcphone.public_chat.disabled"), true);
            }
        }
    }
}
