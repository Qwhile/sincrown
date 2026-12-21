package com.sincrown.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.sincrown.SinCrown;
import com.sincrown.envy.MirrorMob;
import com.sincrown.envy.ShadowMirror;
import com.sincrown.envy.HostileEcho;
import com.sincrown.envy.EnvyMirror;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;
import software.bernie.geckolib.util.Color;

final class MirrorRenderer<T extends MirrorMob> extends GeoEntityRenderer<T> {
    private static final ResourceLocation SIGIL = SinCrown.id("textures/entity/mirror_sigil.png");
    MirrorRenderer(EntityRendererProvider.Context context) {
        super(context, new GeoModel<T>() {
            private String id(T entity) { return entity.rigName(); }
            // GeckoLib 4.9.6 still declares both single-argument methods abstract.
            @SuppressWarnings("deprecation")
            @Override public ResourceLocation getModelResource(T e) { return SinCrown.id("geo/"+id(e)+".geo.json"); }
            @SuppressWarnings("deprecation")
            @Override public ResourceLocation getTextureResource(T e) { return SinCrown.id("textures/entity/"+id(e)+".png"); }
            @Override public ResourceLocation getAnimationResource(T e) { return SinCrown.id("animations/"+id(e)+".animation.json"); }
        });
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
    }
    @Override public RenderType getRenderType(T e, ResourceLocation texture, MultiBufferSource buffers, float partial) {
        return e instanceof ShadowMirror || e instanceof HostileEcho
                ? RenderType.entityTranslucent(texture) : super.getRenderType(e, texture, buffers, partial);
    }
    @Override public Color getRenderColor(T e, float partial, int light) {
        if (e instanceof HostileEcho) return Color.ofRGBA(201, 116, 255, 185);
        if (e instanceof EnvyMirror mirror && !mirror.isTrueMirror()) return Color.ofRGBA(145, 112, 163, 255);
        return e instanceof ShadowMirror ? Color.ofRGBA(96, 255, 203, 155) : super.getRenderColor(e, partial, light);
    }
    @Override protected int getBlockLightLevel(T entity, BlockPos pos) {
        if (entity instanceof EnvyMirror mirror && mirror.isTrueMirror())
            return 12 + (int)(3*Math.cos(entity.tickCount*.26));
        return super.getBlockLightLevel(entity, pos);
    }
    @Override public void render(T e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        super.render(e, yaw, partial, pose, buffers, light);
        if (!(e instanceof EnvyMirror mirror) || !mirror.isTrueMirror()) return;
        float t = e.tickCount+partial;
        float pulse = (float)Math.sin(t*Math.PI/12);
        pose.pushPose();
        pose.translate(0, 1.34, 0);
        pose.mulPose(entityRenderDispatcher.cameraOrientation());
        pose.mulPose(Axis.ZP.rotationDegrees(1.3f*t));
        float r = 1.54f+.08f*pulse;
        var buf = buffers.getBuffer(RenderType.entityTranslucentEmissive(SIGIL, false));
        for (int i=0; i<4; i++) {
            int x = i==1 || i==2 ? 1 : -1;
            int y = i>=2 ? 1 : -1;
            buf.addVertex(pose.last(), r*x, r*y, 0).setColor(255,255,255,(int)(193+61*pulse))
                    .setUv((x+1)*.5f, (1-y)*.5f).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(LightTexture.FULL_BRIGHT).setNormal(pose.last(), 0,0,1);
        }
        pose.popPose();
    }
}
