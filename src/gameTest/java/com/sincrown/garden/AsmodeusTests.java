package com.sincrown.garden;

import com.mojang.authlib.GameProfile;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.data.PathProgress;
import com.sincrown.data.SinData;
import com.sincrown.data.SinWorldData;
import com.sincrown.envy.EnvyCombat;
import com.sincrown.registry.LustItems;
import com.sincrown.sin.SinEngine;
import com.sincrown.sin.SinType;
import com.sincrown.sloth.SlothState;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static com.sincrown.sin.SinType.*;
import static com.sincrown.garden.Asmodeus.Action.*;
import static net.minecraft.world.InteractionHand.*;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class AsmodeusTests {
    private static final String EMPTY = "bastion/mobs/empty";
    private static boolean near(double x, double y) { return Math.abs(x-y) < .001; }

    private static final class Raider extends FakePlayer {
        boolean creative, spectator;
        int hits;
        Raider(ServerLevel level, GameProfile profile) { super(level, profile); }
        @Override public boolean isCreative() { return creative; }
        @Override public boolean isSpectator() { return spectator; }
        @Override public boolean hurt(DamageSource source, float damage) {
            if (source.getEntity() instanceof Asmodeus && damage > 0) hits++;
            return true;
        }
    }

    // Only advance the encounter, never the server clock. Each batch gets a private world ledger.
    private static final class Arena implements AutoCloseable {
        final GameTestHelper t;
        final ServerLevel level;
        final SinWorldData original, world;
        final BlockPos altar;
        final AABB area;
        final Set<Entity> existing;
        final Map<BlockPos, BlockState> blocks = new HashMap<>();
        final List<Raider> party = new ArrayList<>();
        final Raider p;
        Asmodeus boss;

        Arena(GameTestHelper t, int count, int tier) {
            this.t = t;
            level = t.getLevel();
            altar = t.absolutePos(new BlockPos(1,24,1));
            area = new AABB(altar).inflate(32,10,32);
            existing = new HashSet<>(level.getEntitiesOfClass(Entity.class, area));
            original = SinWorldData.get(level.getServer());
            level.getServer().overworld().getDataStorage().set("sincrown_world", new SinWorldData());
            try {
                world = SinWorldData.get(level.getServer());
                world.setTier(tier);
                for (int i=0; i<count; i++) join(new GameProfile(UUID.randomUUID(), "RoseRaid"+i));
                p = party.getFirst();
                boss = GardenMob.BOSS.get().create(level);
                boss.setPos(altar.above().getBottomCenter());
                boss.setNoGravity(true);
                boss.initialize(altar);
                t.assertTrue(level.addFreshEntity(boss), "spawn failed");
            } catch (RuntimeException | Error e) { close(); throw e; }
        }
        Raider join(GameProfile profile) {
            var player = new Raider(level, profile);
            player.setNoGravity(true);
            player.setPos(altar.above().east(8+party.size()).getBottomCenter());
            party.add(player);
            level.addNewPlayer(player);
            return player;
        }
        void block(BlockPos pos, Block block) {
            blocks.putIfAbsent(pos.immutable(), level.getBlockState(pos));
            level.setBlockAndUpdate(pos, block.defaultBlockState());
        }
        void pillar(int x, int z, int radius, Block block) {
            for (var pos : BlockPos.betweenClosed(altar.offset(x-radius,0,z-radius), altar.offset(x+radius,6,z+radius)))
                block(pos, block);
        }
        void tick(int ticks) { for (int i=0; i<ticks; i++) level.tickNonPassenger(boss); }
        void expect(Asmodeus.Action action, int left) {
            t.assertTrue(boss.action()==action && boss.remaining()==left,
                    "expected "+action+"/"+left+", got "+boss.action()+"/"+boss.remaining());
        }
        void place(int i, double x, double z) {
            var player = party.get(i);
            player.setPos(altar.above().getBottomCenter().add(x,0,z));
            player.setDeltaMovement(Vec3.ZERO);
            player.hits = 0;
        }
        float shadow(Raider player, float amount) {
            float before = boss.getHealth();
            boss.invulnerableTime = 0;
            EnvyCombat.shadow(player, boss, amount);
            return before-boss.getHealth();
        }
        void decoys() {
            tick(39); expect(IDLE,1);
            tick(1); expect(DECOYS,120);
        }
        void censers() {
            decoys();
            shadow(p, 5000);
            tick(1);
            t.assertTrue(boss.phase()==2 && near(boss.getHealth(), boss.getMaxHealth()*.65), "P2 floor");
            expect(CENSERS,120);
        }
        void waltz() {
            censers();
            shadow(p,5000);
            tick(1);
            t.assertTrue(boss.phase()==3 && near(boss.getHealth(), boss.getMaxHealth()*.30), "P3 floor");
            expect(WALTZ,60);
        }
        List<GardenLink> links() {
            return level.getEntitiesOfClass(GardenLink.class, area, link -> link.master()==boss);
        }
        void breakLink(GardenLink link, Raider player) {
            link.hurt(player.damageSources().playerAttack(player),1000);
            t.assertTrue(!link.isAlive(), "link survived lethal hit");
        }
        int drops(Item item) {
            return level.getEntitiesOfClass(ItemEntity.class, area, e -> !existing.contains(e) && e.getItem().is(item))
                    .stream().mapToInt(e -> e.getItem().getCount()).sum();
        }
        CompoundTag save() { return boss.saveWithoutId(new CompoundTag()); }
        float contribution(Raider who) { return save().getCompound("contributors").getFloat(who.getUUID().toString()); }
        void learn(SinType type, String nodes) {
            SinEngine.select(p,type);
            SinEngine.karma(p,type,1100,false);
            for (var node : nodes.split(" ")) t.assertTrue(SinEngine.unlock(p,type,node),node);
        }
        @Override public void close() {
            try {
                for (var e : level.getEntitiesOfClass(Entity.class, area, entity -> !existing.contains(entity)))
                    if (e instanceof Asmodeus || e instanceof GardenLink
                            || e instanceof ItemEntity || e instanceof ExperienceOrb) e.discard();
                blocks.forEach(level::setBlockAndUpdate);
                for (var player : party) if (!player.isRemoved()) {
                    SlothState.clear(player);
                    level.removePlayerImmediately(player,Entity.RemovalReason.DISCARDED);
                }
            } finally { level.getServer().overworld().getDataStorage().set("sincrown_world", original); }
        }
    }

    @GameTest(template=EMPTY, batch="asmodeus_altar")
    public static void commitThreeSeals(GameTestHelper t) {
        try (var a = new Arena(t,1,1)) {
            a.boss.discard();
            var pos = a.altar;
            var p = a.p;
            a.place(0,4,0);
            var main = new ItemStack(GardenRealm.SEAL.get(),2);
            var off = new ItemStack(GardenRealm.SEAL.get(),4);
            p.setItemInHand(MAIN_HAND,main);
            p.setItemInHand(OFF_HAND,off);
            t.assertTrue(!GardenRealm.kindle(p,pos,OFF_HAND) && off.getCount()==4, "missing altar");
            a.block(pos,GardenRealm.ALTAR.get());
            t.assertTrue(!GardenRealm.summon(p,pos,OFF_HAND) && off.getCount()==4, "wrong dimension");
            t.assertTrue(!GardenRealm.kindle(p,pos,MAIN_HAND) && main.getCount()==2, "combined hands");
            p.spectator = true;
            t.assertTrue(!GardenRealm.kindle(p,pos,OFF_HAND) && off.getCount()==4, "spectator consumed seals");
            p.spectator = false;
            var difficulty = a.level.getDifficulty();
            try {
                a.level.getServer().setDifficulty(Difficulty.PEACEFUL,true);
                t.assertTrue(!GardenRealm.kindle(p,pos,OFF_HAND) && off.getCount()==4, "peaceful");
            } finally { a.level.getServer().setDifficulty(difficulty,true); }
            a.block(pos.above(2),Blocks.STONE);
            t.assertTrue(!GardenRealm.kindle(p,pos,OFF_HAND) && off.getCount()==4, "blocked spawn consumed seals");
            a.block(pos.above(2),Blocks.AIR);
            Consumer<EntityJoinLevelEvent> veto = event -> {
                if (event.getEntity() instanceof Asmodeus boss && boss.altar().equals(pos)) event.setCanceled(true);
            };
            NeoForge.EVENT_BUS.addListener(veto);
            try {
                t.assertTrue(!GardenRealm.kindle(p,pos,OFF_HAND) && off.getCount()==4, "spawn veto consumed seals");
            } finally { NeoForge.EVENT_BUS.unregister(veto); }
            t.assertTrue(GardenRealm.kindle(p,pos,OFF_HAND) && off.getCount()==1 && main.getCount()==2, "off-hand commit");
            main.grow(1);
            t.assertTrue(!GardenRealm.kindle(p,pos,MAIN_HAND) && main.getCount()==3, "duplicate summon");
            var spawned = a.level.getEntitiesOfClass(Asmodeus.class,a.area,b -> !a.existing.contains(b));
            t.assertTrue(spawned.size()==1, "wrong summon count");
            spawned.getFirst().discard();
            p.creative = true;
            t.assertTrue(GardenRealm.kindle(p,pos,MAIN_HAND) && main.getCount()==3, "creative consumed seals");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="asmodeus_live_tier")
    public static void activeWorldTier(GameTestHelper t) {
        try (var a = new Arena(t,1,1)) {
            a.tick(2);
            a.boss.setHealth(224);
            a.world.setTier(7);
            a.tick(20);
            t.assertTrue(near(a.boss.getMaxHealth(),1320) && near(a.boss.getHealth(),1056)
                    && near(a.boss.getAttributeValue(Attributes.ATTACK_DAMAGE),22.5), "live tier increase");
            a.world.setTier(1);
            a.tick(20);
            t.assertTrue(near(a.boss.getHealth(),224) && near(a.boss.getMaxHealth(),280), "live tier decrease");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="asmodeus_scale")
    public static void fourBySeven(GameTestHelper t) {
        int[] solo = {280,380,510,670,860,1080,1320};
        for (int n=1; n<=4; n++) for (int tier=1; tier<=SinWorldData.MAX_TIER; tier++) try (var a = new Arena(t,n,tier)) {
            double expected = solo[tier-1]*(1+.5*(n-1));
            t.assertTrue(near(a.boss.getMaxHealth(),expected) && near(a.boss.getHealth(),expected)
                    && near(a.boss.getAttributeValue(Attributes.ATTACK_DAMAGE),(14+n)*new double[]{1,1.06,1.13,1.21,1.30,1.40,1.50}[tier-1]),
                    "party/tier "+n+"/"+tier+" hp "+a.boss.getHealth());
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="asmodeus_config")
    public static void scaleBeforeCap(GameTestHelper t) {
        var health = SinCrownConfig.BOSS_HEALTH.get();
        var damage = SinCrownConfig.BOSS_DAMAGE.get();
        var cap = SinCrownConfig.BOSS_CAP.get();
        try {
            SinCrownConfig.BOSS_HEALTH.set(2.0);
            SinCrownConfig.BOSS_DAMAGE.set(.5);
            SinCrownConfig.BOSS_CAP.set(1500);
            try (var a = new Arena(t,4,3)) {
                var b = a.boss;
                t.assertTrue(near(b.getMaxHealth(),1500) && near(b.getHealth(),1500)
                        && near(b.getAttributeValue(Attributes.ATTACK_DAMAGE),10.17), "boss config/cap");
                a.shadow(a.p,150);
                for (var ally : a.party.subList(1,4)) ally.creative = true;
                a.tick(1);
                t.assertTrue(near(b.getMaxHealth(),1020) && near(b.getHealth(),918), "capped party rescale");
            }
        } finally {
            SinCrownConfig.BOSS_HEALTH.set(health);
            SinCrownConfig.BOSS_DAMAGE.set(damage);
            SinCrownConfig.BOSS_CAP.set(cap);
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="asmodeus_lust")
    public static void redirectedDamageRespectsBothFloors(GameTestHelper t) {
        try (var a = new Arena(t, 1, 1)) {
            a.tick(40);
            a.learn(SinType.LUST, "lust_awakening crimson_bond");
            var s = com.sincrown.lust.LustState.of(a.p);
            var edge = s.mark(a.boss);
            t.assertTrue(edge != null, "boss refused charm");
            for (int phase = 1; phase <= 2; phase++) {
                float floor = a.boss.getMaxHealth() * (phase == 1 ? .65f : .30f);
                a.boss.setHealth(floor + 3);
                a.boss.invulnerableTime = 20;
                com.sincrown.lust.LustCombat.redirect(a.p, a.p.damageSources().mobAttack(a.boss), 500, 0);
                t.assertTrue(near(a.boss.getHealth(), floor) && near(edge.drain(1), 3), "phase overflow leaked into Pain");
                a.tick(1);
                t.assertTrue(a.boss.phase() == phase + 1, "skipped a phase");
            }
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="asmodeus_floors")
    public static void shieldsAndFloors(GameTestHelper t) {
        try (var a = new Arena(t,2,1)) {
            var b = a.boss;
            var ally = a.party.getLast();
            a.tick(40);
            b.setAbsorptionAmount(16);
            t.assertTrue(near(a.shadow(ally,8),0) && near(b.getAbsorptionAmount(),8)
                    && near(a.contribution(ally),8), "shield-only contribution");
            for (int phase=1; phase<=2; phase++) {
                float floor = b.getMaxHealth()*(phase==1 ? .65f : .30f);
                b.setAbsorptionAmount(8);
                b.setHealth(floor+15);
                float before = a.contribution(a.p);
                t.assertTrue(near(a.shadow(a.p,5000),15) && near(b.getHealth(),floor)
                        && b.getAbsorptionAmount()==0 && b.phase()==phase, "shield shifted floor "+phase);
                t.assertTrue(near(a.shadow(a.p,5000),0) && near(a.contribution(a.p)-before,23), "overkill credit "+phase);
                a.tick(1);
                t.assertTrue(b.phase()==phase+1 && near(b.getHealth(),floor), "skipped transition "+phase);
                a.expect(phase==1 ? CENSERS : WALTZ,phase==1 ? 120 : 60);
            }
            t.assertTrue(a.links().isEmpty(), "censers survived P3");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="asmodeus_sloth")
    public static void slothOverflowAtEachFloor(GameTestHelper t) {
        for (int phase=1; phase<=2; phase++) try (var a = new Arena(t,1,1)) {
            if (phase==1) a.decoys(); else a.censers();
            var b = a.boss;
            var p = a.p;
            float floor = b.getMaxHealth()*(phase==1 ? .65f : .30f);
            b.setHealth(floor+1);
            a.learn(SLOTH,"sloth_awakening inert_poise heavy_slump crushing_inertia lingering_weight");
            p.setOnGround(true);
            for (int i=0; i<180; i++) {
                p.tickCount++;
                NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(p));
            }
            t.assertTrue(near(SlothState.charge(p),100), "failed to charge");
            b.invulnerableTime = 0;
            b.hurt(p.damageSources().playerAttack(p),100);
            t.assertTrue(near(b.getHealth(),floor) && near(SlothState.charge(p),40),
                    "Sloth overflow lost at phase "+phase+": "+SlothState.charge(p));
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="asmodeus_decoys")
    public static void lastBeatAndThreeSilks(GameTestHelper t) {
        try (var a = new Arena(t,2,1)) {
            a.decoys();
            for (int round=1; round<=4; round++) {
                var links = a.links();
                t.assertTrue(links.size()==2 && links.stream().allMatch(link -> link.decoy()
                        && link.getType()==GardenMob.DECOY.get()), "decoy pair");
                float hp = a.boss.getHealth();
                a.breakLink(links.getFirst(),a.party.getLast());
                a.tick(119); a.expect(DECOYS,1);
                t.assertTrue(a.links().size()==1 && near(a.boss.getHealth(),hp) && a.contribution(a.party.getLast())>0,
                        "single decoy counted as both or lacked credit");
                a.breakLink(links.getLast(),a.p);
                a.expect(STAGGER,80);
                t.assertTrue(a.links().isEmpty() && near(a.shadow(a.p,5),7), "P1 vulnerability");
                t.assertTrue(a.drops(GardenRealm.SILK.get())==Math.min(round,3), "silk round "+round);
                for (var item : List.of(LustItems.MARK.get(),LustItems.CORE.get()))
                    t.assertTrue(a.drops(item)==0 && a.p.getInventory().countItem(item)==0, "premature personal loot");
                a.tick(79); a.expect(STAGGER,1);
                a.tick(1); a.expect(IDLE,40);
                t.assertTrue(near(a.shadow(a.p,1),1), "P1 vulnerability leaked");
                if (round==3) a.boss.readAdditionalSaveData(a.save());
                if (round<4) a.decoys();
            }
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="asmodeus_absorb")
    public static void absorbRemainingDecoy(GameTestHelper t) {
        try (var a = new Arena(t,2,1)) {
            a.decoys();
            var b = a.boss;
            t.assertTrue(near(a.shadow(a.p,80),80), "P1 mitigation");
            float hp = b.getHealth();
            a.breakLink(a.links().getFirst(),a.p);
            a.place(0,3,0); a.place(1,12,0);
            a.tick(119); a.expect(DECOYS,1);
            t.assertTrue(a.links().size()==1 && near(b.getHealth(),hp) && b.getAbsorptionAmount()==0
                    && a.p.getDeltaMovement().horizontalDistanceSqr()==0, "early absorb");
            a.tick(1); a.expect(IDLE,40);
            t.assertTrue(a.links().isEmpty() && near(b.getHealth()-hp,b.getMaxHealth()*.08)
                    && near(b.getAbsorptionAmount(),18) && a.p.getDeltaMovement().x>0
                    && a.party.getLast().getDeltaMovement().horizontalDistanceSqr()==0
                    && a.drops(GardenRealm.SILK.get())==0, "timeout leech, push or silk");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="asmodeus_censers")
    public static void twoWaysToInterrupt(GameTestHelper t) {
        for (boolean censers : List.of(true,false)) try (var a = new Arena(t,2,1)) {
            a.censers();
            var b = a.boss;
            var ally = a.party.getLast();
            for (var p : a.party) p.setHealth(8);
            var links = a.links();
            t.assertTrue(links.size()==3 && links.stream().allMatch(l -> !l.decoy() && l.getType()==GardenMob.CENSER.get()), "censer set");
            a.breakLink(links.getFirst(),ally);
            t.assertTrue(a.links().size()==2 && a.contribution(ally)>0 && b.action()==CENSERS, "censer damage credited to boss");
            if (censers) {
                a.tick(119); a.expect(CENSERS,1);
                for (var link : a.links()) a.breakLink(link,a.p);
            } else {
                // 420 * .12 = 50.4. Raw 62 is above that, but only 49.6 lands, including 16 shield.
                b.setAbsorptionAmount(16);
                t.assertTrue(near(a.shadow(a.p,62),33.6) && b.getAbsorptionAmount()==0 && b.action()==CENSERS,
                        "raw damage or censer counted toward 12%");
                t.assertTrue(near(b.interruptProgress(),49.6/50.4), "wrong 12% progress");
                a.shadow(ally,1);
            }
            a.expect(STAGGER,100);
            t.assertTrue(a.links().isEmpty() && near(a.shadow(a.p,4),6), "P2 vulnerability");
            for (var player : a.party)
                t.assertTrue(near(player.getHealth(),14) && near(player.getAbsorptionAmount(),6), "missing party heal or ward");
            a.tick(99); a.expect(STAGGER,1);
            a.tick(1);
            t.assertTrue(b.action()!=STAGGER && near(a.shadow(a.p,5),4), "P2 recovery");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="asmodeus_progress")
    public static void rescalePartialInterrupt(GameTestHelper t) {
        try (var a = new Arena(t,2,1)) {
            a.censers();
            var b = a.boss;
            a.shadow(a.p,31.5f); // 25.2 of 420 = half the required damage.
            t.assertTrue(near(b.interruptProgress(),.5), "unexpected starting progress");
            a.party.getLast().spectator = true;
            a.tick(1);
            t.assertTrue(near(b.getMaxHealth(),280) && near(b.interruptProgress(),.5), "join/leave changed damage fraction");
            a.shadow(a.p,20);
            a.expect(CENSERS,119);
            a.shadow(a.p,1.1f);
            a.expect(STAGGER,100);
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="asmodeus_pillars")
    public static void curtainUsesOnlyRosePillars(GameTestHelper t) {
        try (var a = new Arena(t,2,1)) {
            a.censers();
            var b = a.boss;
            var ally = a.party.getLast();
            a.place(0,12,12);
            t.assertTrue(!b.sheltered(a.p), "invisible pillar");
            a.pillar(8,8,1,Blocks.STONE);
            t.assertTrue(!b.sheltered(a.p), "ordinary wall");
            a.pillar(8,8,1,Blocks.AIR);
            a.pillar(8,8,0,GardenRealm.PILLAR.get());
            t.assertTrue(!b.sheltered(a.p), "single thin post");
            a.pillar(8,8,0,Blocks.AIR);
            a.pillar(4,4,1,GardenRealm.PILLAR.get());
            t.assertTrue(!b.sheltered(a.p), "off-site pillar");
            a.pillar(4,4,1,Blocks.AIR);
            for (int x : new int[]{-1,1}) for (int z : new int[]{-1,1}) {
                a.pillar(8*x,8*z,1,GardenRealm.PILLAR.get());
                a.place(0,12*x,12*z);
                t.assertTrue(b.sheltered(a.p), "missing quadrant "+x+"/"+z);
                a.place(0,5*x,5*z);
                t.assertTrue(!b.sheltered(a.p), "standing in front");
            }
            a.place(0,12,12); a.place(1,20,3);
            a.shadow(ally,10);
            t.assertTrue(b.interruptProgress()>0, "missing partial progress");
            a.tick(119); a.expect(CENSERS,1);
            t.assertTrue(b.sheltered(a.p) && !b.sheltered(ally) && a.p.hits==0 && ally.hits==0, "early curtain or false cover");
            a.tick(1); a.expect(CURTAIN,30);
            t.assertTrue(a.links().isEmpty() && a.p.hits==0 && ally.hits==1, "curtain failed to resolve on beat 120");
            a.place(0,12,3);
            a.tick(29); a.expect(CURTAIN,1);
            a.tick(1); a.expect(IDLE,40);
            t.assertTrue(a.p.hits==0 && ally.hits==1, "curtain hit again in recovery");
            a.tick(40); a.expect(CENSERS,120);
            t.assertTrue(a.links().size()==3 && near(b.interruptProgress(),0), "new cast did not reset");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="asmodeus_template")
    public static void actualTheaterCover(GameTestHelper t) {
        try (var a = new Arena(t,1,1)) {
            a.censers();
            var template = a.level.getStructureManager().get(com.sincrown.SinCrown.id("crimson_theater")).orElseThrow();
            var settings = new StructurePlaceSettings();
            var origin = a.altar.offset(-21,-5,-21);
            var altar = template.filterBlocks(origin,settings,GardenRealm.ALTAR.get()).getFirst().pos();
            t.assertTrue(altar.equals(a.altar), "template altar moved");
            for (var cell : template.filterBlocks(origin,settings,GardenRealm.PILLAR.get()))
                if (cell.pos().getY()<=altar.getY()+8) a.block(cell.pos(),cell.state().getBlock());
            for (int x : new int[]{-1,1}) for (int z : new int[]{-1,1}) {
                a.p.setPos(altar.getBottomCenter().add(x*11,0,z*11));
                t.assertTrue(a.boss.sheltered(a.p), "template cover failed");
                a.p.setPos(altar.getBottomCenter().add(x*11,0,z*4));
                t.assertTrue(!a.boss.sheltered(a.p), "open aisle counted as cover");
            }
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="asmodeus_waltz")
    public static void threeLockedThrusts(GameTestHelper t) {
        try (var a = new Arena(t,3,1)) {
            a.waltz();
            var b = a.boss;
            t.assertTrue(near(a.shadow(a.p,10),6.5), "P3 guard");
            for (int beat=0; beat<3; beat++) {
                a.expect(WALTZ,60-beat*20);
                var from = b.dashStart();
                var to = b.dashEnd();
                var direction = to.subtract(from).normalize();
                var side = new Vec3(-direction.z,0,direction.x);
                t.assertTrue(from.distanceToSqr(b.position())<.001 && near(from.distanceTo(to),8), "thrust length "+beat);
                var middle = from.add(direction.scale(4));
                for (int i=0; i<3; i++) {
                    var player = a.party.get(i);
                    player.setPos(middle.add(side.scale(i==0 ? 0 : i==1 ? 1.59 : 1.61)));
                    player.hits = 0;
                }
                a.tick(15);
                t.assertTrue(a.party.stream().allMatch(p -> p.hits==0) && from.distanceToSqr(b.position())<.001
                        && to.distanceToSqr(b.dashEnd())<.001, "early hit or target tracking "+beat);
                a.tick(3);
                t.assertTrue(a.p.hits==1 && b.position().distanceToSqr(from)>0, "no advancing strike "+beat);
                b.readAdditionalSaveData(a.save());
                a.tick(2);
                t.assertTrue(a.p.hits==1 && a.party.get(1).hits==1 && a.party.getLast().hits==0
                        && b.position().distanceToSqr(to)<.001, "double hit after reload or wrong width "+beat);
            }
            a.expect(BOW,50);
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="asmodeus_wall")
    public static void wallDuringWindup(GameTestHelper t) {
        try (var a = new Arena(t,1,1)) {
            a.waltz();
            var b = a.boss;
            var start = b.position();
            t.assertTrue(b.dashEnd().distanceToSqr(start.add(8,0,0))<.001, "wrong initial lock");
            a.tick(15);
            for (int y=1; y<=4; y++) a.block(a.altar.offset(4,y,0),Blocks.STONE);
            a.tick(5); a.expect(WALTZ,40);
            double travel = b.getX()-start.x;
            t.assertTrue(travel>0 && travel<=2.201 && a.p.hits==0, "thrust through new wall: "+travel);
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="asmodeus_gold")
    public static void stationaryGoldLineAndSingleImpact(GameTestHelper t) {
        for (boolean hit : List.of(true,false)) try (var a = new Arena(t,2,1)) {
            a.waltz();
            a.tick(60); a.expect(BOW,50);
            var b = a.boss;
            var center = b.position();
            var ally = a.party.getLast();
            a.p.hits = ally.hits = 0;
            a.p.setPos(center.add(hit ? 5.5 : 5.51,2,0));
            ally.setPos(center.add(0,0,-5.51));
            t.assertTrue(near(a.shadow(a.p,5),8), "bow vulnerability");
            a.tick(49); a.expect(BOW,1);
            a.tick(1); a.expect(STRANGLE,30);
            t.assertTrue(near(a.shadow(a.p,10),6.5), "bow vulnerability leaked");
            float hp = b.getHealth(), shield = b.getAbsorptionAmount();
            a.tick(29); a.expect(STRANGLE,1);
            t.assertTrue(a.p.hits==0 && ally.hits==0 && center.distanceToSqr(b.position())<.001
                    && near(b.getHealth(),hp) && near(b.getAbsorptionAmount(),shield), "impact before beat 80 or drifting center");
            b.readAdditionalSaveData(a.save());
            a.tick(1); a.expect(IDLE,40);
            t.assertTrue(a.p.hits==(hit ? 1 : 0) && ally.hits==0 && near(b.getHealth()-hp,hit ? b.getMaxHealth()*.05 : 0)
                    && near(b.getAbsorptionAmount()-shield,hit ? 16 : 0), "horizontal 5.5 boundary or leech: "+hit);
            a.tick(40); a.expect(WALTZ,60);
            t.assertTrue(a.p.hits==(hit ? 1 : 0) && ally.hits==0, "repeated strangle");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="asmodeus_pause")
    public static void partyAndPause(GameTestHelper t) {
        try (var a = new Arena(t,2,1)) {
            var ally = a.party.getLast();
            a.tick(38);
            a.shadow(a.p,42);
            ally.creative = true;
            a.tick(1);
            t.assertTrue(near(a.boss.getMaxHealth(),280) && near(a.boss.getHealth(),252), "party fraction");
            a.tick(1); a.expect(DECOYS,120);
            a.p.spectator = true;
            float hp = a.boss.getHealth();
            a.tick(130);
            a.expect(DECOYS,120);
            t.assertTrue(a.boss.paused() && a.links().size()==2 && near(hp,a.boss.getHealth()) && a.save().getInt("remaining")==120,
                    "deserted cast advanced or healed");
            a.p.spectator = false;
            a.tick(1); a.expect(DECOYS,119);
            t.assertTrue(!a.boss.paused() && a.links().size()==2, "resume respawned decoys");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="asmodeus_nbt")
    public static void resumePartialCast(GameTestHelper t) {
        for (boolean decoys : List.of(true,false)) try (var a = new Arena(t,1,1)) {
            if (decoys) a.decoys(); else a.censers();
            a.tick(52);
            a.breakLink(a.links().getFirst(),a.p);
            a.shadow(a.p,10);
            var survivors = a.links();
            var tag = a.save();
            var ids = tag.getList("links",Tag.TAG_INT_ARRAY).stream().map(NbtUtils::loadUUID).toList();
            t.assertTrue(ids.size()==(decoys ? 1 : 2) && survivors.size()==ids.size()
                    && survivors.stream().allMatch(l -> ids.contains(l.getUUID())), "wrong persisted links");
            // Restore with the same UUID but new network IDs, loading the links first.
            var records = survivors.stream().map(l -> l.saveWithoutId(new CompoundTag())).toList();
            var previousId = a.boss.getId();
            a.boss.discard();
            for (var record : records) {
                var link = (decoys ? GardenMob.DECOY : GardenMob.CENSER).get().create(a.level);
                link.load(record);
                t.assertTrue(a.level.addFreshEntity(link), "link reload");
                a.level.tickNonPassenger(link);
                t.assertTrue(link.isAlive(), "no grace for link loading before its owner");
            }
            a.boss = GardenMob.BOSS.get().create(a.level);
            a.boss.load(tag);
            t.assertTrue(a.level.addFreshEntity(a.boss) && a.boss.getId()!=previousId, "boss reload");
            a.expect(decoys ? DECOYS : CENSERS,68);
            t.assertTrue(a.boss.phase()==(decoys ? 1 : 2) && a.boss.altar().equals(a.altar)
                    && tag.getCompound("contributors").equals(a.save().getCompound("contributors")) && a.contribution(a.p)>0,
                    "lost cast or contribution on fresh entity");
            for (var id : ids) {
                var entity = a.level.getEntity(id);
                t.assertTrue(entity instanceof GardenLink, "missing reloaded link "+id);
                a.level.tickNonPassenger(entity);
            }
            a.tick(67); a.expect(decoys ? DECOYS : CENSERS,1);
            var restored = a.links();
            t.assertTrue(restored.size()==ids.size() && restored.stream().allMatch(l -> ids.contains(l.getUUID())
                    && l.ownerId()==a.boss.getId()), "orphaned or replaced links");
            if (decoys) {
                a.tick(1);
                t.assertTrue(a.boss.action()!=DECOYS && a.links().isEmpty(), "reload extended decoys");
            } else {
                // 8 before saving plus 26 after loading crosses 12% of the solo HP pool.
                a.shadow(a.p,32.5f);
                a.expect(STAGGER,100);
            }
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="asmodeus_orphans")
    public static void rejectForgedOrOrphanedLink(GameTestHelper t) {
        try (var a = new Arena(t,1,1)) {
            a.decoys();
            var decoy = a.links().getFirst();
            var copy = GardenMob.DECOY.get().create(a.level);
            copy.setPos(a.altar.east(3).getCenter());
            copy.readAdditionalSaveData(decoy.saveWithoutId(new CompoundTag()));
            t.assertTrue(a.level.addFreshEntity(copy) && copy.master()==null, "forged link accepted");
            for (int i=0; i<40; i++) a.level.tickNonPassenger(copy);
            t.assertTrue(copy.isRemoved() && a.links().size()==2 && a.boss.action()==DECOYS, "orphan counted as broken");
            var bound = a.links();
            a.boss.discard();
            t.assertTrue(bound.stream().allMatch(Entity::isRemoved), "discard left active decoys behind");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="asmodeus_invalid")
    public static void rejectInvalidCredit(GameTestHelper t) {
        try (var a = new Arena(t,2,1)) {
            var other = a.party.getLast();
            a.decoys();
            var decoy = a.links().getFirst();
            var b = a.boss;
            other.setPos(a.altar.getCenter().add(48,0,0));
            t.assertTrue(b.eligible(other), "excluded 48-block boundary");
            for (int i=0; i<4; i++) {
                a.place(1,i==0 ? 48.01 : 8,0);
                other.creative = i==1;
                other.spectator = i==2;
                other.setHealth(i==3 ? 0 : 20);
                t.assertTrue(!b.eligible(other), "eligible invalid player "+i);
                var hit = other.damageSources().playerAttack(other);
                b.invulnerableTime = 0;
                b.hurt(hit,4);
                decoy.hurt(hit,4);
                t.assertTrue(decoy.getHealth()==decoy.getMaxHealth() && a.contribution(other)==0, "invalid contribution "+i);
            }
            other.setHealth(20);
            b.setInvulnerable(true);
            a.shadow(other,8);
            b.setInvulnerable(false);
            decoy.setInvulnerable(true);
            EnvyCombat.shadow(other,decoy,8);
            decoy.setInvulnerable(false);
            t.assertTrue(a.contribution(other)==0 && a.links().size()==2, "immune hit counted");
            a.shadow(a.p,5000);
            a.shadow(other,5000);
            t.assertTrue(a.contribution(other)==0, "zero-loss floor hit counted");
            a.tick(1); a.shadow(a.p,5000); a.tick(1); a.shadow(a.p,5000);
            AsmodeusRewards.claim(other);
            t.assertTrue(!b.isAlive() && other.getInventory().isEmpty() && !other.getData(SinData.PLAYER).hasTheater()
                    && a.world.claimLust(other.getUUID())==0, "invalid player got loot");
        }
        t.succeed();
    }

    private static void oneReward(GameTestHelper t, Raider player) {
        AsmodeusRewards.claim(player);
        AsmodeusRewards.claim(player);
        var data = player.getData(SinData.PLAYER);
        var encoded = SinData.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE,data).getOrThrow();
        var saved = SinData.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE,encoded).getOrThrow();
        t.assertTrue(saved.hasTheater() && saved.rank(LUST)==4 && saved.paths().get(LUST).points()==PathProgress.NEW.points()
                && player.getInventory().countItem(LustItems.MARK.get())==1
                && player.getInventory().countItem(LustItems.CORE.get())==1 && data.hasTheater() && data.rank(LUST)==4
                && data.paths().get(LUST).reset().hasGift(PathProgress.THEATER), "loot/gift "+player.getName());
    }

    @GameTest(template=EMPTY, batch="asmodeus_sixth")
    public static void sixthRealmAtTierCap(GameTestHelper t) {
        try (var a = new Arena(t,1,6)) {
            for (var realm : List.of(ENVY, GREED, WRATH, GLUTTONY, SLOTH))
                t.assertTrue(a.world.complete(realm), "failed to seed earlier realm");
            t.assertTrue(a.world.tier()==6 && a.world.prideStage()==2, "incorrect five-realm state");
            a.waltz();
            a.shadow(a.p,5000);
            oneReward(t,a.p);
            var access = a.level.registryAccess();
            var restored = SinWorldData.load(a.world.save(new CompoundTag(),access),access);
            t.assertTrue(restored.tier()==7 && restored.cleared().size()==6 && restored.prideStage()==3
                    && restored.markSlots(PRIDE)==6 && near(restored.markMultiplier(PRIDE),1.3)
                    && !restored.complete(LUST) && restored.claimLust(a.p.getUUID())==0,
                    "sixth world clear lost at cap or counted twice");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="asmodeus_loot")
    public static void independentLootAndReentry(GameTestHelper t) {
        try (var a = new Arena(t,4,1)) {
            var fallen = a.party.get(1);
            var gone = a.party.get(2);
            var watcher = a.party.getLast();
            a.decoys();
            var decoy = a.links().getFirst();
            decoy.setAbsorptionAmount(8);
            EnvyCombat.shadow(gone,decoy,4);
            t.assertTrue(near(decoy.getAbsorptionAmount(),4) && near(decoy.getHealth(),decoy.getMaxHealth())
                    && near(a.contribution(gone),4), "shield-only decoy hit");
            a.shadow(a.p,5000); a.tick(1); a.expect(CENSERS,120);
            var censer = a.links().getFirst();
            censer.hurt(fallen.damageSources().playerAttack(fallen),4);
            t.assertTrue(a.contribution(fallen)>0, "partial censer damage ignored");
            a.level.removePlayerImmediately(gone,Entity.RemovalReason.DISCARDED);
            fallen.setHealth(0);
            a.boss.readAdditionalSaveData(a.save());
            a.shadow(a.p,5000); a.tick(1); a.shadow(a.p,5000);
            t.assertTrue(!a.boss.isAlive() && a.world.cleared().contains(LUST) && a.world.tier()==2
                    && !SinEngine.completeDimension(a.level.getServer(),LUST) && a.world.tier()==2, "world first clear");
            AsmodeusRewards.claim(fallen);
            AsmodeusRewards.claim(gone);
            AsmodeusRewards.claim(watcher);
            t.assertTrue(fallen.getInventory().isEmpty() && gone.getInventory().isEmpty() && watcher.getInventory().isEmpty()
                    && a.world.claimLust(watcher.getUUID())==0, "premature claim or bystander");
            var access = a.level.registryAccess();
            var restored = SinWorldData.load(a.world.save(new CompoundTag(),access),access);
            t.assertTrue(restored.claimLust(gone.getUUID())==1 && restored.claimLust(gone.getUUID())==0
                    && restored.claimLust(fallen.getUUID())==1, "offline/dead NBT");
            fallen.setHealth(20);
            var returned = a.join(gone.getGameProfile());
            for (var player : List.of(a.p,fallen,returned)) oneReward(t,player);
            t.assertTrue(a.world.tier()==2, "claim advanced tier");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="asmodeus_repeat")
    public static void repeatVictoryAndOverflow(GameTestHelper t) {
        try (var a = new Arena(t,2,1)) {
            a.waltz();
            a.shadow(a.p,5000);
            oneReward(t,a.p);
            t.assertTrue(a.world.tier()==2, "first victory");
            var player = a.p;
            for (int i=0; i<player.getInventory().items.size(); i++)
                if (player.getInventory().getItem(i).isEmpty()) player.getInventory().setItem(i,new ItemStack(Blocks.STONE,64));
            var boss = GardenMob.BOSS.get().create(a.level);
            boss.setPos(a.altar.above().getBottomCenter());
            boss.initialize(a.altar);
            t.assertTrue(a.level.addFreshEntity(boss), "second spawn");
            for (int stage=1; stage<=3; stage++) {
                t.assertTrue(boss.phase()==stage, "repeat phase");
                boss.invulnerableTime = 0;
                EnvyCombat.shadow(player,boss,5000);
                if (stage<3) a.level.tickNonPassenger(boss);
            }
            AsmodeusRewards.claim(player);
            t.assertTrue(!boss.isAlive() && a.world.tier()==2 && a.world.cleared().size()==1, "repeat advanced tier");
            t.assertTrue(player.getInventory().countItem(LustItems.CORE.get())==2, "second stackable core");
            var drops = a.level.getEntitiesOfClass(ItemEntity.class,a.area,e -> e.getItem().is(LustItems.MARK.get()));
            t.assertTrue(drops.size()==1 && player.getUUID().equals(drops.getFirst().getTarget()), "unowned mark overflow");
            var drop = drops.getFirst();
            drop.setNoPickUpDelay();
            drop.playerTouch(a.party.getLast());
            t.assertTrue(drop.isAlive() && a.party.getLast().getInventory().isEmpty(), "bystander picked up private mark");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="asmodeus_credit")
    public static void shieldFinisherAndLedger(GameTestHelper t) {
        try (var a = new Arena(t,3,1)) {
            var shield = a.party.get(1);
            var finisher = a.party.getLast();
            a.waltz();
            a.boss.setAbsorptionAmount(16);
            t.assertTrue(near(a.shadow(shield,10),0) && near(a.contribution(shield),6.5), "pure guard damage");
            a.shadow(finisher,5000);
            for (var p : a.party) {
                t.assertTrue(p.getInventory().countItem(LustItems.CORE.get())==1, "not awarded on death");
                oneReward(t,p);
            }
            a.world.reserveLust(finisher.getUUID());
            a.world.reserveLust(finisher.getUUID());
            var access = a.level.registryAccess();
            var restored = SinWorldData.load(a.world.save(new CompoundTag(),access),access);
            t.assertTrue(restored.claimLust(finisher.getUUID())==2 && restored.claimLust(finisher.getUUID())==0,
                    "stacked rewards lost or duplicated");
        }
        t.succeed();
    }
}
