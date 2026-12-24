package com.sincrown.mixin;

import com.sincrown.gluttony.GluttonyFood;
import com.sincrown.registry.GluttonyItems;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(Player.class)
abstract class PlayerFoodMixin {
    @Inject(method = "<init>", at = @At("RETURN"))
    private void sincrown$init(CallbackInfo ci) {
        if ((Object)this instanceof ServerPlayer p) ((GluttonyFood.Context)p.getFoodData()).sincrown$bind(p, ItemStack.EMPTY);
    }
    @Inject(method = "eat", at = @At("HEAD"))
    private void sincrown$meal(Level level, ItemStack stack, FoodProperties food, CallbackInfoReturnable<ItemStack> cir) {
        if ((Object)this instanceof ServerPlayer p) ((GluttonyFood.Context)p.getFoodData()).sincrown$bind(p, stack);
    }
    @Inject(method = "canEat", at = @At("RETURN"), cancellable = true)
    private void sincrown$mark(boolean always, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValue() && (Object)this instanceof ServerPlayer p && GluttonyItems.mark(p)) cir.setReturnValue(true);
    }
}
