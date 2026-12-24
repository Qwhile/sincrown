package com.sincrown.test;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import com.sincrown.data.PathProgress;
import com.sincrown.data.SinData;
import com.sincrown.envy.EnvyCombat;
import com.sincrown.greed.GreedState;
import com.sincrown.network.EquipSkillC2SPayload;
import com.sincrown.registry.GreedItems;
import com.sincrown.sin.CombatHud;
import com.sincrown.sin.SinEngine;
import com.sincrown.sin.SinType;
import com.sincrown.wrath.WrathState;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static com.sincrown.network.PlayerStatsHudPayload.Field.*;
import static com.sincrown.sin.SinType.*;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class TrackAndCrossBuildTests {
    private static final String EMPTY = "bastion/mobs/empty";
    private static final class Build extends FakePlayer implements AutoCloseable {
        final GameTestHelper t;
        Zombie mob;
        Build(GameTestHelper t, SinType main) {
            super(t.getLevel(), new GameProfile(UUID.randomUUID(), "TrackTest"));
            this.t = t;
            setPos(t.absolutePos(new BlockPos(1, 15, 1)).getBottomCenter());
            setNoGravity(true);
            setYRot(0);
            setXRot(0);
            SinEngine.select(this, main);
        }
        SinData data() { return getData(SinData.PLAYER); }
        PathProgress path(SinType type) { return data().paths().get(type); }
        void learn(SinType sin, String ids) {
            for (var id : ids.split(" ")) t.assertTrue(SinEngine.unlock(this, sin, id), "unlock " + id);
        }
        void master() {
            var sin = data().main().get();
            SinEngine.karma(this, sin, 1100, false);
            SinEngine.update(this, d -> switch (sin) {
                case ENVY -> d.defeatEnvy();
                case GREED -> d.defeatGreed();
                default -> d.defeatWrath();
            });
            gift(sin);
        }
        void gift(SinType sin) {
            SinEngine.update(this, d -> d.update(sin, path(sin).grantCapstone(SinData.capstoneId(sin), 4)));
        }
        void mixed(SinType source, String key, int slot) {
            SinEngine.update(this, d -> d.grantChaotic(1));
            learn(source, key);
            t.assertTrue(SinEngine.equip(this, slot, source, key), "equip " + key);
        }
        Zombie target() {
            mob = EntityType.HUSK.create(serverLevel());
            mob.setPos(position().add(0,0,3));
            mob.setNoAi(true);
            mob.setNoGravity(true);
            mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
            mob.getAttribute(Attributes.ARMOR).setBaseValue(0);
            mob.setHealth(200);
            serverLevel().addFreshEntity(mob);
            return mob;
        }
        void hit(float damage) {
            mob.invulnerableTime = 0;
            mob.hurt(damageSources().playerAttack(this), damage);
        }
        void step() { NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(this)); }
        @Override public void close() {
            if (mob != null) mob.discard();
            for (var item : serverLevel().getEntitiesOfClass(ItemEntity.class, getBoundingBox().inflate(15),
                    e -> getUUID().equals(e.getTarget()))) item.discard();
            discard();
        }
    }

    @GameTest(template=EMPTY, batch="tracks")
    public static void legacyAndRoundTrip(GameTestHelper t) {
        var ops = JsonOps.INSTANCE;
        var old = SinData.CODEC.encodeStart(ops, SinData.empty().select(ENVY)).getOrThrow().getAsJsonObject();
        for (var key : List.of("guide_issued", "envy_cleared", "greed_cleared", "wrath_cleared", "chaotic_points",
                "chaotic_earned", "chaotic_unlocked", "loadouts")) old.remove(key);
        var migrated = SinData.CODEC.parse(ops, old).getOrThrow();
        t.assertTrue(migrated.equals(SinData.empty().select(ENVY)), "old save defaults");
        try (var p = new Build(t, WRATH)) {
            p.master();
            SinEngine.karma(p, GREED, 320, false);
            p.mixed(ENVY, "pilfer_boon", 2);
            var copy = SinData.CODEC.parse(ops, SinData.CODEC.encodeStart(ops, p.data()).getOrThrow()).getOrThrow();
            t.assertTrue(copy.equals(p.data()) && copy.binding(2).source() == ENVY && copy.chaoticEarned() == 2, "save roundtrip");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="tracks")
    public static void preserveAndRestore(GameTestHelper t) {
        try (var p = new Build(t, WRATH)) {
            p.master();
            p.learn(WRATH, "wrath_awakening blood_furnace crimson_roar");
            p.mixed(GREED, "midas_touch", 1);
            t.assertTrue(SinEngine.cast(p,3) && WrathState.bloodShield(p) > 0 && WrathState.boiling(p), "roar");
            var original = p.path(WRATH);
            SinEngine.select(p, GREED);
            t.assertTrue(p.path(WRATH).equals(original) && WrathState.bloodShield(p) == 0 && !WrathState.boiling(p)
                    && p.data().binding(1) == null && !p.data().hasSkill(GREED,"midas_touch"), "preserve and seal");
            SinEngine.select(p, WRATH);
            t.assertTrue(p.path(WRATH).equals(original) && p.data().binding(1).source() == GREED
                    && p.data().hasSkill(WRATH,"blood_furnace") && !SinEngine.cast(p,3), "restore with timer");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="tracks")
    public static void threeGates(GameTestHelper t) {
        try (var p = new Build(t, ENVY)) {
            SinEngine.karma(p, ENVY, 450, false);
            p.learn(ENVY, "envy_awakening peering_eye hatred");
            SinEngine.select(p, WRATH);
            SinEngine.karma(p, WRATH, 1100, false);
            p.gift(WRATH);
            t.assertTrue(!p.data().mastered() && p.data().chaoticKarma() == 0, "uncleared");
            SinEngine.karma(p, WRATH, 1099, false);
            SinEngine.update(p, SinData::defeatWrath);
            t.assertTrue(!p.data().hasSkill(ENVY,"hatred") && p.data().chaoticPoints() == 0, "under 1100");
            SinEngine.update(p, d -> d.update(WRATH, PathProgress.NEW.withKarma(1100)));
            t.assertTrue(!p.data().mastered() && p.data().chaoticKarma() == 0, "missing B");
            p.gift(WRATH);
            t.assertTrue(p.data().chaoticKarma() == 450 && p.data().chaoticPoints() == 3
                    && p.data().skillMode(ENVY,"hatred") == SinData.SkillMode.CROSS, "convergence");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="tracks")
    public static void highWater(GameTestHelper t) {
        try (var p = new Build(t, ENVY)) {
            p.master();
            SinEngine.select(p, WRATH);
            p.master();
            for (int i = 0; i < 4; i++) {
                SinEngine.select(p, GREED);
                t.assertTrue(p.data().chaoticKarma() == 0, "sealed pool");
                SinEngine.select(p, i%2 == 0 ? ENVY : WRATH);
                t.assertTrue(p.data().chaoticPoints() == 7 && p.data().chaoticEarned() == 7, "repeat payout");
            }
            SinEngine.karma(p, WRATH, 1200, false);
            t.assertTrue(p.data().chaoticPoints() == 8 && p.data().chaoticKarma() == 1200, "overflow");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="tracks")
    public static void branchDepthAndRefund(GameTestHelper t) {
        try (var p = new Build(t, WRATH)) {
            p.master();
            SinEngine.update(p, d -> d.grantChaotic(4));
            p.learn(ENVY, "hatred");
            t.assertTrue(!SinEngine.unlock(p,ENVY,"chain_shatter"), "depth 2 before 150");
            SinEngine.karma(p, ENVY, 150, false);
            t.assertTrue(!SinEngine.unlock(p, ENVY,"catharsis"), "skip shatter");
            p.learn(ENVY, "chain_shatter");
            t.assertTrue(!SinEngine.unlock(p,ENVY,"catharsis"), "depth 3 before 300");
            SinEngine.karma(p, ENVY, 300, false);
            p.learn(ENVY, "catharsis");
            int points = p.data().chaoticPoints();
            SinEngine.select(p, ENVY);
            p.learn(ENVY, "envy_awakening peering_eye hatred");
            t.assertTrue(p.data().chaoticPoints() == points + 1 && !p.data().chaoticUnlocked().contains("envy:hatred")
                    && !SinEngine.unlock(p,ENVY,"hatred"), "native refund once");
        }
        t.succeed();
    }
    @GameTest(template=EMPTY, batch="tracks")
    public static void forbiddenCore(GameTestHelper t) {
        try (var p = new Build(t, ENVY)) {
            p.master();
            p.learn(ENVY, "envy_awakening peering_eye");
            SinEngine.select(p, GREED);
            p.master();
            for (var id : List.of("envy_awakening", "peering_eye", PathProgress.MIMICRY))
                t.assertTrue(!p.data().hasSkill(ENVY,id) && !SinEngine.equip(p,1,ENVY,id), "restored exclusive " + id);
            for (var id : List.of("wrath_awakening", "blood_furnace", PathProgress.INCARNATE))
                t.assertTrue(!SinEngine.unlock(p,WRATH,id), "bought exclusive " + id);
            t.assertTrue(!SinEngine.equip(p,2,GREED,PathProgress.SOVEREIGNTY), "B in V");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="tracks")
    public static void mixedTimersAndPacket(GameTestHelper t) {
        try (var p = new Build(t, ENVY)) {
            p.master();
            p.mixed(WRATH, "crimson_roar", 1);
            var buf = Unpooled.buffer();
            try {
                var packet = new EquipSkillC2SPayload(4, WRATH, "crimson_roar");
                EquipSkillC2SPayload.CODEC.encode(buf, packet);
                var forged = EquipSkillC2SPayload.CODEC.decode(buf);
                t.assertTrue(forged.equals(packet) && !SinEngine.equip(p, forged.slot(), forged.sourcePath(), forged.skillId())
                        && p.data().binding(4).id().equals(PathProgress.MIMICRY), "replaced ultimate");
            } finally { buf.release(); }
            p.setHealth(4.99f);
            t.assertTrue(!SinEngine.cast(p,1) && p.path(WRATH).cooldowns().isEmpty(), "gate");
            p.setHealth(6);
            t.assertTrue(SinEngine.cast(p,1) && p.getHealth()==2 && Math.abs(WrathState.bloodShield(p)-7)<.01
                    && !WrathState.boiling(p) && WrathState.power(p).attack()==0, "cross burn");
            p.setHealth(20);
            t.assertTrue(SinEngine.equip(p,2,WRATH,"crimson_roar") && !SinEngine.cast(p,2)
                    && p.path(ENVY).cooldowns().isEmpty() && p.path(WRATH).cooldowns().containsKey("crimson_roar"), "CD laundering");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="tracks")
    public static void passiveWithoutSlot(GameTestHelper t) {
        try (var p = new Build(t, WRATH)) {
            SinEngine.karma(p, WRATH, 1100, false);
            p.learn(WRATH,"wrath_awakening blood_furnace blood_cleave hemorrhage_edge execution_verdict");
            var e = p.target();
            p.hit(1); // Consume the awakening strike so the comparison isolates Verdict.
            e.setHealth(50);
            p.hit(10);
            t.assertTrue(Math.abs(50 - e.getHealth() - 14) < .01, "native verdict");
            SinEngine.select(p, GREED);
            p.master();
            e.setHealth(50);
            p.hit(10);
            t.assertTrue(p.data().binding(1)==null && CombatHud.snapshot(p).get(CROSS)==2
                    && Math.abs(50 - e.getHealth() - 11.8) < .01 && p.path(WRATH).karma()==1100, "cross verdict");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="tracks")
    public static void pressureGrowth(GameTestHelper t) {
        try (var p = new Build(t, ENVY)) {
            p.learn(ENVY,"envy_awakening");
            var e = p.target();
            p.hit(10);
            t.assertTrue(Math.abs(EnvyCombat.pressure(p,e)-.6)<.001 && EnvyCombat.essenceUntil(p)>0, "strong target");
            long end = EnvyCombat.essenceUntil(p);
            p.hit(1);
            p.hit(1);
            t.assertTrue(EnvyCombat.essenceUntil(p)==end + 40, "once per 80 ticks");
            SinEngine.select(p, GREED);
            t.assertTrue(EnvyCombat.pressure(p,e)==0 && EnvyCombat.essenceUntil(p)==0, "stale pressure");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="tracks_envy")
    public static void shadowReplay(GameTestHelper t) {
        var p = new Build(t, ENVY);
        p.master();
        p.mixed(WRATH, "blood_cleave", 2);
        var e = p.target();
        t.assertTrue(SinEngine.cast(p,4), "mimic");
        e.invulnerableTime = 0;
        float pre = e.getHealth();
        t.assertTrue(SinEngine.cast(p,2), "mixed cleave");
        float hp = e.getHealth();
        t.runAfterDelay(5, () -> {
            p.step();
            t.assertTrue(e.getHealth()==hp, "early replay");
        });
        t.runAfterDelay(6, () -> {
            try (p) {
                p.step();
                t.assertTrue(Math.abs(hp - e.getHealth() - (pre - hp - (16 + .85 * p.getAttributeValue(Attributes.ATTACK_DAMAGE))) * .4)<.02, "40% of scaled cleave at tick 6");
            }
            t.succeed();
        });
    }

    @GameTest(template=EMPTY, batch="tracks_gold")
    public static void goldJudgment(GameTestHelper t) {
        try (var p = new Build(t, GREED)) {
            p.master();
            p.mixed(WRATH, "crimson_roar", 2);
            var e = p.target();
            double speed = e.getAttributeValue(Attributes.MOVEMENT_SPEED);
            t.assertTrue(SinEngine.cast(p,4) && e.getAttributeValue(Attributes.MOVEMENT_SPEED)<speed, "no field");
            t.assertTrue(SinEngine.cast(p,2) && Math.abs(e.getHealth() - 194) < .001 && !p.serverLevel().getEntitiesOfClass(ItemEntity.class,
                    p.getBoundingBox().inflate(2), i -> i.getItem().is(GreedItems.COIN.get()) && p.getUUID().equals(i.getTarget())).isEmpty(), "wave and coin");
            SinEngine.select(p, ENVY);
            t.assertTrue(Math.abs(e.getAttributeValue(Attributes.MOVEMENT_SPEED)-speed)<.001 && GreedState.goldShield(p)==0,"field cleanup");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="tracks_fire")
    public static void furyRecovery(GameTestHelper t) {
        var p = new Build(t, WRATH);
        p.master();
        p.mixed(ENVY, "pilfer_boon", 1);
        var e = p.target();
        t.assertTrue(SinEngine.cast(p,4) && SinEngine.cast(p,1), "incarnate + pilfer");
        t.assertTrue(EnvyCombat.essenceUntil(p)==0 && p.getAbsorptionAmount()==3 && CombatHud.snapshot(p).get(FURNACE)==Math.round(WrathState.power(p).attack()*10000)/100f,
                "cross loan leaked or peak lost: "+p.getAbsorptionAmount()+"/"+CombatHud.snapshot(p).get(FURNACE));
        long end = p.path(ENVY).cooldowns().get("pilfer_boon");
        float hp = e.getHealth();
        p.hit(30);
        t.assertTrue(hp-e.getHealth() >= 51, "45 melee plus blood wave");
        t.runAfterDelay(3, () -> {
            try (p) {
                for (int i=0;i<3;i++) p.step();
                t.assertTrue(p.path(ENVY).cooldowns().get("pilfer_boon")==end-1, "cross timer did not accelerate");
            }
            t.succeed();
        });
    }

    @GameTest(template=EMPTY, batch="tracks_refund", timeoutTicks=270)
    public static void mimicryRefund(GameTestHelper t) {
        var p = new Build(t, ENVY);
        p.master();
        p.target();
        t.assertTrue(SinEngine.cast(p,4), "mimic");
        p.hit(300);
        long deadline = p.path(ENVY).cooldowns().get(PathProgress.MIMICRY);
        t.runAfterDelay(240, () -> {
            try (p) {
                p.step();
                long now = p.level().getGameTime();
                t.assertTrue(p.path(ENVY).cooldowns().get(PathProgress.MIMICRY) == deadline - Math.round((deadline-now)*.25),
                        "strong kill should refund one quarter of remaining B");
            }
            t.succeed();
        });
    }

    @GameTest(template=EMPTY, batch="tracks_ward", timeoutTicks=270)
    public static void leechExit(GameTestHelper t) {
        var p = new Build(t, WRATH);
        p.master();
        p.target();
        t.assertTrue(SinEngine.cast(p,4), "incarnate");
        float start = p.getHealth();
        p.hit(10);
        float healed = p.getHealth() - start;
        t.assertTrue(healed > 0 && healed < 6, "missing lifesteal");
        t.runAfterDelay(240, () -> {
            try (p) {
                NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.tick.EntityTickEvent.Post(p));
                t.assertTrue(Math.abs(WrathState.bloodShield(p) - healed)<.001, "shield must match actual lifesteal");
            }
            t.succeed();
        });
    }

    @GameTest(template=EMPTY, batch="tracks_combo")
    public static void mixedShellRefund(GameTestHelper t) {
        try (var p = new Build(t, GREED)) {
            p.master();
            p.learn(GREED, "greed_awakening treasure_sense midas_touch");
            p.mixed(WRATH,"blood_cleave",3);
            p.target();
            long now = p.level().getGameTime();
            t.assertTrue(SinEngine.cast(p,2) && SinEngine.cast(p,3), "V into mixed Z");
            int cd = com.sincrown.skill.SkillTrees.get(WRATH).get("blood_cleave").cooldown();
            t.assertTrue(p.path(WRATH).cooldowns().get("blood_cleave")==now+cd-40
                    && !p.path(GREED).cooldowns().containsKey("blood_cleave"), "refund belongs to Wrath");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="tracks")
    public static void unboundReflection(GameTestHelper t) {
        try (var p = new Build(t, GREED)) {
            p.master();
            SinEngine.karma(p, ENVY, 450, false);
            p.learn(ENVY, "envy_phantom rivalry last_reflection");
            t.assertTrue(!p.data().carries(ENVY) && EnvyCombat.reflect(p) && Math.abs(p.getAbsorptionAmount()-2.7)<.001
                    && !EnvyCombat.reflect(p), "unbound reflection shield or cooldown");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="tracks_triple")
    public static void mixedTrinity(GameTestHelper t) {
        try (var p = new Build(t, WRATH)) {
            p.master();
            p.mixed(GREED,"midas_touch",1);
            p.mixed(ENVY,"pilfer_boon",2);
            p.target();
            t.assertTrue(SinEngine.cast(p,1) && CombatHud.snapshot(p).get(PAIR)>0, "mixed pair");
            t.assertTrue(SinEngine.cast(p,2) && CombatHud.snapshot(p).get(TRINITY)>0, "mixed trinity without marks");
        }
        t.succeed();
    }
}
