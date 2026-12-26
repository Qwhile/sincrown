package com.sincrown.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.sincrown.SinCrown;
import com.sincrown.greed.GildedSlash;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** A bevel on both sides keeps the blade readable even at eye level. Local +Z is the cast direction. */
final class GildedSlashRenderer extends EntityRenderer<GildedSlash> {
    private static final ResourceLocation TEXTURE = SinCrown.id("textures/entity/gilded_slash.png");
    private static final int SEGMENTS = 32;

    GildedSlashRenderer(EntityRendererProvider.Context context) { super(context); }
    @Override public ResourceLocation getTextureLocation(GildedSlash slash) { return TEXTURE; }

    @Override public void render(GildedSlash slash, float yaw, float partial, PoseStack pose, MultiBufferSource out, int light) {
        float progress = Mth.clamp((slash.tickCount - 1 + partial) / GildedSlash.TICKS, 0, 1);
        float fade = Mth.clamp((1 - progress) * 4, 0, 1);
        if (fade <= 0) return;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-slash.getYRot()));
        pose.mulPose(Axis.XP.rotationDegrees(slash.getXRot()));
        pose.scale(GildedSlash.halfWidth(progress), fade, 1);
        var buffer = out.getBuffer(RenderType.entityTranslucentCull(TEXTURE));
        int alpha = Math.round(255 * fade);
        for (int i = 0; i < SEGMENTS; i++) {
            float a = 2f * i / SEGMENTS - 1, b = 2f * (i + 1) / SEGMENTS - 1;
            face(buffer, pose.last(), a, b, 1, alpha);
            face(buffer, pose.last(), b, a, -1, alpha);
        }
        pose.popPose();
    }

    private static void face(VertexConsumer buf, PoseStack.Pose pose, float a, float b, int sign, int alpha) {
        for (int i = 0; i < 2; i++) {
            float front = i == 0 ? 0 : .25f, back = i == 0 ? .25f : 1;
            vertex(buf, pose, a, front, sign, alpha);
            vertex(buf, pose, b, front, sign, alpha);
            vertex(buf, pose, b, back, sign, alpha);
            vertex(buf, pose, a, back, sign, alpha);
        }
    }

    private static void vertex(VertexConsumer buf, PoseStack.Pose pose, float x, float v, int sign, int alpha) {
        float taper = 1 - x * x;
        float y = v == .25f ? sign * .15f * taper : 0;
        float z = -GildedSlash.curve(x) - v * .95f * taper;
        buf.addVertex(pose, x, y, z).setColor(255, 255, 255, alpha).setUv((x + 1) * .5f, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0, sign, 0);
    }
}
