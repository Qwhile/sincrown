package com.sincrown.firmament;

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
import static com.sincrown.firmament.FirmamentRealm.*;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class FirmamentTests {
    private static final String EMPTY = "bastion/mobs/empty";
    private static LevelStem stem(GameTestHelper t) throws IOException {
        var server = t.getLevel().getServer();
        try (var reader = server.getResourceManager().openAsReader(SinCrown.id("dimension/inverted_firmament.json"))) {
            return LevelStem.CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, t.getLevel().registryAccess()),
                    JsonParser.parseReader(reader)).getOrThrow();
        }
    }

    // The flat GameTest preset omits datapack dimensions. Mount the decoded stem only
    // for this synchronous test. FakePlayer has no network connection to accept respawn.
    @GameTest(template=EMPTY, batch="firmament_roundtrip")
    public static void firmamentRoundTrip(GameTestHelper t) throws Exception {
        var home=t.getLevel();
        var server=home.getServer();
        var data=server.getWorldData();
        var folder=java.nio.file.Files.createTempDirectory("firmament-world");
        var listener=new net.minecraft.server.level.progress.ChunkProgressListener() {
            public void updateSpawnPos(ChunkPos pos) {}
            public void onStatusChange(ChunkPos pos, net.minecraft.world.level.chunk.status.ChunkStatus status) {}
            public void start() {}
            public void stop() {}
        };
        // ChunkStatusTasks checks the server-wide options even for a detached stem.
        // The vanilla test preset disables structures. Scope this override to the test server only.
        var options = data.worldGenOptions();
        var field = net.minecraft.world.level.storage.PrimaryLevelData.class.getDeclaredField("worldOptions");
        field.setAccessible(true);
        field.set(data, new net.minecraft.world.level.levelgen.WorldOptions(options.seed(),true,false));
        try (var storage=net.minecraft.world.level.storage.LevelStorageSource.createDefault(folder).createAccess("test");
             var sky=new net.minecraft.server.level.ServerLevel(server,net.minecraft.Util.backgroundExecutor(),storage,
                     new net.minecraft.world.level.storage.DerivedLevelData(data,data.overworldData()),LEVEL,stem(t),
                     listener,false,home.getSeed(),List.of(),false,home.getRandomSequences())) {
            var levels=server.forgeGetWorldMap();
            var p=new FakePlayer(home,new GameProfile(UUID.randomUUID(),"Pilgrim"));
            var base=t.absolutePos(new BlockPos(1,10,1));
            t.assertTrue(levels.putIfAbsent(LEVEL,sky)==null,"test level already installed");
            try {
                p.setPos(base.getBottomCenter());
                for(int x=-1;x<=2;x++) for(int y=-1;y<=3;y++)
                    if ((x==-1 || x==2) ^ (y==-1 || y==3)) home.setBlockAndUpdate(base.offset(x,y,0),FRAME.get().defaultBlockState());
                p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(KEY.get()));
                t.assertTrue(FirmamentPortal.ignite(p,base.below(),InteractionHand.MAIN_HAND),"light gate");
                var out=PORTAL.get().getPortalDestination(home,p,base);
                t.assertTrue(out!=null && out.newLevel()==sky,"no safe outbound pad");
                p.setServerLevel(sky);
                p.setPos(out.pos());
                out.postDimensionTransition().onTransition(p);
                t.assertTrue(p.getData(FirmamentPortal.RETURN).equals(GlobalPos.of(home.dimension(),base)),"lost origin");
                com.sincrown.sin.GuidanceAndFeedbackTests.firmamentRoute(t,p);
                var gate=BlockPos.findClosestMatch(p.blockPosition(),6,4,q -> sky.getBlockState(q).is(PORTAL)).orElseThrow();
                p.setPos(gate.getBottomCenter());
                var back=PORTAL.get().getPortalDestination(sky,p,gate);
                t.assertTrue(back!=null && back.newLevel()==home && back.pos().distanceTo(base.getCenter())<6,"return route");
                p.setServerLevel(home);
                p.setPos(back.pos());
                back.postDimensionTransition().onTransition(p);
                t.assertTrue(!p.hasData(FirmamentPortal.RETURN),"stale return point");
            } finally {
                levels.remove(LEVEL,sky);
                server.markWorldsDirty();
                p.discard();
                for(var q:BlockPos.betweenClosed(base.offset(-1,-1,0),base.offset(2,3,0)))
                    if(home.getBlockState(q).is(FRAME)||home.getBlockState(q).is(PORTAL)) home.removeBlock(q,false);
            }
        } finally {
            field.set(data,options);
            org.apache.commons.io.FileUtils.deleteDirectory(folder.toFile());
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="firmament_paths")
    public static void islandPaths(GameTestHelper t) throws IOException {
        var level = t.getLevel();
        var generator = (FirmamentIslands) stem(t).generator();
        var random = level.getChunkSource().randomState();
        var heights = LevelHeightAccessor.create(0, 192);
        var biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
        var chunk = new ProtoChunk(new ChunkPos(-1, 0), UpgradeData.EMPTY, heights, biomes, null);
        generator.fillFromNoise(Blender.empty(), random, level.structureManager(), chunk).join();
        var column = generator.getBaseColumn(-1, 0, heights, random);
        for (int y = 0; y <= 112; y++) t.assertTrue(chunk.getBlockState(new BlockPos(-1,y,0)) == column.getBlock(y), "incorrect substrate");
        t.assertTrue(chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG,15,0) == FirmamentIslands.FLOOR, "wrong approach height");
        for (int x=-96;x<=96;x++) for (int z=-1;z<=1;z++)
            t.assertTrue(FirmamentIslands.depth(x,z)>0 && FirmamentIslands.depth(z,x)>0,"broken bridge");
        t.assertTrue(FirmamentIslands.depth(24,24)==0,"missing void");
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="firmament_sites")
    public static void firmamentStructures(GameTestHelper t) throws IOException {
        var level = t.getLevel();
        var realm = stem(t);
        var biome = realm.generator().getBiomeSource().possibleBiomes().iterator().next();
        var spawns = biome.value().getMobSettings().getMobs(MobCategory.MONSTER).unwrap();
        for (var type : List.of(FirmamentMob.GUARD.get(),FirmamentMob.CANTOR.get()))
            t.assertTrue(SpawnPlacements.hasPlacement(type) && spawns.stream().anyMatch(s -> s.type == type), "native spawn");
        for (boolean tower : List.of(true, false)) {
            var key = SinCrown.id(tower ? "broken_crown_tower" : "unclaimed_court");
            var set = level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET).get(key);
            t.assertTrue(set.structures().getFirst().structure().value().biomes().contains(biome), "wrong biome");
            var template = level.getStructureManager().get(key).orElseThrow();
            for (var rotation : Rotation.values()) {
                var settings = new StructurePlaceSettings().setRotation(rotation);
                BlockPos base = new BlockPos(-64,63,48);
                var box = template.getBoundingBox(settings, base);
                var focal = template.filterBlocks(base,settings,tower ? Blocks.CHEST : ALTAR.get());
                t.assertTrue(focal.size() == 1 && focal.getFirst().pos().equals(box.getCenter().atY(box.minY()+(tower?29:5))), "wrong beam target");
                if (!tower) continue;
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
    @GameTest(template=EMPTY, batch="firmament_spread")
    public static void firmamentSpread(GameTestHelper t) throws IOException {
        var level = t.getLevel();
        var registries = level.registryAccess();
        var sets = registries.lookupOrThrow(Registries.STRUCTURE_SET);
        var generator = stem(t).generator();
        var random = level.getChunkSource().randomState();
        var heights = LevelHeightAccessor.create(0, 192);
        for (long seed : new long[]{-1841, 0, 7927}) {
            var state = generator.createState(sets, random, seed);
            var sites = new ArrayList<net.minecraft.world.level.levelgen.structure.BoundingBox>();
            for (String id : List.of("unclaimed_court", "broken_crown_tower")) {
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
                    t.assertTrue(site.isValid() && site.getPieces().size() == 1, "invalid firmament start: " + id);
                    var box = site.getPieces().getFirst().getBoundingBox();
                    t.assertTrue(box.minY() == FirmamentIslands.FLOOR, "floating or buried " + id + ": " + box);
                    t.assertTrue(sites.stream().noneMatch(box::intersects), "overlap at " + box);
                    sites.add(box);
                    if (Math.hypot(box.getCenter().getX(), box.getCenter().getZ()) < 640) found++;
                }
                t.assertTrue(found >= (id.equals("broken_crown_tower") ? 3 : 1), "insufficient structures in beam range");
            }
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="firmament_gate")
    public static void firmamentGate(GameTestHelper t) {
        var l = t.getLevel();
        var p = new FakePlayer(l,new GameProfile(UUID.randomUUID(),"FirmamentGate"));
        var base = t.absolutePos(new BlockPos(1,10,1));
        var hand = InteractionHand.MAIN_HAND;
        try {
            p.setData(FirmamentPortal.RETURN, GlobalPos.of(l.dimension(), base));
            for (var dir : List.of(Direction.EAST, Direction.SOUTH)) {
                var start = dir == Direction.EAST ? base : base.east(5);
                p.setPos(start.getCenter());
                for (int i=-1; i<=2; i++) for (int j=-1; j<=3; j++)
                    if ((i==-1 || i==2) ^ (j==-1 || j==3)) l.setBlockAndUpdate(start.relative(dir,i).above(j), FRAME.get().defaultBlockState());
                p.setItemInHand(hand,ItemStack.EMPTY);
                t.assertTrue(!FirmamentPortal.ignite(p,start.below(),hand), "key bypass");
                p.setItemInHand(hand,new ItemStack(KEY.get()));
                l.setBlockAndUpdate(start.above(),Blocks.STONE.defaultBlockState());
                t.assertTrue(!FirmamentPortal.ignite(p,start.below(),hand), "obstruction");
                l.removeBlock(start.above(),false);
                var hit = new BlockHitResult(start.below().getCenter(), Direction.UP, start.below(), false);
                t.assertTrue(KEY.get().useOn(new UseOnContext(p, hand, hit)).consumesAction(), "key use");
                for (int x = 0; x < 2; x++) for (int y = 0; y < 3; y++) {
                    var pane = l.getBlockState(start.relative(dir,x).above(y));
                    t.assertTrue(pane.is(PORTAL) && pane.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_AXIS)
                            == dir.getAxis(), "missing or misaligned pane");
                }
            }
            t.assertTrue(p.getData(FirmamentPortal.RETURN).pos().equals(base), "ignition changed home");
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

    @GameTest(template=EMPTY, batch="firmament_workbench")
    public static void survivalAccess(GameTestHelper t) {
        var frame = craft(t, new ItemStack(Items.OBSIDIAN), new ItemStack(Items.DEEPSLATE_BRICKS), new ItemStack(Items.OBSIDIAN),
                new ItemStack(Items.DEEPSLATE_BRICKS), new ItemStack(Items.AMETHYST_BLOCK), new ItemStack(Items.DEEPSLATE_BRICKS),
                new ItemStack(Items.OBSIDIAN), new ItemStack(Items.DEEPSLATE_BRICKS), new ItemStack(Items.OBSIDIAN));
        t.assertTrue(frame.is(FRAME.get().asItem()) && frame.getCount() == 4, "frame recipe");
        for (var core : List.of("envy","greed","wrath","gluttony","sloth","lust")) {
            var item=net.minecraft.core.registries.BuiltInRegistries.ITEM.get(SinCrown.id(core+"_core"));
            var key=craft(t,new ItemStack(item),new ItemStack(Items.ENDER_EYE),new ItemStack(Items.GOLD_INGOT),
                    new ItemStack(Items.AMETHYST_SHARD),ItemStack.EMPTY,ItemStack.EMPTY,ItemStack.EMPTY,ItemStack.EMPTY,ItemStack.EMPTY);
            t.assertTrue(key.is(KEY.get()) && key.getCount()==1,"key: "+core);
        }
        var p = new FakePlayer(t.getLevel(),new GameProfile(UUID.randomUUID(),"SkyGuide"));
        try {
            p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(SEAL.get(),2));
            t.assertTrue(!ready(p),"premature court");
            p.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(SEAL.get()));
            t.assertTrue(ready(p) && p.getInventory().countItem(SEAL.get())==3,"three seals across stacks");
        } finally { p.discard(); }
        t.succeed();
    }
}
