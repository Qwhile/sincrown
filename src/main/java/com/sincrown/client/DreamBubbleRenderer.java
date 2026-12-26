package com.sincrown.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sincrown.SinCrown;
import com.sincrown.slumber.DreamBubble;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

final class DreamBubbleRenderer extends EntityRenderer<DreamBubble> {
    private static final ResourceLocation TEXTURE = SinCrown.id("textures/entity/dream_bubble.png");

    DreamBubbleRenderer(EntityRendererProvider.Context context) { super(context); }
    @Override public ResourceLocation getTextureLocation(DreamBubble entity) { return TEXTURE; }

    @Override public void render(DreamBubble bubble, float yaw, float partial, PoseStack pose, MultiBufferSource out, int light) {
        pose.pushPose();
        pose.translate(0, bubble.getBbHeight() * .5, 0);
        pose.mulPose(entityRenderDispatcher.cameraOrientation());
        float radius = .31f + .018f * (float)Math.sin((bubble.tickCount + partial + bubble.getId()) * .18);
        var buf = out.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE, false));
        for (int i = 0; i < 4; i++) {
            int x = i == 1 || i == 2 ? 1 : -1;
            int y = i >= 2 ? 1 : -1;
            buf.addVertex(pose.last(), radius * x, radius * y, 0).setColor(255, 255, 255, 225)
                    .setUv((x + 1) * .5f, (1 - y) * .5f).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(LightTexture.FULL_BRIGHT).setNormal(pose.last(), 0, 0, 1);
        }
        pose.popPose();
        super.render(bubble, yaw, partial, pose, out, light);
    }
}
