package com.sincrown.mixin;

import com.sincrown.gluttony.GluttonyFood;
import com.sincrown.gluttony.GluttonyState;
import com.sincrown.wrath.WrathState;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FoodData.class)
abstract class FoodDataMixin implements GluttonyFood.Context {
    @Shadow private int foodLevel;
    @Shadow private float exhaustionLevel;
    @Unique private ServerPlayer sincrown$owner;
    @Unique private ItemStack sincrown$meal = ItemStack.EMPTY;
    @Unique private int sincrown$before;

    @Override public void sincrown$bind(ServerPlayer owner, ItemStack meal) {
        sincrown$owner = owner;
        sincrown$meal = meal;
    }
    @Inject(method = "add", at = @At("HEAD"))
    private void sincrown$before(int nutrition, float saturation, CallbackInfo ci) { sincrown$before = foodLevel; }
    @Inject(method = "add", at = @At("RETURN"))
    private void sincrown$eat(int nutrition, float saturation, CallbackInfo ci) {
        if (sincrown$owner == null) return;
        var meal = sincrown$meal;
        sincrown$meal = ItemStack.EMPTY;
        GluttonyFood.onEat(sincrown$owner, meal, nutrition, saturation, sincrown$before);
    }
    @Inject(method = "tick", at = @At("HEAD"))
    private void sincrown$limit(Player player, CallbackInfo ci) {
        if (player instanceof ServerPlayer p && GluttonyState.awake(p)) {
            GluttonyFood.clamp(p);
            if (GluttonyFood.metabolism(p) == 0) exhaustionLevel = 0;
        }
    }
    @ModifyVariable(method = "addExhaustion", at = @At("HEAD"), argsOnly = true)
    private float sincrown$metabolism(float amount) {
        return sincrown$owner == null ? amount : amount * GluttonyFood.metabolism(sincrown$owner);
    }
    @Redirect(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;heal(F)V"), require = 2)
    private void sincrown$bloodBoil(Player player, float amount) {
        if (player instanceof ServerPlayer p) {
            if (WrathState.boiling(p)) amount *= .25f;
            if (GluttonyState.awake(p)) amount *= .5f;
        }
        player.heal(amount);
    }
}
