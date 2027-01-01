package com.sincrown.slumber;

import com.mojang.authlib.GameProfile;
import com.sincrown.data.PathProgress;
import com.sincrown.data.SinData;
import com.sincrown.data.SinWorldData;
import com.sincrown.envy.EnvyCombat;
import com.sincrown.registry.SlothItems;
import com.sincrown.sin.SinEngine;
import com.sincrown.sin.SinType;
import com.sincrown.sloth.SlothInput;
import com.sincrown.sloth.SlothState;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static com.sincrown.sin.SinType.*;
import static com.sincrown.slumber.Belphegor.Action.*;
import static net.minecraft.world.InteractionHand.*;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class BelphegorTests {
    private static final String EMPTY = "bastion/mobs/empty";
    private static boolean near(double x, double y) { return Math.abs(x-y) < .001; }

    private static final class Raider extends FakePlayer {
        boolean creative, spectator;
        int hits;
        Raider(ServerLevel level, GameProfile profile) { super(level, profile); }
        @Override public boolean isCreative() { return creative; }
        @Override public boolean isSpectator() { return spectator; }
        @Override public boolean hurt(DamageSource source, float damage) {
            if (source.getEntity() instanceof Belphegor && damage > 0) hits++;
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
        final Belphegor boss;

        Arena(GameTestHelper t, int count, int tier) {
            this.t = t;
            level = t.getLevel();
            altar = t.absolutePos(new BlockPos(1,24,1));
            area = new AABB(altar).inflate(24,10,24);
            existing = new HashSet<>(level.getEntitiesOfClass(Entity.class, area));
            original = SinWorldData.get(level.getServer());
            level.getServer().overworld().getDataStorage().set("sincrown_world", new SinWorldData());
            try {
                world = SinWorldData.get(level.getServer());
                world.setTier(tier);
                for (int i=0; i<count; i++) join(new GameProfile(UUID.randomUUID(), "BellRaid"+i));
                p = party.getFirst();
                boss = SlumberMob.BOSS.get().create(level);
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
        void expect(Belphegor.Action action, int left) {
            t.assertTrue(boss.action()==action && boss.remaining()==left,
                    "expected "+action+"/"+left+", got "+boss.action()+"/"+boss.remaining());
        }
        void until(Belphegor.Action action, int limit) {
            while (boss.action()!=action && limit-->0) tick(1);
            t.assertTrue(boss.action()==action, "missing "+action+", got "+boss.action());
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
        void delegate() {
            tick(40);
            shadow(p, 5000);
            tick(1);
            t.assertTrue(boss.phase()==2 && near(boss.getHealth(), boss.getMaxHealth()*.65), "P2 floor");
            expect(DELEGATE,120);
        }
        void rage() {
            delegate();
            shadow(p,5000);
            tick(1);
            t.assertTrue(boss.phase()==3 && near(boss.getHealth(), boss.getMaxHealth()*.30), "P3 floor");
            expect(SMASH,60);
        }
        List<DreamLink> links() {
            return level.getEntitiesOfClass(DreamLink.class, area, link -> link.master()==boss);
        }
        List<DreamBubble> bubbles() {
            return level.getEntitiesOfClass(DreamBubble.class, area, b -> !existing.contains(b));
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
                    if (e instanceof Belphegor || e instanceof DreamLink || e instanceof DreamBubble
                            || e instanceof ItemEntity || e instanceof ExperienceOrb) e.discard();
                blocks.forEach(level::setBlockAndUpdate);
                for (var player : party) if (!player.isRemoved()) {
                    SlothState.clear(player);
                    level.removePlayerImmediately(player,Entity.RemovalReason.DISCARDED);
                }
            } finally { level.getServer().overworld().getDataStorage().set("sincrown_world", original); }
        }
    }

    @GameTest(template=EMPTY, batch="belphegor_altar")
    public static void commitThreeSeals(GameTestHelper t) {
        try (var a = new Arena(t,1,1)) {
            a.boss.discard();
            var pos = a.altar;
            var p = a.p;
            a.place(0,4,0);
            var main = new ItemStack(SlumberRealm.SEAL.get(),2);
            var off = new ItemStack(SlumberRealm.SEAL.get(),4);
            p.setItemInHand(MAIN_HAND,main);
            p.setItemInHand(OFF_HAND,off);
            t.assertTrue(!SlumberRealm.kindle(p,pos,OFF_HAND) && off.getCount()==4, "missing altar");
            a.block(pos,SlumberRealm.ALTAR.get());
            t.assertTrue(!SlumberRealm.summon(p,pos,OFF_HAND) && off.getCount()==4, "wrong dimension");
            t.assertTrue(!SlumberRealm.kindle(p,pos,MAIN_HAND) && main.getCount()==2, "combined hands");
            var difficulty = a.level.getDifficulty();
            try {
                a.level.getServer().setDifficulty(Difficulty.PEACEFUL,true);
                t.assertTrue(!SlumberRealm.kindle(p,pos,OFF_HAND) && off.getCount()==4, "peaceful");
            } finally { a.level.getServer().setDifficulty(difficulty,true); }
            a.block(pos.above(2),Blocks.STONE);
            t.assertTrue(!SlumberRealm.kindle(p,pos,OFF_HAND) && off.getCount()==4, "blocked spawn consumed seals");
            a.block(pos.above(2),Blocks.AIR);
            t.assertTrue(SlumberRealm.kindle(p,pos,OFF_HAND) && off.getCount()==1 && main.getCount()==2, "off-hand commit");
            main.grow(1);
            t.assertTrue(!SlumberRealm.kindle(p,pos,MAIN_HAND) && main.getCount()==3, "duplicate summon");
            var spawned = a.level.getEntitiesOfClass(Belphegor.class,a.area,b -> !a.existing.contains(b));
            t.assertTrue(spawned.size()==1, "wrong summon count");
            spawned.getFirst().discard();
            p.creative = true;
            t.assertTrue(SlumberRealm.kindle(p,pos,MAIN_HAND) && main.getCount()==3, "creative consumed seals");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="belphegor_scale")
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

    @GameTest(template=EMPTY, batch="belphegor_lust")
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

    @GameTest(template=EMPTY, batch="belphegor_clock")
    public static void pressAndBubbles(GameTestHelper t) {
        try (var a = new Arena(t,2,1)) {
            var start = a.boss.position();
            a.tick(39); a.expect(IDLE,1);
            a.tick(1); a.expect(PRESS,60);
            var center = a.p.position();
            a.place(0,8,4); a.place(1,8,-4.01);
            var other = a.party.getLast();
            a.tick(49);
            t.assertTrue(a.p.hits==0 && other.hits==0 && a.boss.warningPoint().distanceToSqr(center)<.001,
                    "early press or retargeted circle");
            a.tick(1);
            t.assertTrue(a.p.hits==1 && other.hits==0, "pressure boundary");
            a.tick(10); a.expect(IDLE,20);
            a.tick(20); a.expect(BUBBLES,60);
            a.tick(29);
            t.assertTrue(a.bubbles().isEmpty() && a.p.hits==1, "early volley or repeated press");
            a.tick(1);
            t.assertTrue(a.bubbles().size()==7 && a.bubbles().stream().allMatch(b -> b.getOwner()==a.boss), "missing boss volley");
            a.tick(30); a.expect(IDLE,20);
            a.tick(20); a.expect(NAP,120);
            t.assertTrue(a.boss.position().distanceToSqr(start)<.001 && a.boss.getDeltaMovement().horizontalDistanceSqr()<.001,
                    "boss chased target");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="belphegor_nap")
    public static void missedCore(GameTestHelper t) {
        try (var a = new Arena(t,1,1)) {
            a.until(NAP,200);
            var b = a.boss;
            t.assertTrue(near(a.shadow(a.p,80),80), "P1 mitigation");
            float start = b.getHealth();
            a.tick(19);
            t.assertTrue(near(b.getHealth(),start), "early nap heal");
            a.tick(1);
            float first = b.getHealth();
            t.assertTrue(first>start, "no nap heal");
            a.tick(19);
            t.assertTrue(near(b.getHealth(),first), "heal between beats");
            a.tick(1);
            t.assertTrue(b.getHealth()>first, "no second heal");
            DreamLink.intercept(a.p,a.links().getFirst());
            a.tick(79); a.expect(NAP,1);
            a.place(0,3,0);
            float hp = b.getHealth();
            t.assertTrue(a.links().size()==1 && b.getAbsorptionAmount()==0, "early timeout");
            a.tick(1);
            t.assertTrue(b.action()!=NAP && b.action()!=EXHAUSTED && a.links().isEmpty() && b.getHealth()>hp
                    && b.getAbsorptionAmount()>0 && a.p.getDeltaMovement().x>0
                    && a.drops(SlumberRealm.CRYSTAL.get().asItem())==0, "missed core failed to punish");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="belphegor_cores")
    public static void breakCoresAndCapDrops(GameTestHelper t) {
        try (var a = new Arena(t,1,1)) {
            for (int i=1; i<=4; i++) {
                a.until(NAP,240);
                var links = a.links();
                t.assertTrue(links.size()==2 && links.stream().allMatch(l -> l.core() && l.getType()==SlumberMob.CORE.get()), "waking cores");
                float hp = a.boss.getHealth();
                links.getFirst().hurt(a.p.damageSources().playerAttack(a.p),1000);
                t.assertTrue(a.boss.action()==NAP && a.links().size()==1 && near(hp,a.boss.getHealth()), "one core broke nap");
                DreamLink.intercept(a.p,links.getLast());
                a.expect(EXHAUSTED,80);
                t.assertTrue(a.links().isEmpty() && near(a.shadow(a.p,5),7), "nap vulnerability");
                t.assertTrue(a.drops(SlumberRealm.CRYSTAL.get().asItem())==Math.min(i,3), "crystal count "+i);
                for (var item : List.of(SlothItems.MARK.get(),SlothItems.CORE.get()))
                    t.assertTrue(a.drops(item)==0 && a.p.getInventory().countItem(item)==0, "premature personal loot");
                a.tick(79); a.expect(EXHAUSTED,1);
                a.tick(1);
                t.assertTrue(a.boss.action()!=EXHAUSTED && near(a.shadow(a.p,1),1), "nap vulnerability leaked");
                if (i==3) a.boss.readAdditionalSaveData(a.save());
            }
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="belphegor_skills")
    public static void skillBreaks(GameTestHelper t) {
        for (var type : List.of(SLOTH,WRATH,GREED,ENVY)) try (var a = new Arena(t,1,1)) {
            a.until(NAP,200);
            var core = a.links().getFirst();
            var p = a.p;
            p.setPos(core.position().add(0,0,-3));
            p.setYRot(0); p.setXRot(8); p.setOnGround(true);
            switch (type) {
                case SLOTH -> {
                    a.learn(type,"sloth_awakening inert_poise heavy_slump");
                    t.assertTrue(SlothInput.press(p,1,1) && SlothInput.release(p,1,1,false), "tap R");
                }
                case WRATH -> {
                    a.learn(type,"wrath_awakening blood_furnace blood_cleave");
                    t.assertTrue(SinEngine.cast(p,1), "cleave cast");
                }
                case GREED -> {
                    a.learn(type,"greed_awakening treasure_sense midas_touch");
                    t.assertTrue(SinEngine.cast(p,2), "Midas cast");
                }
                case ENVY -> {
                    a.learn(type,"envy_awakening peering_eye pilfer_boon strip_armor");
                    core.hurt(p.damageSources().playerAttack(p),4);
                }
                default -> throw new AssertionError(type);
            }
            t.assertTrue(!core.isAlive() && a.links().size()==1 && a.contribution(p)>0, "skill break: "+type);
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="belphegor_floors")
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
                a.expect(phase==1 ? DELEGATE : SMASH,phase==1 ? 120 : 60);
            }
            t.assertTrue(a.links().isEmpty(), "anchors survived P3");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="belphegor_delegate")
    public static void twoWaysToInterrupt(GameTestHelper t) {
        for (boolean anchors : List.of(true,false)) try (var a = new Arena(t,2,1)) {
            a.delegate();
            var b = a.boss;
            var ally = a.party.getLast();
            for (var p : a.party) p.setHealth(8);
            var links = a.links();
            t.assertTrue(links.size()==3 && links.stream().allMatch(l -> !l.core() && l.getType()==SlumberMob.PROXY.get()), "anchor set");
            for (var link : links) DreamLink.intercept(a.p,link);
            t.assertTrue(a.links().size()==3 && links.stream().allMatch(l -> l.getHealth()==l.getMaxHealth()), "shortcut on anchor");
            links.getFirst().hurt(ally.damageSources().playerAttack(ally),1000);
            t.assertTrue(a.links().size()==2 && a.contribution(ally)>0 && b.action()==DELEGATE, "anchor damage credited to boss");
            if (anchors) {
                a.tick(119); a.expect(DELEGATE,1);
                for (var link : a.links()) link.hurt(a.p.damageSources().playerAttack(a.p),1000);
            } else {
                // 420 * .12 = 50.4. Raw 62 is above that, but only 49.6 lands, including 16 shield.
                b.setAbsorptionAmount(16);
                t.assertTrue(near(a.shadow(a.p,62),33.6) && b.getAbsorptionAmount()==0 && b.action()==DELEGATE,
                        "raw damage or anchor counted toward 12%");
                a.shadow(ally,1);
            }
            a.expect(EXHAUSTED,100);
            t.assertTrue(a.links().isEmpty() && near(a.shadow(a.p,4),6), "P2 vulnerability");
            for (var player : a.party)
                t.assertTrue(player.getHealth()>8 && player.getAbsorptionAmount()>0, "missing party heal or ward");
            a.tick(99); a.expect(EXHAUSTED,1);
            a.tick(1);
            t.assertTrue(b.action()!=EXHAUSTED && near(a.shadow(a.p,5),4), "P2 recovery");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="belphegor_pillars")
    public static void onlyThickBelfryPillars(GameTestHelper t) {
        try (var a = new Arena(t,2,1)) {
            a.delegate();
            var b = a.boss;
            var ally = a.party.getLast();
            a.place(0,12,12);
            t.assertTrue(!b.sheltered(a.p), "invisible pillar");
            a.pillar(8,8,1,Blocks.STONE);
            t.assertTrue(!b.sheltered(a.p), "ordinary wall");
            a.pillar(8,8,1,Blocks.AIR);
            a.pillar(8,8,0,SlumberRealm.PILLAR.get());
            t.assertTrue(!b.sheltered(a.p), "single thin post");
            a.pillar(8,8,0,Blocks.AIR);
            a.pillar(4,4,1,SlumberRealm.PILLAR.get());
            t.assertTrue(!b.sheltered(a.p), "off-site pillar");
            a.pillar(4,4,1,Blocks.AIR);
            for (int x : new int[]{-1,1}) for (int z : new int[]{-1,1}) {
                a.pillar(8*x,8*z,1,SlumberRealm.PILLAR.get());
                a.place(0,12*x,12*z);
                t.assertTrue(b.sheltered(a.p), "missing quadrant "+x+"/"+z);
                a.place(0,5*x,5*z);
                t.assertTrue(!b.sheltered(a.p), "standing in front");
            }
            a.place(0,10,0); a.place(1,10.01,0);
            a.tick(29);
            t.assertTrue(a.bubbles().isEmpty() && a.p.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
                    && !ally.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "anchor slow boundary or early volley");
            a.tick(1);
            t.assertTrue(a.bubbles().size()==9, "first delegation volley");
            a.place(0,12,12); a.place(1,12,3);
            a.tick(50);
            t.assertTrue(a.bubbles().size()==18, "second delegation volley");
            a.tick(39); a.expect(DELEGATE,1);
            t.assertTrue(b.sheltered(a.p) && !b.sheltered(ally) && a.p.hits==0 && ally.hits==0, "early impact or false cover");
            a.tick(1);
            t.assertTrue(b.action()!=DELEGATE && b.action()!=EXHAUSTED && a.links().isEmpty()
                    && a.p.hits==0 && ally.hits>0, "delegation timeout ignored cover");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="belphegor_smash")
    public static void twoLockedRectangles(GameTestHelper t) {
        try (var a = new Arena(t,4,1)) {
            var start = a.boss.position();
            a.rage();
            t.assertTrue(near(a.shadow(a.p,10),6.5), "P3 guard");
            for (int beat=0; beat<2; beat++) {
                // All candidates are on +X at the first lock, -Z at the second lock.
                if (beat==0) {
                    a.place(0,14,18); a.place(1,14.01,0); a.place(2,-6.01,0); a.place(3,4,-18.01);
                } else {
                    a.place(0,-18,-14); a.place(1,0,-14.01); a.place(2,0,6.01); a.place(3,18.01,-4);
                }
                var locked = a.boss.warningPoint();
                a.tick(49); a.expect(SMASH,11);
                a.boss.readAdditionalSaveData(a.save());
                t.assertTrue(a.boss.warningPoint().distanceToSqr(locked)<.001 && a.boss.halfX()==(beat==0 ? 10 : 18)
                        && a.boss.halfZ()==(beat==0 ? 18 : 10), "lost telegraph "+beat);
                t.assertTrue(a.party.stream().allMatch(p -> p.hits==0), "early smash "+beat);
                a.tick(1);
                t.assertTrue(a.p.hits==1 && a.party.stream().skip(1).allMatch(p -> p.hits==0), "rectangle "+beat);
                a.tick(10);
                t.assertTrue(a.p.hits==1, "double impact "+beat);
                if (beat==0) {
                    a.expect(IDLE,20);
                    for (int i=0; i<4; i++) a.place(i,0,-8-i);
                    a.tick(20); a.expect(SMASH,60);
                }
            }
            a.expect(EXHAUSTED,50);
            t.assertTrue(near(a.shadow(a.p,5),8) && a.boss.position().distanceToSqr(start)<.001, "P3 vulnerability or chase");
            a.tick(49); a.expect(EXHAUSTED,1);
            a.tick(1); a.expect(ROLL,40);
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="belphegor_roll")
    public static void goldenLine(GameTestHelper t) {
        for (boolean hit : List.of(true,false)) try (var a = new Arena(t,2,1)) {
            a.rage(); a.tick(190); a.expect(ROLL,40);
            var b = a.boss;
            var ally = a.party.getLast();
            a.place(0,hit ? 5.5 : 5.51,0);
            a.p.setPos(a.p.position().add(0,2,0));
            a.place(1,0,-5.51);
            float hp = b.getHealth(), shield = b.getAbsorptionAmount();
            a.tick(35); a.expect(ROLL,5);
            t.assertTrue(a.p.hits==0 && ally.hits==0 && near(b.getHealth(),hp) && near(b.getAbsorptionAmount(),shield), "early roll");
            a.tick(1);
            t.assertTrue(a.p.hits==(hit ? 1 : 0) && ally.hits==0 && (b.getHealth()>hp)==hit && (b.getAbsorptionAmount()>shield)==hit,
                    "horizontal 5.5 boundary or leech: "+hit);
            a.tick(4); a.expect(IDLE,40);
            a.tick(40); a.expect(SMASH,60);
            t.assertTrue(a.p.hits==(hit ? 1 : 0) && ally.hits==0, "roll repeated");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="belphegor_pause")
    public static void partyAndPause(GameTestHelper t) {
        try (var a = new Arena(t,2,1)) {
            var ally = a.party.getLast();
            a.tick(40);
            a.shadow(a.p,42);
            ally.creative = true;
            a.tick(1);
            t.assertTrue(near(a.boss.getMaxHealth(),280) && near(a.boss.getHealth(),252), "party fraction");
            a.until(NAP,160);
            a.p.spectator = true;
            float hp = a.boss.getHealth();
            a.tick(130);
            a.expect(NAP,120);
            t.assertTrue(a.boss.paused() && a.links().size()==2 && near(hp,a.boss.getHealth()) && a.save().getInt("remaining")==120,
                    "deserted cast advanced or healed");
            a.p.spectator = false;
            a.tick(1); a.expect(NAP,119);
            t.assertTrue(!a.boss.paused() && a.links().size()==2, "resume respawned cores");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="belphegor_nbt")
    public static void resumePartialCast(GameTestHelper t) {
        for (boolean nap : List.of(true,false)) try (var a = new Arena(t,1,1)) {
            if (nap) a.until(NAP,200); else a.delegate();
            a.tick(52);
            a.links().getFirst().hurt(a.p.damageSources().playerAttack(a.p),1000);
            a.shadow(a.p,10);
            var survivors = a.links();
            var tag = a.save();
            var ids = tag.getList("links",Tag.TAG_INT_ARRAY).stream().map(NbtUtils::loadUUID).toList();
            t.assertTrue(ids.size()==(nap ? 1 : 2) && survivors.size()==ids.size()
                    && survivors.stream().allMatch(l -> ids.contains(l.getUUID())), "wrong persisted links");
            var copy = SlumberMob.BOSS.get().create(a.level);
            copy.readAdditionalSaveData(tag);
            var saved = copy.saveWithoutId(new CompoundTag());
            t.assertTrue(copy.phase()==a.boss.phase() && copy.action()==a.boss.action() && copy.remaining()==68
                    && tag.getCompound("contributors").equals(saved.getCompound("contributors")) && a.contribution(a.p)>0,
                    "lost cast or contribution on fresh entity");
            for (var link : survivors) link.readAdditionalSaveData(link.saveWithoutId(new CompoundTag()));
            a.boss.readAdditionalSaveData(tag);
            a.tick(67); a.expect(nap ? NAP : DELEGATE,1);
            t.assertTrue(a.links().size()==survivors.size() && survivors.stream().allMatch(l -> l.master()==a.boss),
                    "orphaned or replaced links");
            if (nap) {
                a.tick(1);
                t.assertTrue(a.boss.action()!=NAP && a.links().isEmpty(), "reload extended nap");
            } else {
                // 8 before saving plus 26 after loading crosses 12% of the solo HP pool.
                a.shadow(a.p,32.5f);
                a.expect(EXHAUSTED,100);
            }
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="belphegor_invalid")
    public static void rejectInvalidCredit(GameTestHelper t) {
        try (var a = new Arena(t,2,1)) {
            var other = a.party.getLast();
            a.until(NAP,200);
            var core = a.links().getFirst();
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
                core.hurt(hit,4);
                DreamLink.intercept(other,core);
                t.assertTrue(core.getHealth()==core.getMaxHealth() && a.contribution(other)==0, "invalid contribution "+i);
            }
            other.setHealth(20);
            b.setInvulnerable(true);
            a.shadow(other,8);
            b.setInvulnerable(false);
            core.setInvulnerable(true);
            DreamLink.intercept(other,core);
            core.setInvulnerable(false);
            t.assertTrue(a.contribution(other)==0 && a.links().size()==2, "immune hit counted");
            a.shadow(a.p,5000);
            a.shadow(other,5000);
            t.assertTrue(a.contribution(other)==0, "zero-loss floor hit counted");
            a.tick(1); a.shadow(a.p,5000); a.tick(1); a.shadow(a.p,5000);
            Belphegor.claim(other);
            t.assertTrue(!b.isAlive() && other.getInventory().isEmpty() && !other.getData(SinData.PLAYER).hasSlumber()
                    && a.world.claimSloth(other.getUUID())==0, "invalid player got loot");
        }
        t.succeed();
    }

    private static void oneReward(GameTestHelper t, Raider player) {
        Belphegor.claim(player);
        Belphegor.claim(player);
        var data = player.getData(SinData.PLAYER);
        t.assertTrue(player.getInventory().countItem(SlothItems.MARK.get())==1
                && player.getInventory().countItem(SlothItems.CORE.get())==1 && data.hasSlumber() && data.rank(SLOTH)==4
                && data.paths().get(SLOTH).reset().hasGift(PathProgress.ETERNAL_SLUMBER), "loot/gift "+player.getName());
    }

    @GameTest(template=EMPTY, batch="belphegor_loot")
    public static void independentLootAndReentry(GameTestHelper t) {
        try (var a = new Arena(t,4,1)) {
            var fallen = a.party.get(1);
            var gone = a.party.get(2);
            var watcher = a.party.getLast();
            a.until(NAP,200);
            var core = a.links().getFirst();
            core.setAbsorptionAmount(8);
            EnvyCombat.shadow(gone,core,4);
            t.assertTrue(near(core.getAbsorptionAmount(),4) && near(core.getHealth(),core.getMaxHealth())
                    && near(a.contribution(gone),4), "shield-only core hit");
            a.shadow(a.p,5000); a.tick(1); a.expect(DELEGATE,120);
            var anchor = a.links().getFirst();
            anchor.hurt(fallen.damageSources().playerAttack(fallen),4);
            t.assertTrue(a.contribution(fallen)>0, "partial anchor damage ignored");
            a.level.removePlayerImmediately(gone,Entity.RemovalReason.DISCARDED);
            fallen.setHealth(0);
            a.boss.readAdditionalSaveData(a.save());
            a.shadow(a.p,5000); a.tick(1); a.shadow(a.p,5000);
            t.assertTrue(!a.boss.isAlive() && a.world.cleared().contains(SLOTH) && a.world.tier()==2
                    && !SinEngine.completeDimension(a.level.getServer(),SLOTH) && a.world.tier()==2, "world first clear");
            Belphegor.claim(fallen);
            Belphegor.claim(gone);
            Belphegor.claim(watcher);
            t.assertTrue(fallen.getInventory().isEmpty() && gone.getInventory().isEmpty() && watcher.getInventory().isEmpty()
                    && a.world.claimSloth(watcher.getUUID())==0, "premature claim or bystander");
            var access = a.level.registryAccess();
            var restored = SinWorldData.load(a.world.save(new CompoundTag(),access),access);
            t.assertTrue(restored.claimSloth(gone.getUUID())==1 && restored.claimSloth(gone.getUUID())==0
                    && restored.claimSloth(fallen.getUUID())==1, "offline/dead NBT");
            fallen.setHealth(20);
            var returned = a.join(gone.getGameProfile());
            for (var player : List.of(a.p,fallen,returned)) oneReward(t,player);
            t.assertTrue(a.world.tier()==2, "claim advanced tier");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="belphegor_repeat")
    public static void repeatVictoryAndOverflow(GameTestHelper t) {
        try (var a = new Arena(t,2,1)) {
            a.rage();
            a.shadow(a.p,5000);
            oneReward(t,a.p);
            t.assertTrue(a.world.tier()==2, "first victory");
            var player = a.p;
            for (int i=0; i<player.getInventory().items.size(); i++)
                if (player.getInventory().getItem(i).isEmpty()) player.getInventory().setItem(i,new ItemStack(Blocks.STONE,64));
            var boss = SlumberMob.BOSS.get().create(a.level);
            boss.setPos(a.altar.above().getBottomCenter());
            boss.initialize(a.altar);
            t.assertTrue(a.level.addFreshEntity(boss), "second spawn");
            for (int stage=1; stage<=3; stage++) {
                t.assertTrue(boss.phase()==stage, "repeat phase");
                boss.invulnerableTime = 0;
                EnvyCombat.shadow(player,boss,5000);
                if (stage<3) a.level.tickNonPassenger(boss);
            }
            Belphegor.claim(player);
            t.assertTrue(!boss.isAlive() && a.world.tier()==2 && a.world.cleared().size()==1, "repeat advanced tier");
            t.assertTrue(player.getInventory().countItem(SlothItems.CORE.get())==2, "second stackable core");
            var drops = a.level.getEntitiesOfClass(ItemEntity.class,a.area,e -> e.getItem().is(SlothItems.MARK.get()));
            t.assertTrue(drops.size()==1 && player.getUUID().equals(drops.getFirst().getTarget()), "unowned mark overflow");
            var drop = drops.getFirst();
            drop.setNoPickUpDelay();
            drop.playerTouch(a.party.getLast());
            t.assertTrue(drop.isAlive() && a.party.getLast().getInventory().isEmpty(), "bystander picked up private mark");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="belphegor_template")
    public static void actualBelfryCover(GameTestHelper t) {
        try (var a = new Arena(t,1,1)) {
            var template = a.level.getStructureManager().get(com.sincrown.SinCrown.id("eternal_belfry")).orElseThrow();
            var settings = new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings();
            var origin = a.altar.offset(-21,-5,-21);
            var altar = template.filterBlocks(origin,settings,SlumberRealm.ALTAR.get()).getFirst().pos();
            t.assertTrue(altar.equals(a.altar), "template altar moved");
            for (var cell : template.filterBlocks(origin,settings,SlumberRealm.PILLAR.get()))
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

    @GameTest(template=EMPTY, batch="belphegor_orphans")
    public static void rejectFalseTapAndOrphans(GameTestHelper t) {
        try (var a = new Arena(t,1,1)) {
            a.until(NAP,200);
            var core = a.links().getFirst();
            var src = new DamageSource(a.level.registryAccess().holderOrThrow(com.sincrown.sloth.SlothDamage.PRESSURE),a.p);
            core.hurt(src,1);
            t.assertTrue(core.isAlive() && near(core.getHealth(),core.getMaxHealth()-1), "pressure mistaken for tap R");
            var copy = SlumberMob.CORE.get().create(a.level);
            copy.setPos(a.altar.east(3).getCenter());
            copy.readAdditionalSaveData(core.saveWithoutId(new CompoundTag()));
            t.assertTrue(a.level.addFreshEntity(copy) && copy.master()==null, "forged link accepted");
            for (int i=0; i<40; i++) a.level.tickNonPassenger(copy);
            t.assertTrue(copy.isRemoved() && a.links().size()==2 && a.boss.action()==NAP, "orphan counted as broken");
            var bound = a.links();
            a.boss.discard();
            t.assertTrue(bound.stream().allMatch(Entity::isRemoved), "discard left active cores behind");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="belphegor_credit")
    public static void shieldFinisherAndLedger(GameTestHelper t) {
        try (var a = new Arena(t,3,1)) {
            var shield = a.party.get(1);
            var finisher = a.party.getLast();
            a.rage();
            a.boss.setAbsorptionAmount(16);
            t.assertTrue(near(a.shadow(shield,10),0) && near(a.contribution(shield),6.5), "pure guard damage");
            a.shadow(finisher,5000);
            for (var p : a.party) {
                t.assertTrue(p.getInventory().countItem(SlothItems.CORE.get())==1, "not awarded on death");
                oneReward(t,p);
            }
            a.world.reserveSloth(finisher.getUUID());
            a.world.reserveSloth(finisher.getUUID());
            var access = a.level.registryAccess();
            var restored = SinWorldData.load(a.world.save(new CompoundTag(),access),access);
            t.assertTrue(restored.claimSloth(finisher.getUUID())==2 && restored.claimSloth(finisher.getUUID())==0,
                    "stacked rewards lost or duplicated");
        }
        t.succeed();
    }
}
