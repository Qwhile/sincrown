package com.sincrown.client.mixin;

import com.sincrown.client.SinCrownClient;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
abstract class MarkedMealMixin {
    @Inject(method = "canEat", at = @At("RETURN"), cancellable = true)
    private void sincrown$clientMark(boolean always, CallbackInfoReturnable<Boolean> cir) {
        if ((Object)this instanceof LocalPlayer && SinCrownClient.mawMark()) cir.setReturnValue(true);
    }
}
