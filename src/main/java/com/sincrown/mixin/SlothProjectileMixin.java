package com.sincrown.mixin;

import com.sincrown.sloth.SlothDamage;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Capture the firing hand, not the item held when the arrow eventually lands. */
@Mixin(ProjectileWeaponItem.class)
abstract class SlothProjectileMixin {
    @ModifyVariable(method = "shoot", at = @At("STORE"), ordinal = 0)
    private Projectile sincrown$launch(Projectile shot, ServerLevel level, LivingEntity shooter, InteractionHand hand,
                                      ItemStack weapon, List<ItemStack> ammo, float speed, float spread,
                                      boolean critical, LivingEntity target) {
        if (shooter instanceof ServerPlayer p && hand == InteractionHand.MAIN_HAND) SlothDamage.launch(p, shot, ammo);
        return shot;
    }
}
