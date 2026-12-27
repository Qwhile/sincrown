package com.sincrown.garden;

import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import com.sincrown.SinCrown;
import java.io.IOException;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.*;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static com.sincrown.garden.GardenRealm.*;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class GardenTests {
    private static final String EMPTY = "bastion/mobs/empty";
    private static LevelStem stem(GameTestHelper t) throws IOException {
        var server = t.getLevel().getServer();
        try (var reader = server.getResourceManager().openAsReader(SinCrown.id("dimension/crimson_garden.json"))) {
            return LevelStem.CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, t.getLevel().registryAccess()),
                    JsonParser.parseReader(reader)).getOrThrow();
        }
    }

    @GameTest(template=EMPTY, batch="garden_paths")
    public static void galleryPaths(GameTestHelper t) throws IOException {
        var level = t.getLevel();
        var generator = (GardenTerraces) stem(t).generator();
        var random = level.getChunkSource().randomState();
        var heights = LevelHeightAccessor.create(0, 192);
        var biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
        var chunk = new ProtoChunk(new ChunkPos(-1, 0), UpgradeData.EMPTY, heights, biomes, null);
        generator.fillFromNoise(Blender.empty(), random, level.structureManager(), chunk).join();
        var column = generator.getBaseColumn(-1, 0, heights, random);
        for (int y = 0; y <= 64; y++) t.assertTrue(chunk.getBlockState(new BlockPos(-1,y,0)) == column.getBlock(y), "incorrect substrate");
        t.assertTrue(chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG,15,0) == GardenTerraces.FLOOR, "wrong approach height");
        var tiles = EnumSet.noneOf(GardenTerraces.Tile.class);
        for (int x = -48; x < 48; x++) for (int z = -48; z < 48; z++) {
            var plot = GardenTerraces.plot(random, x, z);
            t.assertTrue(plot.equals(GardenTerraces.plot(random, x & ~15, z & ~15)), "plot seam");
            var tile = plot.tile(x, z);
            tiles.add(tile);
            var crossing = GardenTerraces.crossing(new BlockPos(x, 80, z));
            if (Math.abs(crossing.getX() - x) <= 3 || Math.abs(crossing.getZ() - z) <= 3)
                t.assertTrue(tile == GardenTerraces.Tile.MARBLE || tile == GardenTerraces.Tile.INLAY, "blocked gate or avenue");
        }
        t.assertTrue(tiles.containsAll(List.of(GardenTerraces.Tile.ROSE, GardenTerraces.Tile.LAMP,
                GardenTerraces.Tile.HEDGE, GardenTerraces.Tile.OBELISK)), "missing garden features");
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="garden_sites")
    public static void gardenStructures(GameTestHelper t) throws IOException {
        var level = t.getLevel();
        var realm = stem(t);
        var biome = realm.generator().getBiomeSource().possibleBiomes().iterator().next();
        var spawns = biome.value().getMobSettings().getMobs(MobCategory.MONSTER).unwrap();
        for (var type : List.of(GardenMob.DANCER.get(),GardenMob.SIREN.get()))
            t.assertTrue(SpawnPlacements.hasPlacement(type) && spawns.stream().anyMatch(s -> s.type == type), "native spawn");
        for (boolean pavilion : List.of(true, false)) {
            var key = SinCrown.id(pavilion ? "rose_pavilion" : "crimson_theater");
            var set = level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET).get(key);
            t.assertTrue(set.structures().getFirst().structure().value().biomes().contains(biome), "wrong biome");
            var template = level.getStructureManager().get(key).orElseThrow();
            for (var rotation : Rotation.values()) {
                var settings = new StructurePlaceSettings().setRotation(rotation);
                BlockPos base = new BlockPos(-64,63,48);
                var box = template.getBoundingBox(settings, base);
                var focal = template.filterBlocks(base,settings,pavilion ? Blocks.CHEST : ALTAR.get());
                t.assertTrue(focal.size() == 1 && focal.getFirst().pos().equals(box.getCenter().atY(box.minY()+(pavilion?29:5))), "wrong beam target");
                if (!pavilion) continue;
                var table = level.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE,
                        ResourceLocation.parse(focal.getFirst().nbt().getString("LootTable"))));
                var params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, base.getCenter()).create(LootContextParamSets.CHEST);
                for (int seed=1; seed<=12; seed++) t.assertTrue(table.getRandomItems(params,seed).stream()
                        .filter(item -> item.is(SEAL.get())).mapToInt(ItemStack::getCount).sum()==1, "seal guarantee");
            }
        }
        t.succeed();
    }

    /** Exercise vanilla random-spread exclusion and jigsaw placement, not just the template metadata. */
    @GameTest(template=EMPTY, batch="garden_spread")
    public static void gardenSpread(GameTestHelper t) throws IOException {
        var level = t.getLevel();
        var registries = level.registryAccess();
        var sets = registries.lookupOrThrow(Registries.STRUCTURE_SET);
        var generator = stem(t).generator();
        var random = level.getChunkSource().randomState();
        var heights = LevelHeightAccessor.create(0, 192);
        for (long seed : new long[]{-1841, 0, 7927}) {
            var state = generator.createState(sets, random, seed);
            var sites = new ArrayList<net.minecraft.world.level.levelgen.structure.BoundingBox>();
            for (String id : List.of("crimson_theater", "rose_pavilion")) {
                var structure = registries.registryOrThrow(Registries.STRUCTURE)
                        .getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE, SinCrown.id(id)));
                var spread = (net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement)
                        state.getPlacementsForStructure(structure).getFirst();
                int found = 0;
                for (int i = -2; i <= 2; i++) for (int j = -2; j <= 2; j++) {
                    var pos = spread.getPotentialStructureChunk(seed, i * spread.spacing(), j * spread.spacing());
                    if (!spread.isStructureChunk(state, pos.x, pos.z)) continue;
                    var site = structure.value().generate(registries, generator, generator.getBiomeSource(), random,
                            level.getStructureManager(), seed, pos, 0, heights, structure.value().biomes()::contains);
                    t.assertTrue(site.isValid() && site.getPieces().size() == 1, "invalid garden start: " + id);
                    var box = site.getPieces().getFirst().getBoundingBox();
                    t.assertTrue(box.minY() == GardenTerraces.FLOOR, "floating or buried " + id + ": " + box);
                    t.assertTrue(sites.stream().noneMatch(box::intersects), "overlap at " + box);
                    sites.add(box);
                    if (Math.hypot(box.getCenter().getX(), box.getCenter().getZ()) < 640) found++;
                }
                t.assertTrue(found >= (id.equals("rose_pavilion") ? 3 : 1), "insufficient structures in beam range");
            }
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="garden_gate")
    public static void gardenGate(GameTestHelper t) {
        var l = t.getLevel();
        var p = new FakePlayer(l,new GameProfile(UUID.randomUUID(),"GardenGate"));
        var base = t.absolutePos(new BlockPos(1,10,1));
        var hand = InteractionHand.MAIN_HAND;
        try {
            p.setData(GardenPortal.RETURN, GlobalPos.of(l.dimension(), base));
            for (var dir : List.of(Direction.EAST, Direction.SOUTH)) {
                var start = dir == Direction.EAST ? base : base.east(5);
                p.setPos(start.getCenter());
                for (int i=-1; i<=2; i++) for (int j=-1; j<=3; j++)
                    if ((i==-1 || i==2) ^ (j==-1 || j==3)) l.setBlockAndUpdate(start.relative(dir,i).above(j), FRAME.get().defaultBlockState());
                p.setItemInHand(hand,ItemStack.EMPTY);
                t.assertTrue(!GardenPortal.ignite(p,start.below(),hand), "key bypass");
                p.setItemInHand(hand,new ItemStack(KEY.get()));
                l.setBlockAndUpdate(start.above(),Blocks.STONE.defaultBlockState());
                t.assertTrue(!GardenPortal.ignite(p,start.below(),hand), "obstruction");
                l.removeBlock(start.above(),false);
                var hit = new BlockHitResult(start.below().getCenter(), Direction.UP, start.below(), false);
                t.assertTrue(KEY.get().useOn(new UseOnContext(p, hand, hit)).consumesAction(), "key use");
                for (int x = 0; x < 2; x++) for (int y = 0; y < 3; y++) {
                    var pane = l.getBlockState(start.relative(dir,x).above(y));
                    t.assertTrue(pane.is(PORTAL) && pane.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_AXIS)
                            == dir.getAxis(), "missing or misaligned pane");
                }
            }
            t.assertTrue(p.getData(GardenPortal.RETURN).pos().equals(base), "ignition changed home");
        } finally {
            for (var pos : BlockPos.betweenClosed(base.offset(-1,-1,-1),base.offset(6,3,2)))
                if (l.getBlockState(pos).is(FRAME) || l.getBlockState(pos).is(PORTAL)) l.removeBlock(pos,false);
            p.discard();
        }
        t.succeed();
    }

    private static ItemStack craft(GameTestHelper t, ItemStack... grid) {
        var level = t.getLevel();
        var input = CraftingInput.of(3, 3, List.of(grid));
        return level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow()
                .value().assemble(input, level.registryAccess());
    }

    @GameTest(template=EMPTY, batch="garden_workbench")
    public static void survivalAccess(GameTestHelper t) {
        var frame = craft(t, new ItemStack(Items.OBSIDIAN), new ItemStack(Items.DEEPSLATE_BRICKS), new ItemStack(Items.OBSIDIAN),
                new ItemStack(Items.DEEPSLATE_BRICKS), new ItemStack(Items.ROSE_BUSH), new ItemStack(Items.DEEPSLATE_BRICKS),
                new ItemStack(Items.OBSIDIAN), new ItemStack(Items.DEEPSLATE_BRICKS), new ItemStack(Items.OBSIDIAN));
        t.assertTrue(frame.is(FRAME.get().asItem()) && frame.getCount() == 4, "frame recipe");
        var key = craft(t, new ItemStack(Items.GOLD_INGOT), new ItemStack(Items.STRING), new ItemStack(Items.ROSE_BUSH),
                new ItemStack(Items.ENDER_PEARL), new ItemStack(Items.AMETHYST_SHARD), ItemStack.EMPTY,
                ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY);
        t.assertTrue(key.is(KEY.get()) && key.getCount() == 1, "key recipe");
        var seals = new ItemStack(SEAL.get(), 3);
        t.assertTrue(!offering(seals.copyWithCount(2)) && !offering(new ItemStack(SILK.get(), 3))
                && offering(seals) && seals.getCount() == 3, "single-stack requirement");
        var level = t.getLevel();
        var p = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "GardenVisitor"));
        var pos = t.absolutePos(new BlockPos(1,10,1));
        try {
            p.setPos(pos.above().getBottomCenter());
            level.setBlockAndUpdate(pos, ALTAR.get().defaultBlockState());
            p.setItemInHand(InteractionHand.MAIN_HAND, seals);
            t.assertTrue(!summon(p, pos, InteractionHand.MAIN_HAND) && seals.getCount() == 3, "out-of-realm summoning");
        } finally {
            level.removeBlock(pos, false);
            p.discard();
        }
        t.succeed();
    }
}
