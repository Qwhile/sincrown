package com.sincrown.registry;

import com.sincrown.SinCrown;
import com.sincrown.data.SinData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import vazkii.patchouli.api.PatchouliAPI;

public final class GuideBook {
    public static ItemStack stack() {
        return PatchouliAPI.get().getBookStack(SinCrown.id("apocalypse_book")).copy();
    }

    public static void issue(ServerPlayer player) {
        // A returning reader may predate recipes added by a later release.
        player.awardRecipes(player.server.getRecipeManager().getRecipes().stream()
                .filter(recipe -> recipe.id().getNamespace().equals(SinCrown.MODID)).toList());
        var data = player.getData(SinData.PLAYER);
        if (data.guideIssued()) return;
        var book = stack();
        if (book.isEmpty()) return;
        player.getInventory().placeItemBackInInventory(book);
        player.setData(SinData.PLAYER, data.withGuideIssued());
    }
}
