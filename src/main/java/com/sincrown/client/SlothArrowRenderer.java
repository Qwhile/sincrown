package com.sincrown.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sincrown.SinCrown;
import com.sincrown.sloth.SlothArrow;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** Camera-facing dart with a bright stasis core; the trail itself is emitted by SlothBowFx. */
final class SlothArrowRenderer extends EntityRenderer<SlothArrow> {
    private static final ResourceLocation TEXTURE = SinCrown.id("textures/entity/stasis_arrow.png");

    SlothArrowRenderer(EntityRendererProvider.Context context) { super(context); }
    @Override public ResourceLocation getTextureLocation(SlothArrow entity) { return TEXTURE; }

    @Override public void render(SlothArrow arrow, float yaw, float partial, PoseStack pose, MultiBufferSource out, int light) {
        pose.pushPose();
        pose.translate(0, arrow.getBbHeight() * .5, 0);
        pose.mulPose(entityRenderDispatcher.cameraOrientation());
        float s = .24f;
        var buf = out.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE, false));
        vertex(buf, pose, -s, -s, 0, 1);
        vertex(buf, pose, s, -s, 1, 1);
        vertex(buf, pose, s, s, 1, 0);
        vertex(buf, pose, -s, s, 0, 0);
        pose.popPose();
        super.render(arrow, yaw, partial, pose, out, light);
    }

    private static void vertex(com.mojang.blaze3d.vertex.VertexConsumer buf, PoseStack pose, float x, float y, float u, float v) {
        buf.addVertex(pose.last(), x, y, 0).setColor(255, 255, 255, 235).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose.last(), 0, 0, 1);
    }
}
