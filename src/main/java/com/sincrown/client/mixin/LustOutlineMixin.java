package com.sincrown.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import com.sincrown.client.LustHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Only opt into the outline pass when vanilla and other wrappers did not request it.
 * The tint is a renderLevel local, never an entity flag or a scoreboard mutation. */
@Mixin(LevelRenderer.class)
abstract class LustOutlineMixin {
    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;shouldEntityAppearGlowing(Lnet/minecraft/world/entity/Entity;)Z"))
    private boolean sincrown$outline(Minecraft mc, Entity entity, Operation<Boolean> original,
                                     @Share("sincrownHue") LocalIntRef hue) {
        boolean vanilla = original.call(mc, entity);
        hue.set(vanilla ? 0 : LustHud.outline(entity));
        return vanilla || hue.get() != 0;
    }

    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;getTeamColor()I"))
    private int sincrown$roseTint(Entity entity, Operation<Integer> original,
                                  @Share("sincrownHue") LocalIntRef hue) {
        int color = original.call(entity);
        return hue.get() == 0 ? color : hue.get();
    }
}
