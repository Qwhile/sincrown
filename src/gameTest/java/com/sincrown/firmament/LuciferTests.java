package com.sincrown.firmament;

import com.mojang.authlib.GameProfile;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.data.PathProgress;
import com.sincrown.data.SinData;
import com.sincrown.data.SinWorldData;
import com.sincrown.envy.EnvyCombat;
import com.sincrown.pride.PrideItems;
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
import static com.sincrown.firmament.Lucifer.Action.*;
import static net.minecraft.world.InteractionHand.*;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class LuciferTests {
    private static final String EMPTY = "bastion/mobs/empty";
    private static boolean near(double x, double y) { return Math.abs(x-y) < .001; }

    public static void offerAtCourt(GameTestHelper t, FakePlayer p, BlockPos court) {
        var store = p.server.overworld().getDataStorage();
        var original = SinWorldData.get(p.server);
        var start = p.position();
        var hand = p.getMainHandItem();
        var seals = new ItemStack(FirmamentRealm.SEAL.get(),3);
        try {
            store.set("sincrown_world",new SinWorldData());
            var world = SinWorldData.get(p.server);
            p.setItemInHand(MAIN_HAND,seals);
            p.setPos(court.east(3).getBottomCenter());
            t.assertTrue(!FirmamentRealm.summon(p,court,MAIN_HAND) && seals.getCount()==3,"early sacrifice");
            for (var sin : SinType.values()) if (sin!=PRIDE) {
                world.complete(sin);
                world.recordWinner(sin, p.getUUID());
            }
            p.setPos(court.east(10).getBottomCenter());
            t.assertTrue(!FirmamentRealm.summon(p,court,MAIN_HAND) && seals.getCount()==3,"remote sacrifice");
            p.setPos(court.east(3).getBottomCenter());
            // The detached sky has no player tickets, so its spatial index is not ticking.
            // Pin the encounter tier because the detached player is absent from fighters().
            world.setTier(world.tier(p));
            var kings = new ArrayList<Lucifer>();
            Consumer<EntityJoinLevelEvent> listener = e -> {
                if (e.getLevel()==p.level() && e.getEntity() instanceof Lucifer king) kings.add(king);
            };
            NeoForge.EVENT_BUS.addListener(listener);
            try {
                t.assertTrue(FirmamentRealm.summon(p,court,MAIN_HAND) && seals.isEmpty(),"real court sacrifice");
            } finally { NeoForge.EVENT_BUS.unregister(listener); }
            t.assertTrue(kings.size()==1 && kings.getFirst().isAddedToLevel() && kings.getFirst().altar().equals(court)
                    && near(kings.getFirst().getMaxHealth(),1620),"court spawn");
            kings.getFirst().discard();
        } finally {
            store.set("sincrown_world",original);
            p.setPos(start);
            p.setItemInHand(MAIN_HAND,hand);
        }
    }

    private static final class Raider extends FakePlayer {
        boolean creative, spectator;
        int hits;
        void charge() { attackStrengthTicker = 25; }
        @Override public boolean isInvulnerableTo(DamageSource source) { return false; }
        float receive(float amount) {
            var source = damageSources().generic();
            var hit = new net.neoforged.neoforge.common.damagesource.DamageContainer(source,amount);
            float health = getHealth();
            damageContainers.push(hit);
            try {
                if (!net.neoforged.neoforge.common.CommonHooks.onEntityIncomingDamage(this,hit)) actuallyHurt(source,hit.getNewDamage());
                return health-getHealth();
            } finally { damageContainers.pop(); }
        }
        void mark(Item item) {
            top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(this).orElseThrow()
                    .getStacksHandler(com.sincrown.data.SinSlots.MARK).orElseThrow().getStacks().setStackInSlot(0,new ItemStack(item));
        }
        Raider(ServerLevel level, GameProfile profile) { super(level, profile); }
        @Override public boolean isCreative() { return creative; }
        @Override public boolean isSpectator() { return spectator; }
        @Override public boolean hurt(DamageSource source, float damage) {
            if (source.getEntity() instanceof Lucifer && damage > 0) hits++;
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
        Lucifer boss;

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
                for (int i=0; i<count; i++) join(new GameProfile(UUID.randomUUID(), "KingRaid"+i));
                p = party.getFirst();
                boss = FirmamentMob.BOSS.get().create(level);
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
        void expect(Lucifer.Action action, int left) {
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
        void mirrors() {
            tick(39); expect(IDLE,1);
            tick(1); expect(MIRRORS,120);
        }
        void cores() {
            mirrors();
            shadow(p, 5000);
            tick(1);
            t.assertTrue(boss.phase()==2 && near(boss.getHealth(), boss.getMaxHealth()*.65), "P2 floor");
            expect(CORES,120);
        }
        void sweep() {
            cores();
            shadow(p,5000);
            tick(1);
            t.assertTrue(boss.phase()==3 && near(boss.getHealth(), boss.getMaxHealth()*.30), "P3 floor");
            expect(SWEEP,60);
        }
        List<LuciferLink> links() {
            return level.getEntitiesOfClass(LuciferLink.class, area, link -> link.master()==boss);
        }
        void breakLink(LuciferLink link, Raider player) {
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
                    if (e instanceof Lucifer || e instanceof LuciferLink
                            || e instanceof ItemEntity || e instanceof ExperienceOrb) e.discard();
                blocks.forEach(level::setBlockAndUpdate);
                for (var player : party) if (!player.isRemoved()) {
                    SlothState.clear(player);
                    level.removePlayerImmediately(player,Entity.RemovalReason.DISCARDED);
                }
            } finally { level.getServer().overworld().getDataStorage().set("sincrown_world", original); }
        }
    }

    @GameTest(template=EMPTY, batch="lucifer_altar")
    public static void commitThreeSeals(GameTestHelper t) {
        try (var a = new Arena(t,1,1)) {
            a.boss.discard();
            var pos = a.altar;
            var p = a.p;
            a.place(0,4,0);
            var main = new ItemStack(FirmamentRealm.SEAL.get(),2);
            var off = new ItemStack(FirmamentRealm.SEAL.get(),4);
            p.setItemInHand(MAIN_HAND,main);
            p.setItemInHand(OFF_HAND,off);
            t.assertTrue(!FirmamentRealm.kindle(p,pos,OFF_HAND) && off.getCount()==4, "missing altar");
            a.block(pos,FirmamentRealm.ALTAR.get());
            t.assertTrue(!FirmamentRealm.summon(p,pos,OFF_HAND) && off.getCount()==4, "wrong dimension");
            t.assertTrue(!FirmamentRealm.kindle(p,pos,MAIN_HAND) && main.getCount()==2, "combined hands");
            p.spectator = true;
            t.assertTrue(!FirmamentRealm.kindle(p,pos,OFF_HAND) && off.getCount()==4, "spectator consumed seals");
            p.spectator = false;
            var difficulty = a.level.getDifficulty();
            try {
                a.level.getServer().setDifficulty(Difficulty.PEACEFUL,true);
                t.assertTrue(!FirmamentRealm.kindle(p,pos,OFF_HAND) && off.getCount()==4, "peaceful");
            } finally { a.level.getServer().setDifficulty(difficulty,true); }
            a.block(pos.above(2),Blocks.STONE);
            t.assertTrue(!FirmamentRealm.kindle(p,pos,OFF_HAND) && off.getCount()==4, "blocked spawn consumed seals");
            a.block(pos.above(2),Blocks.AIR);
            Consumer<EntityJoinLevelEvent> veto = event -> {
                if (event.getEntity() instanceof Lucifer boss && boss.altar().equals(pos)) event.setCanceled(true);
            };
            NeoForge.EVENT_BUS.addListener(veto);
            try {
                t.assertTrue(!FirmamentRealm.kindle(p,pos,OFF_HAND) && off.getCount()==4, "spawn veto consumed seals");
            } finally { NeoForge.EVENT_BUS.unregister(veto); }
            t.assertTrue(FirmamentRealm.kindle(p,pos,OFF_HAND) && off.getCount()==1 && main.getCount()==2, "off-hand commit");
            main.grow(1);
            t.assertTrue(!FirmamentRealm.kindle(p,pos,MAIN_HAND) && main.getCount()==3, "duplicate summon");
            var spawned = a.level.getEntitiesOfClass(Lucifer.class,a.area,b -> !a.existing.contains(b));
            t.assertTrue(spawned.size()==1, "wrong summon count");
            spawned.getFirst().discard();
            p.creative = true;
            t.assertTrue(FirmamentRealm.kindle(p,pos,MAIN_HAND) && main.getCount()==3, "creative consumed seals");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lucifer_scale")
    public static void fourBySeven(GameTestHelper t) {
        int[] solo = {340,460,620,820,1050,1320,1620};
        for (int n=1; n<=4; n++) for (int tier=1; tier<=SinWorldData.MAX_TIER; tier++) try (var a = new Arena(t,n,tier)) {
            double expected = solo[tier-1]*(1+.5*(n-1));
            t.assertTrue(near(a.boss.getMaxHealth(),expected) && near(a.boss.getHealth(),expected)
                    && near(a.boss.getAttributeValue(Attributes.ATTACK_DAMAGE),(14+n)*new double[]{1,1.06,1.13,1.21,1.30,1.40,1.50}[tier-1]),
                    "party/tier "+n+"/"+tier+" hp "+a.boss.getHealth());
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lucifer_config")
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
                t.assertTrue(near(b.getMaxHealth(),1240) && near(b.getHealth(),1116), "capped party rescale");
            }
        } finally {
            SinCrownConfig.BOSS_HEALTH.set(health);
            SinCrownConfig.BOSS_DAMAGE.set(damage);
            SinCrownConfig.BOSS_CAP.set(cap);
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lucifer_floors")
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
                a.expect(phase==1 ? CORES : SWEEP,phase==1 ? 120 : 60);
            }
            t.assertTrue(a.links().isEmpty(), "cores survived P3");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lucifer_sloth")
    public static void slothOverflowAtEachFloor(GameTestHelper t) {
        for (int phase=1; phase<=2; phase++) try (var a = new Arena(t,1,1)) {
            if (phase==1) a.mirrors(); else a.cores();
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

    @GameTest(template=EMPTY, batch="lucifer_mirrors")
    public static void lastBeatAndThreeFlakes(GameTestHelper t) {
        try (var a = new Arena(t,2,1)) {
            a.mirrors();
            for (int round=1; round<=4; round++) {
                var links = a.links();
                t.assertTrue(links.size()==2 && links.stream().allMatch(link -> link.mirror()
                        && link.getType()==FirmamentMob.MIRROR.get()), "mirror pair");
                float hp = a.boss.getHealth();
                a.breakLink(links.getFirst(),a.party.getLast());
                a.tick(119); a.expect(MIRRORS,1);
                t.assertTrue(a.links().size()==1 && near(a.boss.getHealth(),hp) && a.contribution(a.party.getLast())>0,
                        "single mirror counted as both or lacked credit");
                a.breakLink(links.getLast(),a.p);
                a.expect(STAGGER,80);
                t.assertTrue(a.links().isEmpty() && near(a.shadow(a.p,5),7), "P1 vulnerability");
                t.assertTrue(a.drops(FirmamentRealm.FLAKE.get())==Math.min(round,3), "flake round "+round);
                for (var item : List.of(PrideItems.MARK.get(),PrideItems.CORE.get()))
                    t.assertTrue(a.drops(item)==0 && a.p.getInventory().countItem(item)==0, "premature personal loot");
                a.tick(79); a.expect(STAGGER,1);
                a.tick(1); a.expect(IDLE,40);
                t.assertTrue(near(a.shadow(a.p,1),1), "P1 vulnerability leaked");
                if (round==3) a.boss.readAdditionalSaveData(a.save());
                if (round<4) a.mirrors();
            }
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lucifer_absorb")
    public static void absorbRemainingDecoy(GameTestHelper t) {
        try (var a = new Arena(t,2,1)) {
            a.mirrors();
            var b = a.boss;
            t.assertTrue(near(a.shadow(a.p,80),80), "P1 mitigation");
            float hp = b.getHealth();
            a.breakLink(a.links().getFirst(),a.p);
            a.place(0,3,0); a.place(1,12,0);
            a.tick(119); a.expect(MIRRORS,1);
            t.assertTrue(a.links().size()==1 && near(b.getHealth(),hp) && b.getAbsorptionAmount()==0
                    && a.p.getDeltaMovement().horizontalDistanceSqr()==0, "early absorb");
            a.tick(1); a.expect(IDLE,40);
            t.assertTrue(a.links().isEmpty() && near(b.getHealth()-hp,b.getMaxHealth()*.08)
                    && near(b.getAbsorptionAmount(),20) && a.p.getDeltaMovement().x>0
                    && a.party.getLast().getDeltaMovement().horizontalDistanceSqr()>0 && a.party.getLast().hits==1
                    && a.drops(FirmamentRealm.FLAKE.get())==0, "timeout leech, push or flake");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lucifer_cores")
    public static void twoWaysToInterrupt(GameTestHelper t) {
        for (boolean cores : List.of(true,false)) try (var a = new Arena(t,2,1)) {
            a.cores();
            var b = a.boss;
            var ally = a.party.getLast();
            for (var p : a.party) p.setHealth(8);
            var links = a.links();
            t.assertTrue(links.size()==3 && links.stream().allMatch(l -> !l.mirror() && l.getType()==FirmamentMob.CORE.get()), "core set");
            a.breakLink(links.getFirst(),ally);
            t.assertTrue(a.links().size()==2 && a.contribution(ally)>0 && b.action()==CORES, "core damage credited to boss");
            if (cores) {
                a.tick(119); a.expect(CORES,1);
                for (var link : a.links()) a.breakLink(link,a.p);
            } else {
                // 510 * .12 = 61.2. Raw 76 is above that, but only 60.8 lands, including 16 shield.
                b.setAbsorptionAmount(16);
                t.assertTrue(near(a.shadow(a.p,76),44.8) && b.getAbsorptionAmount()==0 && b.action()==CORES,
                        "raw damage or core counted toward 12%");
                t.assertTrue(near(b.interruptProgress(),60.8/61.2), "wrong 12% progress");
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

    @GameTest(template=EMPTY, batch="lucifer_progress")
    public static void rescalePartialInterrupt(GameTestHelper t) {
        try (var a = new Arena(t,2,1)) {
            a.cores();
            var b = a.boss;
            a.shadow(a.p,38.25f); // 30.6 of 510 = half the required damage.
            t.assertTrue(near(b.interruptProgress(),.5), "unexpected starting progress");
            a.party.getLast().spectator = true;
            a.tick(1);
            t.assertTrue(near(b.getMaxHealth(),340) && near(b.interruptProgress(),.5), "join/leave changed damage fraction");
            a.shadow(a.p,25);
            a.expect(CORES,119);
            a.shadow(a.p,1.1f);
            a.expect(STAGGER,100);
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lucifer_gold")
    public static void stationaryGoldLineAndSingleImpact(GameTestHelper t) {
        for (boolean hit : List.of(true,false)) try (var a = new Arena(t,2,1)) {
            a.sweep();
            a.tick(60); a.expect(IMBALANCE,50);
            var b = a.boss;
            var center = b.position();
            var ally = a.party.getLast();
            a.p.hits = ally.hits = 0;
            a.p.setPos(center.add(hit ? 5.5 : 5.51,2,0));
            ally.setPos(center.add(0,0,-5.51));
            t.assertTrue(near(a.shadow(a.p,5),8), "imbalance vulnerability");
            a.tick(49); a.expect(IMBALANCE,1);
            a.tick(1); a.expect(JUDGMENT,30);
            t.assertTrue(near(a.shadow(a.p,10),6.5), "imbalance vulnerability leaked");
            float hp = b.getHealth(), shield = b.getAbsorptionAmount();
            a.tick(29); a.expect(JUDGMENT,1);
            t.assertTrue(a.p.hits==0 && ally.hits==0 && center.distanceToSqr(b.position())<.001
                    && near(b.getHealth(),hp) && near(b.getAbsorptionAmount(),shield), "impact before beat 80 or drifting center");
            b.readAdditionalSaveData(a.save());
            a.tick(1); a.expect(IDLE,40);
            t.assertTrue(a.p.hits==(hit ? 1 : 0) && ally.hits==0 && near(b.getHealth()-hp,hit ? b.getMaxHealth()*.05 : 0)
                    && near(b.getAbsorptionAmount()-shield,hit ? 18 : 0), "horizontal 5.5 boundary or leech: "+hit);
            a.tick(40); a.expect(SWEEP,60);
            t.assertTrue(a.p.hits==(hit ? 1 : 0) && ally.hits==0, "repeated judgment");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lucifer_pause")
    public static void partyAndPause(GameTestHelper t) {
        try (var a = new Arena(t,2,1)) {
            var ally = a.party.getLast();
            a.tick(38);
            a.shadow(a.p,51);
            ally.creative = true;
            a.tick(1);
            t.assertTrue(near(a.boss.getMaxHealth(),340) && near(a.boss.getHealth(),306), "party fraction");
            a.tick(1); a.expect(MIRRORS,120);
            a.p.spectator = true;
            float hp = a.boss.getHealth();
            a.tick(130);
            a.expect(MIRRORS,120);
            t.assertTrue(a.boss.paused() && a.links().size()==2 && near(hp,a.boss.getHealth()) && a.save().getInt("remaining")==120,
                    "deserted cast advanced or healed");
            a.p.spectator = false;
            a.tick(1); a.expect(MIRRORS,119);
            t.assertTrue(!a.boss.paused() && a.links().size()==2, "resume respawned mirrors");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lucifer_nbt")
    public static void resumePartialCast(GameTestHelper t) {
        for (boolean mirrors : List.of(true,false)) try (var a = new Arena(t,1,1)) {
            if (mirrors) a.mirrors(); else a.cores();
            a.tick(52);
            a.breakLink(a.links().getFirst(),a.p);
            a.shadow(a.p,10);
            var survivors = a.links();
            var tag = a.save();
            var ids = tag.getList("links",Tag.TAG_INT_ARRAY).stream().map(NbtUtils::loadUUID).toList();
            t.assertTrue(ids.size()==(mirrors ? 1 : 2) && survivors.size()==ids.size()
                    && survivors.stream().allMatch(l -> ids.contains(l.getUUID())), "wrong persisted links");
            // Restore with the same UUID but new network IDs, loading the links first.
            var records = survivors.stream().map(l -> l.saveWithoutId(new CompoundTag())).toList();
            var previousId = a.boss.getId();
            a.boss.discard();
            for (var record : records) {
                var link = (mirrors ? FirmamentMob.MIRROR : FirmamentMob.CORE).get().create(a.level);
                link.load(record);
                t.assertTrue(a.level.addFreshEntity(link), "link reload");
                a.level.tickNonPassenger(link);
                t.assertTrue(link.isAlive(), "no grace for link loading before its owner");
            }
            a.boss = FirmamentMob.BOSS.get().create(a.level);
            a.boss.load(tag);
            t.assertTrue(a.level.addFreshEntity(a.boss) && a.boss.getId()!=previousId, "boss reload");
            a.expect(mirrors ? MIRRORS : CORES,68);
            t.assertTrue(a.boss.phase()==(mirrors ? 1 : 2) && a.boss.altar().equals(a.altar)
                    && tag.getCompound("contributors").equals(a.save().getCompound("contributors")) && a.contribution(a.p)>0,
                    "lost cast or contribution on fresh entity");
            for (var id : ids) {
                var entity = a.level.getEntity(id);
                t.assertTrue(entity instanceof LuciferLink, "missing reloaded link "+id);
                a.level.tickNonPassenger(entity);
            }
            a.tick(67); a.expect(mirrors ? MIRRORS : CORES,1);
            var restored = a.links();
            t.assertTrue(restored.size()==ids.size() && restored.stream().allMatch(l -> ids.contains(l.getUUID())
                    && l.ownerId()==a.boss.getId()), "orphaned or replaced links");
            if (mirrors) {
                a.tick(1);
                t.assertTrue(a.boss.action()!=MIRRORS && a.links().isEmpty(), "reload extended mirrors");
            } else {
                // 8 before saving plus 33.6 after loading crosses 12% of the solo HP pool.
                a.shadow(a.p,42f);
                a.expect(STAGGER,100);
            }
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lucifer_orphans")
    public static void rejectForgedOrOrphanedLink(GameTestHelper t) {
        try (var a = new Arena(t,1,1)) {
            a.mirrors();
            var mirror = a.links().getFirst();
            var copy = FirmamentMob.MIRROR.get().create(a.level);
            copy.setPos(a.altar.east(3).getCenter());
            copy.readAdditionalSaveData(mirror.saveWithoutId(new CompoundTag()));
            t.assertTrue(a.level.addFreshEntity(copy) && copy.master()==null, "forged link accepted");
            for (int i=0; i<40; i++) a.level.tickNonPassenger(copy);
            t.assertTrue(copy.isRemoved() && a.links().size()==2 && a.boss.action()==MIRRORS, "orphan counted as broken");
            var bound = a.links();
            a.boss.discard();
            t.assertTrue(bound.stream().allMatch(Entity::isRemoved), "discard left active mirrors behind");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lucifer_invalid")
    public static void rejectInvalidCredit(GameTestHelper t) {
        try (var a = new Arena(t,2,1)) {
            var other = a.party.getLast();
            a.mirrors();
            var mirror = a.links().getFirst();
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
                mirror.hurt(hit,4);
                t.assertTrue(mirror.getHealth()==mirror.getMaxHealth() && a.contribution(other)==0, "invalid contribution "+i);
            }
            other.setHealth(20);
            b.setInvulnerable(true);
            a.shadow(other,8);
            b.setInvulnerable(false);
            mirror.setInvulnerable(true);
            EnvyCombat.shadow(other,mirror,8);
            mirror.setInvulnerable(false);
            t.assertTrue(a.contribution(other)==0 && a.links().size()==2, "immune hit counted");
            a.shadow(a.p,5000);
            a.shadow(other,5000);
            t.assertTrue(a.contribution(other)==0, "zero-loss floor hit counted");
            a.tick(1); a.shadow(a.p,5000); a.tick(1); a.shadow(a.p,5000);
            LuciferRewards.claim(other);
            t.assertTrue(!b.isAlive() && other.getInventory().isEmpty() && !other.getData(SinData.PLAYER).paths().get(PRIDE).hasGift("eclipse_throne")
                    && a.world.claimPride(other.getUUID())==0, "invalid player got loot");
        }
        t.succeed();
    }

    private static void oneReward(GameTestHelper t, Raider player) {
        LuciferRewards.claim(player);
        LuciferRewards.claim(player);
        var data = player.getData(SinData.PLAYER);
        var encoded = SinData.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE,data).getOrThrow();
        var saved = SinData.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE,encoded).getOrThrow();
        t.assertTrue(saved.paths().get(PRIDE).hasGift("eclipse_throne") && saved.rank(PRIDE)==4 && saved.paths().get(PRIDE).points()==PathProgress.NEW.points()
                && player.getInventory().countItem(PrideItems.MARK.get())==1
                && player.getInventory().countItem(PrideItems.CORE.get())==1 && data.paths().get(PRIDE).hasGift("eclipse_throne") && data.rank(PRIDE)==4
                && data.paths().get(PRIDE).reset().hasGift("eclipse_throne"), "loot/gift "+player.getName());
    }

    @GameTest(template=EMPTY, batch="lucifer_loot")
    public static void independentLootAndReentry(GameTestHelper t) {
        try (var a = new Arena(t,4,1)) {
            var fallen = a.party.get(1);
            var gone = a.party.get(2);
            var watcher = a.party.getLast();
            a.mirrors();
            var mirror = a.links().getFirst();
            mirror.setAbsorptionAmount(8);
            EnvyCombat.shadow(gone,mirror,4);
            t.assertTrue(near(mirror.getAbsorptionAmount(),4) && near(mirror.getHealth(),mirror.getMaxHealth())
                    && near(a.contribution(gone),4), "shield-only mirror hit");
            a.shadow(a.p,5000); a.tick(1); a.expect(CORES,120);
            var core = a.links().getFirst();
            core.hurt(fallen.damageSources().playerAttack(fallen),4);
            t.assertTrue(a.contribution(fallen)>0, "partial core damage ignored");
            a.level.removePlayerImmediately(gone,Entity.RemovalReason.DISCARDED);
            fallen.setHealth(0);
            a.boss.readAdditionalSaveData(a.save());
            a.shadow(a.p,5000); a.tick(1); a.shadow(a.p,5000);
            t.assertTrue(!a.boss.isAlive() && !a.world.cleared().contains(PRIDE) && a.world.tier()==1
                    && !SinEngine.completeDimension(a.level.getServer(),PRIDE) && a.world.tier()==1, "world first clear");
            LuciferRewards.claim(fallen);
            LuciferRewards.claim(gone);
            LuciferRewards.claim(watcher);
            t.assertTrue(fallen.getInventory().isEmpty() && gone.getInventory().isEmpty() && watcher.getInventory().isEmpty()
                    && a.world.claimPride(watcher.getUUID())==0, "premature claim or bystander");
            var access = a.level.registryAccess();
            var restored = SinWorldData.load(a.world.save(new CompoundTag(),access),access);
            t.assertTrue(restored.claimPride(gone.getUUID())==1 && restored.claimPride(gone.getUUID())==0
                    && restored.claimPride(fallen.getUUID())==1, "offline/dead NBT");
            fallen.setHealth(20);
            var returned = a.join(gone.getGameProfile());
            for (var player : List.of(a.p,fallen,returned)) oneReward(t,player);
            t.assertTrue(a.world.tier()==1, "claim advanced tier");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lucifer_repeat")
    public static void repeatVictoryAndOverflow(GameTestHelper t) {
        try (var a = new Arena(t,2,1)) {
            a.sweep();
            a.shadow(a.p,5000);
            oneReward(t,a.p);
            t.assertTrue(a.world.tier()==1, "first victory");
            var player = a.p;
            for (int i=0; i<player.getInventory().items.size(); i++)
                if (player.getInventory().getItem(i).isEmpty()) player.getInventory().setItem(i,new ItemStack(Blocks.STONE,64));
            var boss = FirmamentMob.BOSS.get().create(a.level);
            boss.setPos(a.altar.above().getBottomCenter());
            boss.initialize(a.altar);
            t.assertTrue(a.level.addFreshEntity(boss), "second spawn");
            for (int stage=1; stage<=3; stage++) {
                t.assertTrue(boss.phase()==stage, "repeat phase");
                boss.invulnerableTime = 0;
                EnvyCombat.shadow(player,boss,5000);
                if (stage<3) a.level.tickNonPassenger(boss);
            }
            LuciferRewards.claim(player);
            t.assertTrue(!boss.isAlive() && a.world.tier()==1 && a.world.cleared().isEmpty(), "repeat advanced tier");
            t.assertTrue(player.getInventory().countItem(PrideItems.CORE.get())==2, "second stackable core");
            var drops = a.level.getEntitiesOfClass(ItemEntity.class,a.area,e -> e.getItem().is(PrideItems.MARK.get()));
            t.assertTrue(drops.size()==1 && player.getUUID().equals(drops.getFirst().getTarget()), "unowned mark overflow");
            var drop = drops.getFirst();
            drop.setNoPickUpDelay();
            drop.playerTouch(a.party.getLast());
            t.assertTrue(drop.isAlive() && a.party.getLast().getInventory().isEmpty(), "bystander picked up private mark");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lucifer_credit")
    public static void shieldFinisherAndLedger(GameTestHelper t) {
        try (var a = new Arena(t,3,1)) {
            var shield = a.party.get(1);
            var finisher = a.party.getLast();
            a.sweep();
            a.boss.setAbsorptionAmount(16);
            t.assertTrue(near(a.shadow(shield,10),0) && near(a.contribution(shield),6.5), "pure guard damage");
            a.shadow(finisher,5000);
            for (var p : a.party) {
                t.assertTrue(p.getInventory().countItem(PrideItems.CORE.get())==1, "not awarded on death");
                oneReward(t,p);
            }
            a.world.reservePride(finisher.getUUID());
            a.world.reservePride(finisher.getUUID());
            var access = a.level.registryAccess();
            var restored = SinWorldData.load(a.world.save(new CompoundTag(),access),access);
            t.assertTrue(restored.claimPride(finisher.getUUID())==2 && restored.claimPride(finisher.getUUID())==0,
                    "stacked rewards lost or duplicated");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lucifer_cover")
    public static void actualCourtCover(GameTestHelper t) {
        try (var a = new Arena(t,2,1)) {
            var template = a.level.getStructureManager().get(com.sincrown.SinCrown.id("unclaimed_court")).orElseThrow();
            var settings = new StructurePlaceSettings();
            var origin = a.altar.offset(-21,-5,-21);
            var altar = template.filterBlocks(origin,settings,FirmamentRealm.ALTAR.get()).getFirst().pos();
            t.assertTrue(altar.equals(a.altar), "template altar moved");
            for (var block : List.of(FirmamentRealm.PILLAR.get(),FirmamentRealm.STONE.get(),FirmamentRealm.BRICKS.get()))
                for (var cell : template.filterBlocks(origin,settings,block))
                    if (cell.pos().getY()>=altar.getY()) a.block(cell.pos(),cell.state().getBlock());
            a.cores();
            var b = a.boss;
            int lit=0;
            for (int i=0;i<6;i++) {
                Vec3 offset = b.pier(i).getBottomCenter().subtract(altar.getBottomCenter()).scale(1.4);
                a.place(b.lit(i) ? 1 : 0,offset.x,offset.z);
                if (b.lit(i)) lit++;
                else {
                    t.assertTrue(b.sheltered(a.p),"template cover "+i);
                    var pos = b.pier(i).above(2);
                    var old = a.level.getBlockState(pos);
                    a.block(pos,Blocks.AIR);
                    t.assertTrue(!b.sheltered(a.p),"damaged pier");
                    a.level.setBlockAndUpdate(pos,old);
                }
            }
            t.assertTrue(lit==3 && !b.sheltered(a.party.getLast()),"lit cover");
            a.tick(119); a.expect(CORES,1);
            t.assertTrue(a.party.getLast().hits==0,"early impact");
            a.tick(1); a.expect(SKYFALL,30);
            t.assertTrue(a.p.hits==0 && a.party.getLast().hits==1,"cover impact");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lucifer_sweep")
    public static void lockedSweeps(GameTestHelper t) {
        try (var a = new Arena(t,1,1)) {
            a.sweep();
            for (int i=0;i<3;i++) {
                var end = a.boss.lineEnd();
                a.place(0, i%2==0 ? 0 : 6, i%2==0 ? 6 : 0);
                a.tick(19);
                t.assertTrue(end.equals(a.boss.lineEnd()),"tracking after lock");
                a.tick(1);
                t.assertTrue(a.p.hits==0 && (i==2 || !end.equals(a.boss.lineEnd())),"did not relock");
            }
            a.expect(IMBALANCE,50);
        }
        t.succeed();
    }

    @GameTest(template=EMPTY,batch="lucifer_pierce")
    public static void prideBonusStopsAtFloor(GameTestHelper t) {
        for (int phase=1;phase<=2;phase++) try (var a = new Arena(t,1,1)) {
            if (phase==1) a.mirrors(); else a.cores();
            a.learn(PRIDE,"pride_awakening");
            a.p.charge();
            var b = a.boss;
            float floor = b.getMaxHealth()*(phase==1 ? .65f : .30f);
            b.setHealth(floor+2);
            b.invulnerableTime = 0;
            float before = a.contribution(a.p);
            b.hurt(a.p.damageSources().playerAttack(a.p),1);
            t.assertTrue(near(b.getHealth(),floor) && near(a.contribution(a.p)-before,2),"nested piercing damage or credit");
            a.tick(1);
            t.assertTrue(b.phase()==phase+1,"skipped phase");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY,batch="lucifer_smith")
    public static void permanentAscension(GameTestHelper t) {
        try (var a = new Arena(t,1,1)) {
            var p = a.p;
            var input = new net.minecraft.world.item.crafting.SmithingRecipeInput(new ItemStack(PrideItems.CORE.get()),
                    new ItemStack(PrideItems.BLADE.get()),new ItemStack(FirmamentRealm.FLAKE.get()));
            var result = a.level.getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.SMITHING,input,a.level)
                    .orElseThrow().value().assemble(input,a.level.registryAccess());
            var blade = ItemStack.parse(a.level.registryAccess(),result.save(a.level.registryAccess())).orElseThrow();
            p.setItemInHand(MAIN_HAND,blade);
            p.mark(com.sincrown.registry.GluttonyItems.MARK.get());
            a.place(0,0,-16);
            p.setYRot(0); p.setXRot(0);
            blade.use(a.level,p,MAIN_HAND);
            t.assertTrue(PrideItems.ascended(blade) && a.contribution(p)>0 && near(com.sincrown.gluttony.GluttonyState.shield(p),4),
                    "range, permanent component or random mark");
            for (int i=0;i<39;i++) p.getCooldowns().tick();
            t.assertTrue(p.getCooldowns().isOnCooldown(blade.getItem()),"cooldown too short");
            p.getCooldowns().tick();
            t.assertTrue(!p.getCooldowns().isOnCooldown(blade.getItem()),"cooldown too long");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY,batch="lucifer_mark")
    public static void secondaryGuard(GameTestHelper t) {
        try (var a = new Arena(t,1,1)) {
            var p = a.p;
            SinEngine.select(p,ENVY);
            p.mark(PrideItems.MARK.get());
            t.assertTrue(near(p.receive(1),1) && near(p.receive(15),8),"light hit consumed guard");
            p.setHealth(20);
            t.assertTrue(near(p.receive(15),15),"guard repeated");
            p.setHealth(20);
            t.assertTrue(com.sincrown.pride.Pride.guardRemaining(p)==300,"guard duration");
        }
        t.succeed();
    }
}
