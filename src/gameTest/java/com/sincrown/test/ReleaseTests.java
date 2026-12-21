package com.sincrown.test;

import com.mojang.authlib.GameProfile;
import com.sincrown.SinCrown;
import com.sincrown.data.SinData;
import com.sincrown.registry.EnvyItems;
import com.sincrown.registry.GuideBook;
import com.sincrown.registry.ModBlocks;
import com.sincrown.registry.ModCreativeTabs;
import com.sincrown.rift.MirrorRift;
import com.sincrown.treasury.SunkenTreasury;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class ReleaseTests {
    // Use player-facing material layouts, not the recipe's own ingredient array.
    private static ItemStack craft(GameTestHelper test, ItemLike result, int count, String grid) {
        var level = test.getLevel();
        var input = CraftingInput.of(3, 3, grid.chars().mapToObj(c -> switch (c) {
            case 'd' -> new ItemStack(Items.COBBLED_DEEPSLATE);
            case 'g' -> new ItemStack(Items.GOLD_INGOT);
            case 'a' -> new ItemStack(Items.AMETHYST_SHARD);
            case 'i' -> new ItemStack(Items.IRON_INGOT);
            case 's' -> new ItemStack(Items.IRON_SWORD);
            case 'o' -> new ItemStack(Items.OBSIDIAN);
            case 'h' -> new ItemStack(MirrorRift.SHARD.get());
            case 'p' -> new ItemStack(MirrorRift.PLATE.get());
            case 'r' -> new ItemStack(EnvyItems.SHARD.get());
            case 'm' -> new ItemStack(MirrorRift.STONE.get());
            case 't' -> new ItemStack(MirrorRift.BRICKS.get());
            case 'b' -> new ItemStack(Items.BOOK);
            case 'c' -> new ItemStack(Items.CHARCOAL);
            case ' ' -> ItemStack.EMPTY;
            default -> throw new IllegalArgumentException(grid);
        }).toList());
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level)
                .orElseThrow(() -> new AssertionError("No recipe for " + grid));
        var stack = recipe.value().assemble(input, level.registryAccess());
        test.assertTrue(stack.is(result.asItem()) && stack.getCount() == count, grid + " produced " + stack);
        return stack;
    }

    @GameTest(template = "bastion/mobs/empty")
    public static void workbench(GameTestHelper t) {
        var guide = GuideBook.stack();
        t.assertTrue(ItemStack.matches(guide, craft(t, guide.getItem(), 1, "c  " + "   " + "  b")), "wrong book component");
        craft(t, ModBlocks.ALTAR.get(), 1, "gag" + " d " + "ddd");
        craft(t, ModBlocks.PEDESTAL.get(), 4, "dgd" + " d " + "ddd");
        craft(t, MirrorRift.STONE.get(), 8, "ddd" + "dad" + "ddd");
        craft(t, MirrorRift.KEY.get(), 1, " ag" + " ia" + "i  ");
        craft(t, MirrorRift.BRICKS.get(), 4, "mm " + "mm " + "   ");
        craft(t, MirrorRift.BRICKS.get(), 16, "   " + " p " + "   ");
        craft(t, MirrorRift.PILLAR.get(), 2, "   " + "  t" + "  t");
        var blade = craft(t, EnvyItems.BLADE.get(), 1, " ha" + "hsh" + "ah ");
        t.assertTrue(blade.get(EnvyItems.ENERGY.get()) == 0, "blade missing energy");
        craft(t, EnvyItems.MASK.get(), 1, "hgh" + "p p" + " h ");
        craft(t, EnvyItems.MASK.get(), 1, "hgr" + "o o" + " r ");
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty")
    public static void collection(GameTestHelper t) {
        var level = t.getLevel();
        var tab = ModCreativeTabs.MAIN.get();
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(level.enabledFeatures(), false, level.registryAccess()));
        var expected = BuiltInRegistries.ITEM.entrySet().stream()
                .filter(e -> e.getKey().location().getNamespace().equals(SinCrown.MODID))
                .map(e -> e.getValue()).collect(Collectors.toSet());
        var stacks = List.copyOf(tab.getDisplayItems());
        t.assertTrue(stacks.size() == expected.size() + 1 && ItemStack.matches(stacks.getFirst(), GuideBook.stack())
                && stacks.stream().skip(1).map(ItemStack::getItem).collect(Collectors.toSet()).equals(expected),
                "Creative collection incomplete");
        for (var block : List.of(ModBlocks.ALTAR, ModBlocks.PEDESTAL, MirrorRift.STONE, MirrorRift.BRICKS,
                MirrorRift.PILLAR, MirrorRift.CRYSTAL, SunkenTreasury.FRAME, SunkenTreasury.BRICKS,
                SunkenTreasury.PILLAR, SunkenTreasury.CRYSTAL)) {
            var state = block.get().defaultBlockState();
            var drops = Block.getDrops(state, level, t.absolutePos(BlockPos.ZERO), null);
            t.assertTrue(new ItemStack(Items.IRON_PICKAXE).isCorrectToolForDrops(state) && drops.size() == 1
                    && drops.getFirst().is(block.get().asItem()), "unrecoverable block " + state);
        }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty")
    public static void returningReader(GameTestHelper t) {
        var level = t.getLevel();
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "OldReader"));
        try {
            player.setData(SinData.PLAYER, SinData.empty().withGuideIssued());
            GuideBook.issue(player);
            t.assertTrue(player.getInventory().isEmpty(), "duplicate guide on update");
            for (var recipe : level.getRecipeManager().getRecipes()) {
                if (recipe.id().getNamespace().equals(SinCrown.MODID))
                    t.assertTrue(!recipe.value().isIncomplete() && player.getRecipeBook().contains(recipe),
                            "missing recipe on returning save " + recipe.id());
            }
            for (String id : List.of("root", "awaken", "enter_rift", "shardblade", "mask", "three_cores", "faceless_mimic",
                    "awaken_greed", "enter_treasury", "three_seals", "gilded_reaper", "gilded_monocle", "gilded_sovereign")) {
                var holder = level.getServer().getAdvancements().get(SinCrown.id(id));
                t.assertTrue(holder != null && holder.value().display().isPresent(), "missing advancement " + id);
            }
        } finally {
            player.discard();
        }
        t.succeed();
    }
}
