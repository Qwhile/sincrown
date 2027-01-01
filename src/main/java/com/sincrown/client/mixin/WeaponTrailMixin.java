package com.sincrown.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sincrown.client.vfx.WeaponTrails;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
abstract class WeaponTrailMixin {
    @Inject(method="renderItem", at=@At("HEAD"))
    private void sincrown$trail(LivingEntity wielder, ItemStack stack, ItemDisplayContext context, boolean left,
                                PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
        WeaponTrails.sample(wielder,stack,context,left,pose,buffers);
    }
}
