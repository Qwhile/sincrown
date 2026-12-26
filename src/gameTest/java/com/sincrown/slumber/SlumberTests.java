package com.sincrown.slumber;

import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import com.sincrown.SinCrown;
import com.sincrown.sin.SinEngine;
import com.sincrown.sin.SinType;
import com.sincrown.sloth.SlothState;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static com.sincrown.slumber.SlumberRealm.*;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class SlumberTests {
    private static final String EMPTY = "bastion/mobs/empty";
    private static LevelStem stem(GameTestHelper t) throws IOException {
        var server = t.getLevel().getServer();
        try (var reader = server.getResourceManager().openAsReader(SinCrown.id("dimension/slumber_realm.json"))) {
            return LevelStem.CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, t.getLevel().registryAccess()),
                    JsonParser.parseReader(reader)).getOrThrow();
        }
    }

    @GameTest(template=EMPTY, batch="slumber_grid")
    public static void rectangularIslands(GameTestHelper t) throws IOException {
        var level = t.getLevel();
        var generator = (SlumberIslands)stem(t).generator();
        var random = level.getChunkSource().randomState();
        var heights = LevelHeightAccessor.create(0, 192);
        var biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
        var sizes = new HashSet<Integer>();
        var depths = new HashSet<Integer>();
        var tops = new HashSet<Integer>();
        for (int n = -8; n < 8; n++) {
            int cx = 32*n + 16;
            var slab = SlumberIslands.slab(random, cx, 16);
            t.assertTrue(slab.equals(SlumberIslands.slab(random, cx - 15, 1)), "slab discontinuity");
            tops.add(slab.top()); depths.add(slab.depth()); sizes.add(32*slab.rx()+slab.rz());
            for (int k = 0; k < 32; k++) {
                t.assertTrue(SlumberIslands.slab(random, cx+k, 16).sample(cx+k,16) != null, "east cloud gap");
                t.assertTrue(SlumberIslands.slab(random, cx, 16+k).sample(cx,16+k) != null, "south cloud gap");
            }
            for (int x = cx-slab.rx(); x <= cx+slab.rx(); x++) for (int z = 16-slab.rz(); z <= 16+slab.rz(); z++) {
                var c = slab.sample(x,z);
                t.assertTrue(c.top() == slab.top() && c.bottom() + slab.depth() == slab.top()+1, "uneven island");
            }
            t.assertTrue(slab.sample(cx+15,31) == null, "void filled");
        }
        t.assertTrue(tops.size() >= 3 && sizes.size() >= 5 && depths.size() >= 3, "missing seeded variation");
        for (int i=-2; i<2; i++) {
            var chunk = new ProtoChunk(new ChunkPos(i, 0), UpgradeData.EMPTY, heights, biomes, null);
            generator.fillFromNoise(Blender.empty(), random, level.structureManager(), chunk).join();
            for (int x=i*16; x<i*16+16; x++) for (int z=0; z<16; z++) {
                int h = generator.getBaseHeight(x,z,Heightmap.Types.WORLD_SURFACE_WG,heights,random);
                var col = generator.getBaseColumn(x,z,heights,random);
                t.assertTrue(h == chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG,x&15,z)+1, "height map mismatch");
                for (int y=44; y<=66; y++) t.assertTrue(chunk.getBlockState(new BlockPos(x,y,z)) == col.getBlock(y), "wrong terrain column");
            }
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="slumber_sites")
    public static void belfryAndTower(GameTestHelper t) throws IOException {
        var level = t.getLevel();
        var realm = stem(t);
        var biome = realm.generator().getBiomeSource().possibleBiomes().iterator().next();
        var spawns = biome.value().getMobSettings().getMobs(MobCategory.MONSTER).unwrap();
        for (var type : List.of(SlumberMob.KEEPER.get(),SlumberMob.WEAVER.get()))
            t.assertTrue(SpawnPlacements.hasPlacement(type) && spawns.stream().anyMatch(s -> s.type == type), "native spawn");
        for (boolean tower : List.of(true, false)) {
            var key = SinCrown.id(tower ? "stopped_clocktower" : "eternal_belfry");
            var set = level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET).get(key);
            t.assertTrue(set.structures().getFirst().structure().value().biomes().contains(biome), "wrong biome");
            var template = level.getStructureManager().get(key).orElseThrow();
            for (var rotation : Rotation.values()) {
                var settings = new StructurePlaceSettings().setRotation(rotation);
                BlockPos base = new BlockPos(-64,63,48);
                var box = template.getBoundingBox(settings, base);
                var focal = template.filterBlocks(base,settings,tower ? Blocks.CHEST : ALTAR.get());
                t.assertTrue(focal.size() == 1 && focal.getFirst().pos().equals(box.getCenter().atY(box.minY()+(tower?29:5))), "wrong beam target");
                var site = new SlumberIslands.Plinth(box, !tower);
                int x=box.getCenter().getX(), z=box.getCenter().getZ();
                t.assertTrue(site.sample(x,box.minZ()-1).top()==box.minY()-1, "first step buried");
                if (!tower) {
                    t.assertTrue(site.sample(x,z).bottom()<site.sample(x+13,z).bottom()
                            && site.sample(x+13,z).bottom()<site.sample(x+20,z).bottom(), "missing stacked blocks");
                    t.assertTrue(site.sample(box.maxX()+7,z).face().is(LIFT), "missing lift");
                    continue;
                }
                var table = level.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE,
                        ResourceLocation.parse(focal.getFirst().nbt().getString("LootTable"))));
                var params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, base.getCenter()).create(LootContextParamSets.CHEST);
                for (int seed=1; seed<=12; seed++) t.assertTrue(table.getRandomItems(params,seed).stream()
                        .filter(item -> item.is(SEAL.get())).mapToInt(ItemStack::getCount).sum()==1, "seal guarantee");
            }
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="slumber_gate")
    public static void clockGate(GameTestHelper t) {
        var l = t.getLevel();
        var p = new FakePlayer(l,new GameProfile(UUID.randomUUID(),"ClockGate"));
        var base = t.absolutePos(new BlockPos(1,10,1));
        var hand = InteractionHand.MAIN_HAND;
        try {
            p.setData(SlumberPortal.RETURN, GlobalPos.of(l.dimension(), base));
            for (var dir : List.of(Direction.EAST, Direction.SOUTH)) {
                var start = dir == Direction.EAST ? base : base.east(5);
                p.setPos(start.getCenter());
                for (int i=-1; i<=2; i++) for (int j=-1; j<=3; j++)
                    if ((i==-1 || i==2) ^ (j==-1 || j==3)) l.setBlockAndUpdate(start.relative(dir,i).above(j), FRAME.get().defaultBlockState());
                p.setItemInHand(hand,ItemStack.EMPTY);
                t.assertTrue(!SlumberPortal.ignite(p,start.below(),hand), "key bypass");
                p.setItemInHand(hand,new ItemStack(KEY.get()));
                l.setBlockAndUpdate(start.above(),Blocks.STONE.defaultBlockState());
                t.assertTrue(!SlumberPortal.ignite(p,start.below(),hand), "obstruction");
                l.removeBlock(start.above(),false);
                t.assertTrue(SlumberPortal.ignite(p,start.below(),hand) && l.getBlockState(start.relative(dir).above(2)).is(PORTAL), "gate axis");
            }
            t.assertTrue(p.getData(SlumberPortal.RETURN).pos().equals(base), "ignition changed home");
        } finally {
            for (var pos : BlockPos.betweenClosed(base.offset(-1,-1,-1),base.offset(6,3,2)))
                if (l.getBlockState(pos).is(FRAME) || l.getBlockState(pos).is(PORTAL)) l.removeBlock(pos,false);
            p.discard();
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="slumber_landing")
    public static void liftLanding(GameTestHelper t) {
        var l = t.getLevel();
        var pos = t.absolutePos(new BlockPos(0,9,0));
        var pad = LIFT.get();
        for (int cliff : List.of(0, 8)) {
            var p = new FakePlayer(l,new GameProfile(UUID.randomUUID(),"LiftWalker"));
            try {
                p.setPos(pos.above().getBottomCenter());
                p.setOnGround(true);
                p.setKnownMovement(new Vec3(cliff==0?.24:8, -1, 0));
                pad.stepOn(l,pos,pad.defaultBlockState(),p);
                t.assertTrue(p.getDeltaMovement().x==(cliff==0?.24:0) && p.getDeltaMovement().y>1, "invalid carried velocity");
                p.setDeltaMovement(Vec3.ZERO);
                pad.stepOn(l,pos,pad.defaultBlockState(),p);
                t.assertTrue(p.getDeltaMovement().y==0, "duplicate lift");
                p.setPos(p.position().add(0,-cliff,0));
                var land = NeoForge.EVENT_BUS.post(new LivingFallEvent(p, cliff+6, 1));
                t.assertTrue(land.getDistance()==cliff, "lost real cliff height or took launch damage");
                var again = NeoForge.EVENT_BUS.post(new LivingFallEvent(p, 6, 1));
                t.assertTrue(again.getDistance()==6, "persistent lift protection");
            } finally { SlothState.clear(p); p.discard(); }
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="slumber_cloud")
    public static void cloudTransit(GameTestHelper t) {
        var l = t.getLevel();
        var pos = t.absolutePos(new BlockPos(0,9,0));
        for (var cloud : List.of(CLOUD.get(),LIFT.get())) {
            var p = new FakePlayer(l,new GameProfile(UUID.randomUUID(),"CloudWalker"));
            try {
                p.setPos(pos.above().getBottomCenter());
                SinEngine.select(p,SinType.SLOTH);
                SinEngine.unlock(p,SinType.SLOTH,"sloth_awakening");
                p.setOnGround(true);
                for (int j=0;j<10;j++) NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(p));
                float meter=SlothState.charge(p), hp=p.getHealth();
                p.fallDistance=70;
                p.setDeltaMovement(.17,-2,0);
                cloud.fallOn(l,cloud.defaultBlockState(),pos,p,70);
                var v = p.getDeltaMovement();
                t.assertTrue(p.fallDistance==0 && p.getHealth()==hp && v.x==.17 && v.y>0 && (v.y>.8)==(cloud==LIFT.get()), "fall or launch");
                p.setSprinting(true);
                NeoForge.EVENT_BUS.post(new LivingEvent.LivingJumpEvent(p));
                NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(p));
                t.assertTrue(meter>0 && SlothState.charge(p)>meter, "cloud jump or sprint drained charge");
                p.setShiftKeyDown(true);
                p.setDeltaMovement(Vec3.ZERO);
                cloud.stepOn(l,pos,cloud.defaultBlockState(),p);
                t.assertTrue(p.getDeltaMovement().y==0, "cannot stand still");
            } finally { SlothState.clear(p); p.discard(); }
        }
        t.succeed();
    }
}
