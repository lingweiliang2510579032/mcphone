package com.november.mcphone.core.client;

import com.mojang.math.Axis;
import com.november.mcphone.core.PhoneItem;
import com.november.mcphone.core.PhoneItemData;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.neoforge.client.event.RenderHandEvent;

/**
 * Optional first-person held-phone raise/lower pose animation (default off).
 */
public final class PhoneHandPoseHandler {

    private PhoneHandPoseHandler() {}

    public static void onRenderHand(RenderHandEvent event) {
        if (!PhoneClientSettings.handRaiseAnimation()) return;
        if (!PhoneItem.isDevice(event.getItemStack())) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        boolean raised = PhoneItemData.isScreenOn(event.getItemStack());
        PhoneHandMotion.setRaised(raised);
        float f = PhoneHandMotion.progress();
        if (f <= 0.001f) return;

        boolean rightRender = (event.getHand() == InteractionHand.MAIN_HAND)
                == (mc.player.getMainArm() == HumanoidArm.RIGHT);
        event.getPoseStack().translate((rightRender ? 0.03f : -0.03f) * f, 0.13f * f, 0.04f * f);
        event.getPoseStack().mulPose(Axis.XP.rotationDegrees(-5.0f * f));
    }
}
