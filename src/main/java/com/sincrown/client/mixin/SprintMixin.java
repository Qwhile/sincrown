package com.sincrown.client.mixin;

import com.sincrown.client.SinCrownClient;
import com.sincrown.sin.SinType;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LocalPlayer.class)
abstract class SprintMixin {
    @Inject(method = "hasEnoughFoodToStartSprinting", at = @At("HEAD"), cancellable = true)
    private void sincrown$sprint(CallbackInfoReturnable<Boolean> cir) {
        var snapshot = SinCrownClient.player();
        if (snapshot != null && snapshot.data().hasSkill(SinType.GLUTTONY, "gluttony_awakening")) cir.setReturnValue(true);
    }
}
