package com.november.mcphone.feature.camera.client;

import com.november.mcphone.MCphone;
import com.november.mcphone.feature.camera.client.fx.CameraEffectPreset;
import com.november.mcphone.feature.camera.client.fx.CameraEffectRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.resources.ResourceLocation;

/**
 * 1.20.1 Forge GLSL PostChain backend for Camera & Camcorder visual effect presets.
 */
public final class CameraFxShader implements CameraEffectRenderer.ShaderBackend {

    private static final ResourceLocation POST_DEF =
            ResourceLocation.fromNamespaceAndPath(MCphone.MODID, "shaders/post/camera_fx.json");
    private static final String PROGRAM_NAME = "mcphone:camera_fx";
    private static final String SWAP_TARGET = "swap";

    private PostChain chain;
    private PostPass fxPass;
    private int chainW;
    private int chainH;
    private boolean failed;

    @Override
    public boolean apply(CameraEffectPreset preset,
                         boolean nightVision,
                         float nvIntensity,
                         float partialTick,
                         float timeSec) {
        Minecraft mc = Minecraft.getInstance();
        PostChain c = ensureChain(mc);
        if (c == null || fxPass == null) return false;

        try {
            var eff = fxPass.getEffect();
            eff.safeGetUniform("TimeSec").set(timeSec);
            eff.safeGetUniform("NightVision").set(nightVision ? 1.0f : 0.0f);
            eff.safeGetUniform("NvIntensity").set(nvIntensity);
            eff.safeGetUniform("TintR").set(preset.tintR());
            eff.safeGetUniform("TintG").set(preset.tintG());
            eff.safeGetUniform("TintB").set(preset.tintB());
            eff.safeGetUniform("Scanline").set(preset.scanline());
            eff.safeGetUniform("Vignette").set(preset.vignette());
            eff.safeGetUniform("Grain").set(preset.grain());
            eff.safeGetUniform("Chromatic").set(preset.chromatic());
            eff.safeGetUniform("Monochrome").set(preset.monochrome());
            eff.safeGetUniform("Letterbox").set(preset.letterbox());

            c.process(partialTick);
            mc.getMainRenderTarget().bindWrite(false);
            return true;
        } catch (Throwable t) {
            failed = true;
            MCphone.LOGGER.warn("[MCphone] Failed applying 1.20.1 camera_fx shader, using 2D fallback: {}", t.toString());
            dispose();
            mc.getMainRenderTarget().bindWrite(false);
            return false;
        }
    }

    private PostChain ensureChain(Minecraft mc) {
        if (failed) return null;
        var target = mc.getMainRenderTarget();
        if (chain == null) {
            try {
                chain = new PostChain(mc.getTextureManager(), mc.getResourceManager(), target, POST_DEF);
                chain.resize(target.width, target.height);
                var swap = chain.getTempTarget(SWAP_TARGET);
                fxPass = chain.addPass(PROGRAM_NAME, target, swap);
                chain.addPass("blit", swap, target);
                chain.resize(target.width, target.height);
                chainW = target.width;
                chainH = target.height;
            } catch (Exception e) {
                failed = true;
                MCphone.LOGGER.warn("[MCphone] Unable to build camera_fx PostChain: {}", e.toString());
                dispose();
                return null;
            }
        } else if (chainW != target.width || chainH != target.height) {
            chain.resize(target.width, target.height);
            chainW = target.width;
            chainH = target.height;
        }
        return chain;
    }

    @Override
    public void dispose() {
        if (chain != null) {
            chain.close();
            chain = null;
        }
        fxPass = null;
        chainW = 0;
        chainH = 0;
        failed = false;
    }
}
