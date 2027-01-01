package com.sincrown.banquet;

import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class HoneyRecipeTests {
    @GameTest(template = "bastion/mobs/empty")
    public static void banquetHoney(GameTestHelper t) {
        for (Item drop : List.of(RotBanquet.CHITIN.get(), RotBanquet.INGOT.get())) {
            var input = new SingleRecipeInput(new ItemStack(drop));
            cook(t, RecipeType.SMELTING, input, 200);
            cook(t, RecipeType.SMOKING, input, 100);
        }

        craft(t, 3, " H H H H ", Items.HONEYCOMB, Items.HONEY_BLOCK);
        craft(t, 2, "HHHH", Items.HONEYCOMB, Items.HONEYCOMB_BLOCK);
        craft(t, 2, "HHHH", Items.HONEY_BOTTLE, Items.HONEY_BLOCK);
        t.succeed();
    }

    private static <T extends AbstractCookingRecipe> void cook(GameTestHelper t, RecipeType<T> type,
                                                               SingleRecipeInput input, int ticks) {
        var level = t.getLevel();
        var matches = level.getRecipeManager().getRecipesFor(type, input, level);
        t.assertTrue(matches.size() == 1, "missing or ambiguous " + type + " for " + input);
        var recipe = matches.getFirst().value();
        var result = recipe.assemble(input, level.registryAccess());
        t.assertTrue(recipe.getCookingTime() == ticks && result.is(Items.HONEYCOMB) && result.getCount() == 1,
                "wrong honeycomb yield or time for " + type + ": " + input);
    }

    private static void craft(GameTestHelper t, int size, String pattern, Item item, Item expected) {
        var level = t.getLevel();
        var input = CraftingInput.of(size, size, pattern.chars()
                .mapToObj(c -> c == ' ' ? ItemStack.EMPTY : new ItemStack(item)).toList());
        var matches = level.getRecipeManager().getRecipesFor(RecipeType.CRAFTING, input, level);
        t.assertTrue(matches.size() == 1, "missing or ambiguous recipe for " + expected);
        var result = matches.getFirst().value().assemble(input, level.registryAccess());
        t.assertTrue(result.is(expected) && result.getCount() == 1, "expected one " + expected + ", got " + result);
    }
}
