package com.sincrown.test;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.sincrown.SinCrown;
import com.sincrown.altar.AltarRitual;
import com.sincrown.altar.AltarStructureValidator;
import com.sincrown.altar.PedestalEntity;
import com.sincrown.data.SinData;
import com.sincrown.registry.GuideBook;
import com.sincrown.registry.ModBlocks;
import com.sincrown.sin.SinEngine;
import com.sincrown.sin.SinType;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vazkii.patchouli.common.item.ItemModBook;
import vazkii.patchouli.common.multiblock.SerializedMultiblock;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class OpeningTests {
    @GameTest(template = "bastion/mobs/empty")
    public static void guide(GameTestHelper test) {
        var level = test.getLevel();
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "SinReader"));
        try {
            GuideBook.issue(player);
            GuideBook.issue(player);
            var stack = player.getInventory().getItem(0);
            test.assertTrue(!stack.isEmpty() && ItemModBook.getBook(stack) != null, "unknown Patchouli book");
            test.assertTrue(player.getInventory().countItem(stack.getItem()) == 1
                    && player.getData(SinData.PLAYER).guideIssued(), "guide duplication");
            var recipes = level.getRecipeManager();
            for (String id : new String[]{"sin_altar", "ritual_pedestal", "apocalypse_book"}) {
                var recipe = recipes.byKey(SinCrown.id(id)).orElseThrow();
                var item = recipe.value().getResultItem(level.registryAccess());
                if (id.equals("apocalypse_book")) test.assertTrue(ItemStack.matches(stack, item), "rebind mismatch");
                else test.assertTrue(item.getCount() == (id.equals("sin_altar") ? 1 : 4), "wrong craft count");
            }
        } finally { player.discard(); }
        test.succeed();
    }

    private static void use(FakePlayer player, BlockPos pos, ItemStack stack) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var hit = new BlockHitResult(pos.getCenter(), Direction.UP, pos, false);
        var level = player.serverLevel();
        level.getBlockState(pos).useItemOn(stack, level, player, InteractionHand.MAIN_HAND, hit);
    }

    @GameTest(template = "bastion/mobs/empty")
    public static void survival(GameTestHelper test) {
        var level = test.getLevel();
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "SinSurvivor"));
        var pos = test.absolutePos(new BlockPos(0, 1, 0));
        try {
            player.setPos(pos.getCenter());
            level.setBlockAndUpdate(pos, ModBlocks.PEDESTAL.get().defaultBlockState());
            use(player, pos, new ItemStack(Items.DIAMOND));
            level.removeBlock(pos, false);
            var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1), e -> e.getItem().is(Items.DIAMOND));
            test.assertTrue(drops.size() == 1 && drops.getFirst().getItem().getCount() == 1, "display drop lost or duplicated");
            drops.forEach(ItemEntity::discard);
            SinEngine.select(player, SinType.ENVY);
            var mob = EntityType.ZOMBIE.create(level);
            mob.setPos(pos.getCenter());
            mob.hurt(player.damageSources().playerAttack(player), 100);
            test.assertTrue(player.getData(SinData.PLAYER).paths().get(SinType.ENVY).karma() == 14, "solo reward");
            mob.discard();
        } finally {
            player.discard();
        }
        test.succeed();
    }

    private static void checkProjection(GameTestHelper test, BlockPos core, String locale) throws IOException {
        String resource = "/assets/sincrown/patchouli_books/apocalypse_book/" + locale + "/entries/awakening.json";
        try (var input = OpeningTests.class.getResourceAsStream(resource);
             var reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
            var page = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("pages").get(2).getAsJsonObject();
            var ghost = new Gson().fromJson(page.get("multiblock"), SerializedMultiblock.class).toMultiblock();
            test.assertTrue(ghost.validate(test.getLevel(), core, Rotation.NONE), "projection mismatch " + locale);
        }
    }

    @GameTest(template = "bastion/mobs/empty")
    public static void altar(GameTestHelper test) throws IOException {
        var level = test.getLevel();
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "SinPilgrim"));
        var core = test.absolutePos(new BlockPos(2, 1, 2));
        var north = core.north(2);
        try {
            player.setPos(core.getCenter());
            level.setBlockAndUpdate(core, ModBlocks.ALTAR.get().defaultBlockState());
            test.assertTrue(!AltarRitual.open(player, core), "incomplete altar opened");
            for (var dir : Direction.Plane.HORIZONTAL) {
                level.setBlockAndUpdate(core.relative(dir, 2), ModBlocks.PEDESTAL.get().defaultBlockState());
            }
            checkProjection(test, core, "zh_cn");
            checkProjection(test, core, "en_us");
            var sin = SinType.ENVY;
            test.assertTrue(!AltarRitual.choose(player, sin), "bypassed interaction");
            test.assertTrue(AltarRitual.open(player, core) && AltarRitual.choose(player, SinType.PRIDE), "pride unavailable");
            player.setData(SinData.PLAYER, SinData.empty());
            test.assertTrue(AltarRitual.open(player, core), "valid altar failed");
            level.removeBlock(north, false);
            test.assertTrue(!AltarRitual.choose(player, sin), "ignored dismantled altar");
            level.setBlockAndUpdate(north, ModBlocks.PEDESTAL.get().defaultBlockState());
            var token = new ItemStack(Items.AMETHYST_SHARD, 2);
            token.set(DataComponents.CUSTOM_NAME, Component.literal("Mirror"));
            use(player, north, token);
            var display = (PedestalEntity)level.getBlockEntity(north);
            var copy = new PedestalEntity(north, display.getBlockState());
            copy.loadWithComponents(display.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
            test.assertTrue(token.getCount() == 1 && ItemStack.matches(copy.item(), token), "lost item component");
            use(player, north, ItemStack.EMPTY);
            copy.loadWithComponents(display.getUpdateTag(level.registryAccess()), level.registryAccess());
            test.assertTrue(copy.item().isEmpty() && ItemStack.matches(player.getInventory().getItem(0), token), "retrieval");
            test.assertTrue(AltarRitual.open(player, core) && AltarRitual.choose(player, sin), "free awakening");
            var prior = SinData.empty().select(SinType.GREED).grant(SinType.PRIDE);
            prior = prior.update(SinType.GREED, prior.paths().get(SinType.GREED).withKarma(219));
            player.setData(SinData.PLAYER, prior);
            test.assertTrue(!AltarRitual.choose(player, sin), "replayed ritual");
            test.assertTrue(AltarRitual.open(player, core) && !AltarRitual.choose(player, sin), "free switch");
            for (var dir : Direction.Plane.HORIZONTAL) use(player, core.relative(dir, 2), new ItemStack(Items.AMETHYST_SHARD));
            test.assertTrue(AltarStructureValidator.inspect(level, core).offered(), "offering not detected");
            test.assertTrue(AltarRitual.open(player, core), "switch failed");
            player.setPos(core.above(16).getCenter());
            test.assertTrue(!AltarRitual.choose(player, sin), "out of reach switch");
            player.setPos(core.getCenter());
            test.assertTrue(AltarRitual.open(player, core) && AltarRitual.choose(player, sin), "paid switch");
            test.assertTrue(prior.select(sin).equals(player.getData(SinData.PLAYER)), "lost paths or marks");
            test.assertTrue(AltarStructureValidator.inspect(level, core).pedestals().stream()
                    .allMatch(p -> p.item().isEmpty()), "incomplete consumption");
        } finally {
            for (var dir : Direction.Plane.HORIZONTAL) level.setBlockAndUpdate(core.relative(dir, 2), Blocks.AIR.defaultBlockState());
            level.removeBlock(core, false);
            player.discard();
        }
        test.succeed();
    }
}
