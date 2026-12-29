package com.november.mcphone.feature.camera.client;

import com.november.mcphone.MCphone;
import com.november.mcphone.feature.camera.client.fx.CameraEffectPreset;
import com.november.mcphone.feature.camera.client.fx.CameraEffectRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;

/**
 * 1.21.1 NeoForge GLSL PostChain backend for Camera & Camcorder visual effect presets.
 */
public final class CameraFxShader implements CameraEffectRenderer.ShaderBackend {

    private static final ResourceLocation POST_DEF =
            ResourceLocation.fromNamespaceAndPath(MCphone.MODID, "shaders/post/camera_fx.json");

    private PostChain chain;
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
        if (c == null) return false;

        try {
            c.setUniform("TimeSec", timeSec);
            c.setUniform("NightVision", nightVision ? 1.0f : 0.0f);
            c.setUniform("NvIntensity", nvIntensity);
            c.setUniform("TintR", preset.tintR());
            c.setUniform("TintG", preset.tintG());
            c.setUniform("TintB", preset.tintB());
            c.setUniform("Scanline", preset.scanline());
            c.setUniform("Vignette", preset.vignette());
            c.setUniform("Grain", preset.grain());
            c.setUniform("Chromatic", preset.chromatic());
            c.setUniform("Monochrome", preset.monochrome());
            c.setUniform("Letterbox", preset.letterbox());

            c.process(partialTick);
            mc.getMainRenderTarget().bindWrite(false);
            return true;
        } catch (Throwable t) {
            failed = true;
            MCphone.LOGGER.warn("[MCphone] Failed applying 1.21.1 camera_fx shader, using 2D fallback: {}", t.toString());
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
                chainW = target.width;
                chainH = target.height;
            } catch (Exception e) {
                failed = true;
                MCphone.LOGGER.warn("[MCphone] Unable to build camera_fx PostChain: {}", e.toString());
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
        chainW = 0;
        chainH = 0;
        failed = false;
    }
}
