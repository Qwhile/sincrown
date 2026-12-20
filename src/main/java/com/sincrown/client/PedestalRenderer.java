package com.sincrown.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.sincrown.altar.PedestalEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.AABB;

public final class PedestalRenderer implements BlockEntityRenderer<PedestalEntity> {
    private final ItemRenderer items;

    public PedestalRenderer(BlockEntityRendererProvider.Context ctx) { items = ctx.getItemRenderer(); }

    @Override public AABB getRenderBoundingBox(PedestalEntity entity) {
        return new AABB(entity.getBlockPos()).expandTowards(0, 1, 0);
    }

    @Override public void render(PedestalEntity entity, float partial, PoseStack pose, MultiBufferSource buffers,
                                 int light, int overlay) {
        if (entity.item().isEmpty() || entity.getLevel() == null) return;
        float time = entity.getLevel().getGameTime() % 7200 + partial;
        pose.pushPose();
        pose.translate(.5, 1.39 + .05 * Math.sin(time * Math.PI / 40), .5);
        pose.mulPose(Axis.YP.rotationDegrees(time * 2));
        pose.scale(.56f, .56f, .56f);
        items.renderStatic(entity.item(), ItemDisplayContext.FIXED, light, overlay, pose, buffers, entity.getLevel(), 0);
        pose.popPose();
    }
}
