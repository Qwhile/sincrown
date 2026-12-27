package com.sincrown.garden;

import com.mojang.authlib.GameProfile;
import com.sincrown.SinCrown;
import com.sincrown.lust.LustSkills;
import com.sincrown.lust.LustState;
import com.sincrown.registry.LustItems;
import com.sincrown.sin.SinEngine;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static com.sincrown.garden.GardenMob.Action.*;
import static com.sincrown.sin.SinType.LUST;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class GardenMobTests {
    private static final String EMPTY = "bastion/mobs/empty";

    private static Vec3 base(GameTestHelper t) { return t.absolutePos(new BlockPos(1, 16, 1)).getBottomCenter(); }
    private static void advance(GardenMob mob, LivingEntity target, int ticks) {
        for (int i = 0; i < ticks; i++) mob.fight((net.minecraft.server.level.ServerLevel)mob.level(), target);
    }

    @GameTest(template=EMPTY, batch="garden_loot")
    public static void gardenLootAndTier(GameTestHelper t) {
        var level = t.getLevel();
        var tag = TagKey.create(Registries.ENTITY_TYPE, SinCrown.id("sin_seed/lust"));
        for (GardenMob mob : List.of(GardenMob.DANCER.get().create(level), GardenMob.SIREN.get().create(level))) {
            try {
                mob.scale(1);
                float hp = mob.getMaxHealth(), attack = mob.damage();
                mob.setHealth(hp / 2);
                mob.scale(6);
                t.assertTrue(Math.abs(mob.getHealth() - 1.05 * hp) < .001 && Math.abs(mob.damage() - 1.8 * attack) < .001, "tier scaling");
                t.assertTrue(mob.getType().is(tag) && !GardenMob.PERFUME.get().is(tag), "lust seed membership");
                var table = level.getServer().reloadableRegistries().getLootTable(mob.getLootTable());
                var params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, base(t))
                        .withParameter(LootContextParams.THIS_ENTITY, mob).withParameter(LootContextParams.DAMAGE_SOURCE, mob.damageSources().generic())
                        .create(LootContextParamSets.ENTITY);
                var drops = table.getRandomItems(params, 1L);
                t.assertTrue(drops.size() == 1 && drops.getFirst().is(mob instanceof PorcelainDancer
                        ? GardenRealm.SILK.get() : LustItems.PETAL.get()), "native material missing");
            } finally { mob.discard(); }
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="garden_dancer")
    public static void threeLockedLunges(GameTestHelper t) {
        var level = t.getLevel();
        var d = GardenMob.DANCER.get().create(level);
        var victim = EntityType.HUSK.create(level);
        try {
            d.setPos(base(t));
            victim.setPos(base(t).add(0, 0, 4));
            victim.getAttribute(Attributes.ARMOR).setBaseValue(0);
            d.fight(level, victim);
            for (int i = 0; i < 3; i++) {
                advance(d, victim, i == 0 ? 15 : 6);
                t.assertTrue(d.action() == CHARGE && d.threadTarget() == victim.getId(), "missing or short red thread");
                d.fight(level, victim);
                float before = victim.getHealth();
                t.assertTrue(d.action() == DASH && d.threadTarget() == 0, "strike telegraph");
                victim.invulnerableTime = 0;
                if (i == 1) victim.setPos(base(t).add(3, 0, 4));
                advance(d, victim, 6);
                t.assertTrue(before - victim.getHealth() == (i == 1 ? 0 : 6), "dash tracking or hit count " + i);
                victim.setPos(base(t).add(0, 0, 4));
            }
            t.assertTrue(d.action() == IDLE && d.cooldown > 0, "fourth stroke");
        } finally { d.discard(); victim.discard(); }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="garden_thread")
    public static void dancerStunAndExposure(GameTestHelper t) {
        var level = t.getLevel();
        var d = GardenMob.DANCER.get().create(level);
        var attacker = EntityType.HUSK.create(level);
        var wall = BlockPos.containing(base(t)).south(2).above();
        var old = level.getBlockState(wall);
        try {
            d.setPos(base(t));
            attacker.setPos(base(t).add(0, 0, 4));
            d.getAttribute(Attributes.ARMOR).setBaseValue(0);
            d.fight(level, attacker);
            var hit = attacker.damageSources().mobAttack(attacker);
            d.setInvulnerable(true);
            t.assertTrue(!d.hurt(hit, 4) && d.action() == CHARGE, "rejected hit interrupted");
            d.setInvulnerable(false);
            float hp = d.getHealth();
            t.assertTrue(d.hurt(hit, 4) && d.action() == STUN && hp - d.getHealth() == 4, "thread break");
            advance(d, null, 39);
            d.invulnerableTime = 0;
            hp = d.getHealth();
            t.assertTrue(d.action() == STUN && d.hurt(hit, 4) && hp - d.getHealth() == 6, "exposure missing");
            d.fight(level, null);
            d.invulnerableTime = 0;
            hp = d.getHealth();
            t.assertTrue(d.action() == IDLE && d.hurt(hit, 4) && hp - d.getHealth() == 4, "stun leaked");
            d.fight(level, attacker);
            level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
            d.fight(level, attacker);
            t.assertTrue(d.action() == STUN, "wall did not cut thread");
        } finally { level.setBlockAndUpdate(wall, old); d.discard(); attacker.discard(); }
        t.succeed();
    }

    private static List<PerfumeBolt> shots(ThornSiren s) {
        return s.level().getEntitiesOfClass(PerfumeBolt.class, s.getBoundingBox().inflate(24), b -> b.getOwner() == s);
    }

    @GameTest(template=EMPTY, batch="garden_siren")
    public static void sirenProjectileAndLockedRing(GameTestHelper t) {
        var l = t.getLevel();
        for (boolean dodge : List.of(false, true)) {
            var s = GardenMob.SIREN.get().create(l);
            var target = EntityType.HUSK.create(l);
            var floor = BlockPos.containing(base(t)).south(6).below();
            var old = l.getBlockState(floor);
            try {
                l.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
                s.setPos(base(t));
                target.setPos(floor.above().getBottomCenter());
                target.getAttribute(Attributes.ARMOR).setBaseValue(0);
                l.addFreshEntity(s);
                l.addFreshEntity(target);
                advance(s, target, 24);
                t.assertTrue(s.casting() && !s.ring() && shots(s).isEmpty(), "early release");
                s.fight(l, target);
                t.assertTrue(shots(s).size() == 1, "bolt missing");
                var shot = shots(s).getFirst();
                for (int i = 0; i < 20 && !shot.isRemoved(); i++) shot.tick();
                t.assertTrue(shot.isRemoved() && target.getHealth() == 13 && target.hasEffect(MobEffects.WEAKNESS), "bolt impact");
                advance(s, target, 34);
                t.assertTrue(s.ring() && s.center().distanceTo(target.position()) < .01, "ring failed to arm");
                if (dodge) target.setPos(target.position().add(3, 0, 0));
                target.invulnerableTime = 0;
                advance(s, target, 24);
                t.assertTrue(!s.casting() && target.getHealth() == (dodge ? 13 : 6)
                        && target.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) != dodge, "snare missed or followed dodge");
                advance(s, target, 34);
                target.setPos(s.position().add(0, 0, 2));
                s.fight(l, target);
                t.assertTrue(s.action() == INTERRUPT && shots(s).isEmpty(), "closing range did not cancel");
            } finally {
                shots(s).forEach(PerfumeBolt::discard);
                s.discard();
                target.discard();
                l.setBlockAndUpdate(floor, old);
            }
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="garden_swap")
    public static void silkSwapOnlyUponSuccess(GameTestHelper t) {
        var level = t.getLevel();
        for (GardenMob mob : List.of(GardenMob.DANCER.get().create(level), GardenMob.SIREN.get().create(level))) {
            var p = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "Gardener")) {
                @Override public void teleportTo(double x, double y, double z) { setPos(x, y, z); }
            };
            var floor = BlockPos.containing(base(t)).below();
            var from = level.getBlockState(floor);
            var to = level.getBlockState(floor.south(5));
            try {
                p.setPos(base(t));
                p.setYRot(0);
                p.setXRot(0);
                mob.setPos(base(t).add(0, 0, 5));
                level.addFreshEntity(mob);
                level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(floor.south(5), Blocks.AIR.defaultBlockState());
                t.assertTrue(SinEngine.select(p, LUST) && SinEngine.unlock(p, LUST, "lust_awakening"), "awakening");
                SinEngine.karma(p, LUST, 1100, false);
                t.assertTrue(SinEngine.unlock(p, LUST, "crimson_bond") && SinEngine.unlock(p, LUST, "silk_step"), "V unlock");
                t.assertTrue(LustState.of(p).mark(mob) != null, "mark");
                mob.fight(level, p);
                LustSkills.cast(p, "silk_step");
                t.assertTrue(p.position().equals(base(t)) && mob.action() == (mob instanceof PorcelainDancer ? CHARGE : CAST),
                        "failed exchange interrupted");
                level.setBlockAndUpdate(floor.south(5), Blocks.STONE.defaultBlockState());
                t.assertTrue(SinEngine.cast(p, 2) && mob.position().equals(base(t)) && p.position().equals(base(t).add(0, 0, 5)), "V swap");
                t.assertTrue(mob.action() == (mob instanceof PorcelainDancer ? STUN : INTERRUPT), "swap did not interrupt");
            } finally {
                LustState.clear(p);
                p.discard();
                mob.discard();
                level.setBlockAndUpdate(floor, from);
                level.setBlockAndUpdate(floor.south(5), to);
            }
        }
        t.succeed();
    }
}
