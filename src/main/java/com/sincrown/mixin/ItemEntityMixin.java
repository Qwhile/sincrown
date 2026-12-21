package com.sincrown.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.sincrown.greed.GreedCombat;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Vanilla merges by stack and target, losing the provenance of the smaller entity. */
@Mixin(ItemEntity.class)
abstract class ItemEntityMixin {
    @Inject(method = "tryToMerge", at = @At("HEAD"), cancellable = true, require = 1)
    private void sincrown$keepLootSeparate(ItemEntity other, CallbackInfo ci) {
        ItemEntity self = (ItemEntity)(Object)this;
        if (!self.level().isClientSide && GreedCombat.isFresh(self) != GreedCombat.isFresh(other)) ci.cancel();
    }

    // Inventory.add may move part of the stack and return false on its final, full
    // inventory pass. In that case playerTouch never fires ItemEntityPickupEvent.Post.
    @WrapOperation(method = "playerTouch", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Inventory;add(Lnet/minecraft/world/item/ItemStack;)Z"), require = 1)
    private boolean sincrown$partialPickup(Inventory inv, ItemStack stack, Operation<Boolean> original) {
        var item = (ItemEntity)(Object)this;
        int before = stack.getCount();
        boolean success = original.call(inv, stack);
        if (!success && before > stack.getCount() && !stack.isEmpty())
            GreedCombat.partialPickup(inv.player, item, before - stack.getCount());
        return success;
    }
}
