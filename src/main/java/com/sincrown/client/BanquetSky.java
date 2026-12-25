package com.sincrown.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.logging.LogUtils;
import com.sincrown.SinCrown;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

import java.io.IOException;

/** Shade the existing sky dome in place. No extra pass, geometry or per-frame texture uploads. */
final class BanquetSky extends RiftSky {
    private static final ResourceLocation NOISE = SinCrown.id("textures/environment/banquet_maw_noise.png");
    private static ShaderInstance mawShader;

    BanquetSky() { super("banquet_sky"); }

    static void registerShader(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), SinCrown.id("banquet_maw"),
                    DefaultVertexFormat.POSITION_TEX), shader -> mawShader = shader);
        } catch (IOException e) {
            // A resource reload disposes the previous instance even if our replacement failed.
            mawShader = null;
            LogUtils.getLogger().error("Could not load the Rot Banquet maw; using the plain sky", e);
        }
    }

    @Override void bindSkyShader(int ticks, float partial) {
        if (mawShader == null) {
            super.bindSkyShader(ticks, partial);
            return;
        }
        // Keep Minecraft's auxiliary texture slots (notably the light map) untouched.
        mawShader.setSampler("NoiseSampler", Minecraft.getInstance().getTextureManager().getTexture(NOISE));
        // Two 152-tick breaths per complete loop. Reduce before converting to float for long sessions.
        mawShader.safeGetUniform("MawTime").set((Math.floorMod(ticks, 304) + partial) / 20.0f);
        RenderSystem.setShader(() -> mawShader);
    }
}
