package com.sincrown.client.vfx;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.logging.LogUtils;
import com.sincrown.SinCrown;
import com.sincrown.config.SinCrownConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL30;
import java.io.IOException;
import static net.minecraft.client.renderer.RenderStateShard.*;

public final class CrownMaterials {
    private static ShaderInstance light, lens, aura;
    private static TextureTarget copy;
    static final RenderType GLOW = RenderType.create("sincrown_filament", DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS,65536,false,false,RenderType.CompositeState.builder()
            .setShaderState(new ShaderStateShard(() -> light!=null && SinCrownConfig.VFX_QUALITY.get()>=2
                    ? light : GameRenderer.getPositionColorShader())).setTransparencyState(LIGHTNING_TRANSPARENCY)
            .setWriteMaskState(COLOR_WRITE).setCullState(NO_CULL).createCompositeState(false));
    static final RenderType LENS = RenderType.create("sincrown_refraction", DefaultVertexFormat.POSITION_TEX_COLOR,
            VertexFormat.Mode.QUADS,4096,false,false,RenderType.CompositeState.builder()
            .setShaderState(new ShaderStateShard(() -> lens)).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
            .setWriteMaskState(COLOR_WRITE).setCullState(NO_CULL).createCompositeState(false));

    static final RenderType AURA = RenderType.create("sincrown_aura", DefaultVertexFormat.POSITION_TEX_COLOR,
            VertexFormat.Mode.QUADS,8192,false,false,RenderType.CompositeState.builder()
            .setShaderState(new ShaderStateShard(() -> aura)).setTransparencyState(LIGHTNING_TRANSPARENCY)
            .setWriteMaskState(COLOR_WRITE).setCullState(NO_CULL).createCompositeState(false));
    static boolean hasAura() { return aura!=null; }

    public static void register(RegisterShadersEvent event) {
        light=null; lens=null; aura=null;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),SinCrown.id("crown_light"),
                    DefaultVertexFormat.POSITION_COLOR),shader -> light=shader);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),SinCrown.id("crown_lens"),
                    DefaultVertexFormat.POSITION_TEX_COLOR),shader -> lens=shader);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),SinCrown.id("crown_aura"),
                    DefaultVertexFormat.POSITION_TEX_COLOR),shader -> aura=shader);
        } catch(IOException ex) { LogUtils.getLogger().warn("SinCrown material unavailable",ex); }
    }
    static void time(double ticks) {
        float seconds=(float)((ticks%100000)/20);
        if(light!=null) light.safeGetUniform("Clock").set(seconds);
        if(aura!=null) aura.safeGetUniform("Clock").set(seconds);
        if(lens!=null) lens.safeGetUniform("Clock").set(seconds);
    }
    static void clear() {
        if(copy!=null) { copy.destroyBuffers(); copy=null; }
    }
    static boolean snapshot() {
        if(lens==null || !SinCrownConfig.VFX_LENS.get()) return false;
        var target=Minecraft.getInstance().getMainRenderTarget();
        if(GL30.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)!=target.frameBufferId ||
                GL30.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING)!=target.frameBufferId) return false;
        if(copy==null || copy.width!=target.width || copy.height!=target.height) {
            clear();
            copy=new TextureTarget(target.width,target.height,false,Minecraft.ON_OSX);
            copy.setFilterMode(GL30.GL_LINEAR);
            target.bindWrite(true);
        }
        int old=GL30.glGetInteger(GL30.GL_TEXTURE_BINDING_2D);
        RenderSystem.bindTexture(copy.getColorTextureId());
        GL30.glCopyTexSubImage2D(GL30.GL_TEXTURE_2D,0,0,0,0,0,target.width,target.height);
        RenderSystem.bindTexture(old);
        lens.setSampler("Scene",copy.getColorTextureId());
        return true;
    }
    static void ring(VertexConsumer out, Matrix4f matrix, float r, int tint, double opacity) {
        int argb=(int)(opacity*255)<<24 | (tint&0xffffff);
        out.addVertex(matrix,-r,-r,0).setUv(0,0).setColor(argb);
        out.addVertex(matrix,r,-r,0).setUv(1,0).setColor(argb);
        out.addVertex(matrix,r,r,0).setUv(1,1).setColor(argb);
        out.addVertex(matrix,-r,r,0).setUv(0,1).setColor(argb);
    }
}
