package com.sincrown.mixin;

import com.sincrown.wrath.WrathState;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** LivingHealEvent has no cause. Limit only the saturated and slow hunger heals. */
@Mixin(FoodData.class)
abstract class FoodDataMixin {
    @Redirect(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;heal(F)V"), require = 2)
    private void sincrown$bloodBoil(Player player, float amount) {
        player.heal(player instanceof ServerPlayer p && WrathState.boiling(p) ? amount * .25f : amount);
    }
}
