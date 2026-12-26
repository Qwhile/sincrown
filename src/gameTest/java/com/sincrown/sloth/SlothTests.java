package com.sincrown.sloth;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import com.sincrown.data.PathProgress;
import com.sincrown.data.SinData;
import com.sincrown.data.SinSlots;
import com.sincrown.gluttony.GluttonyDamage;
import com.sincrown.network.SkillPressC2SPayload;
import com.sincrown.network.SkillReleaseC2SPayload;
import com.sincrown.network.SlothHudPayload;
import com.sincrown.network.SlothFieldPayload;
import com.sincrown.slumber.SlumberRealm;
import net.minecraft.world.effect.MobEffects;
import com.sincrown.registry.SlothItems;
import com.sincrown.sin.SinEngine;
import com.sincrown.sin.SinResonanceManager;
import com.sincrown.skill.SkillTrees;
import io.netty.buffer.Unpooled;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;

import static com.sincrown.data.PathProgress.ETERNAL_SLUMBER;
import static com.sincrown.sin.SinType.ENVY;
import static com.sincrown.sin.SinType.SLOTH;
import static com.sincrown.sloth.SlothState.*;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class SlothTests {
    private static final String EMPTY = "bastion/mobs/empty";
    private static final String[] BRANCHES = ("heavy_slump crushing_inertia lingering_weight "
            + "sloth_blink cloud_drift dream_anchor stasis_veil deferred_pain shared_stillness").split(" ");

    private static final class Sleeper extends FakePlayer implements AutoCloseable {
        private Husk target;

        Sleeper(GameTestHelper t, String... nodes) {
            super(t.getLevel(), new GameProfile(UUID.randomUUID(), "Sleeper"));
            setPos(t.absolutePos(new BlockPos(1, 8, 1)).getBottomCenter());
            setYRot(0);
            setXRot(0);
            setOnGround(true);
            t.assertTrue(SinEngine.select(this, SLOTH), "select sloth");
            SinEngine.karma(this, SLOTH, 1100, false);
            t.assertTrue(SinEngine.unlock(this, SLOTH, "sloth_awakening"), "awakening");
            t.assertTrue(SinEngine.unlock(this, SLOTH, "inert_poise"), "poise");
            for (var id : nodes) t.assertTrue(SinEngine.unlock(this, SLOTH, id), id);
        }
        PathProgress path() { return getData(SinData.PLAYER).paths().get(SLOTH); }
        Husk enemy() {
            target = EntityType.HUSK.create(serverLevel());
            target.setPos(position().add(0, 0, 2));
            target.setNoAi(true);
            target.setNoGravity(true);
            target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);
            target.getAttribute(Attributes.ARMOR).setBaseValue(0);
            target.setHealth(500);
            return target;
        }
        void tap(int slot, int sequence) {
            SlothInput.press(this, slot, sequence);
            SlothInput.release(this, slot, sequence, false);
        }
        void gift() {
            SinEngine.update(this, d -> d.defeatSloth().update(SLOTH, path().grantCapstone(ETERNAL_SLUMBER, 4)));
        }
        void brace(int slot, int sequence, int ticks) {
            if (!SlothInput.press(this, slot, sequence)) throw new AssertionError("rejected hold " + slot);
            var s = of(this);
            s.hold = new SlothInput.Hold(slot, sequence, s.hold.id(), now(this)-ticks, null);
            SlothInput.tick(this);
        }
        void step() {
            tickCount++;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(this));
        }
        @Override public void teleportTo(double x, double y, double z) { setPos(x, y, z); }
        @Override public void close() {
            if (target != null) target.discard();
            SlothState.clear(this);
            discard();
        }
    }

    @GameTest(template=EMPTY, batch="sloth")
    public static void rangedAttribution(GameTestHelper t) {
        try (var p = new Sleeper(t)) {
            var enemy = p.enemy();
            var arrow = EntityType.ARROW.create(t.getLevel());
            var other = EntityType.ARROW.create(t.getLevel());
            arrow.setOwner(p);
            other.setOwner(p);
            of(p).charge = 80;
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BOW));
            SlothDamage.launch(p, arrow, new Object());
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
            enemy.hurt(p.damageSources().arrow(other, p), 4);
            near(t, charge(p), 80, "unmarked projectile spent charge");
            enemy.invulnerableTime = 0;
            enemy.hurt(p.damageSources().arrow(arrow, p), 4);
            near(t, charge(p), 0, "weapon switch lost main hand attribution");
            of(p).charge = 17;
            enemy.invulnerableTime = 0;
            enemy.hurt(p.damageSources().arrow(arrow, p), 4);
            near(t, charge(p), 17, "piercing double spend");
            SlothDamage.launch(p, other, new Object());
            SlothState.clear(p);
            of(p).charge = 41;
            enemy.invulnerableTime = 0;
            enemy.hurt(p.damageSources().arrow(other, p), 4);
            near(t, charge(p), 41, "old projectile consumed fresh state");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="sloth_finale")
    public static void expiryUsesRealLoss(GameTestHelper t) {
        try (var p = new Sleeper(t)) {
            var target = p.enemy();
            t.getLevel().addFreshEntity(target);
            SinEngine.update(p, d -> d.defeatSloth().update(SLOTH, p.path().grantCapstone(ETERNAL_SLUMBER, 4)));
            of(p).charge = 100;
            p.tap(4, 1);
            target.hurt(p.damageSources().playerAttack(p), 3);
            near(t, charge(p), 50, "ultimate rebate");
            target.setHealth(5);
            of(p).ultimateUntil = now(p);
            p.step();
            t.assertTrue(!target.isAlive() && !ultimate(p), "final blast failed");
            near(t, shield(p), 1, "overkill inflated the ward");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="sloth_domain")
    public static void movingFieldAndDetonation(GameTestHelper t) {
        var shot = EntityType.ARROW.create(t.getLevel());
        try (var p = new Sleeper(t)) {
            p.gift();
            var enemy = p.enemy();
            t.getLevel().addFreshEntity(enemy);
            shot.setOwner(enemy);
            shot.setPos(enemy.position().add(0, 1, 0));
            shot.setDeltaMovement(0, 0, -2);
            t.getLevel().addFreshEntity(shot);
            p.tap(4, 1);
            long cooldown = p.path().cooldowns().get(ETERNAL_SLUMBER);
            t.assertTrue(of(p).radius == 9 && of(p).ultimateUntil == now(p)+240, "tap radius / duration");
            t.assertTrue(enemy.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) && enemy.hasEffect(MobEffects.WEAKNESS), "no suppression");
            t.assertTrue(!shot.isRemoved() && shot.getDeltaMovement().z < 0 && shot.getDeltaMovement().length() < .2, "shot deleted or not slowed");
            enemy.hurt(p.damageSources().playerAttack(p), 10);
            near(t, of(p).echo, 10, "lost real damage echo");
            enemy.getAttribute(Attributes.ARMOR).setBaseValue(20);
            float before = enemy.getHealth();
            t.assertTrue(!SlothInput.press(p, 4, 1) && SlothInput.press(p, 4, 2), "replay / early collapse");
            // At this impact vanilla armor absorbs 4/25. Only 40% of that reduction survives.
            float expected = (28+1.8f+2)*1.4f*(1-.16f*.4f);
            near(t, before-enemy.getHealth(), expected, "finale did not pierce 60% of armor");
            near(t, shield(p), .2f*expected, "finale shield conversion");
            t.assertTrue(!ultimate(p) && !SlothInput.release(p, 4, 2, false) && !SlothInput.press(p, 4, 3)
                    && p.path().cooldowns().get(ETERNAL_SLUMBER) == cooldown, "recast or cooldown reset");
        } finally { shot.discard(); }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="sloth_boss_field")
    public static void fieldBossFallback(GameTestHelper t) {
        var boss = EntityType.WITHER.create(t.getLevel());
        try (var p = new Sleeper(t)) {
            p.gift();
            boss.setPos(p.position().add(0,0,10));
            boss.getAttribute(Attributes.ARMOR).setBaseValue(0);
            p.brace(4, 1, 35);
            t.assertTrue(SlothInput.release(p, 4, 1, false) && of(p).radius == 11, "full domain");
            near(t, of(p).budget, 100, "opening budget");
            float hp = boss.getHealth();
            boss.hurt(p.damageSources().playerAttack(p), 10);
            near(t, hp-boss.getHealth(), 13.5f, "boss exposure");
            near(t, SlothDamage.guard(p, p.damageSources().mobAttack(boss), 10, 10), 8, "boss guard");
            p.setPos(p.position().add(0,0,-4));
            boss.invulnerableTime = 0;
            hp = boss.getHealth();
            boss.hurt(p.damageSources().playerAttack(p), 10);
            near(t, hp-boss.getHealth(), 10, "exposure outlived the moving field");
        } finally { boss.discard(); }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="sloth_team_field")
    public static void fieldTeamGuardAndWard(GameTestHelper t) {
        var level = t.getLevel();
        var board = level.getScoreboard();
        var team = board.addPlayerTeam("fieldTest");
        var boss = EntityType.WITHER.create(level);
        var ally = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "ClockFriend"));
        try (var p = new Sleeper(t)) {
            try {
                p.gift();
                board.addPlayerToTeam(p.getScoreboardName(), team);
                board.addPlayerToTeam(ally.getScoreboardName(), team);
                level.addNewPlayer(p);
                ally.setPos(p.position().add(3,0,0));
                level.addNewPlayer(ally);
                level.addFreshEntity(p.enemy());
                p.tap(4, 1);
                var source = p.damageSources().mobAttack(boss);
                near(t, SlothDamage.guard(ally, source, 10, 10), 8, "team reduction");
                ally.setPos(p.position().add(10,0,0));
                near(t, SlothDamage.guard(ally, source, 10, 10), 10, "ally left domain");
                ally.setPos(p.position().add(3,0,0));
                p.tap(4, 2);
                t.assertTrue(shield(p) > 0 && !ally.hasEffect(MobEffects.WEAKNESS), "friendly suppression");
                near(t, shield(ally), shield(p)/2, "team ward");
            } finally {
                level.removePlayerImmediately(ally, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
                level.removePlayerImmediately(p, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
            }
        } finally {
            boss.discard();
            board.removePlayerTeam(team);
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="sloth")
    public static void markRequiresRest(GameTestHelper t) {
        try (var p = new Sleeper(t)) {
            SinEngine.select(p, ENVY);
            var slots = CuriosApi.getCuriosInventory(p).orElseThrow().getStacksHandler(SinSlots.MARK).orElseThrow().getStacks();
            slots.setStackInSlot(0, new ItemStack(SlothItems.MARK.get()));
            for (int i = 0; i < 59; i++) p.step();
            t.assertTrue(!of(p).markReady, "mark primed early");
            p.step();
            t.assertTrue(of(p).markReady, "no mark after rest");
            var target = p.enemy();
            target.hurt(p.damageSources().playerAttack(p), 2);
            near(t, target.getHealth(), 492.75f, "wrong mark damage");
            target.invulnerableTime = 0;
            target.hurt(p.damageSources().playerAttack(p), 2);
            near(t, target.getHealth(), 490.75f, "mark repeated");
        }
        t.succeed();
    }

    private static void near(GameTestHelper t, float actual, float expected, String label) {
        t.assertTrue(Math.abs(actual - expected) < .001f, label + ": expected " + expected + ", got " + actual);
    }

    @GameTest(template=EMPTY, batch="sloth")
    public static void curveAndOverflow(GameTestHelper t) {
        near(t, SlothPower.curve(0), 0, "empty");
        near(t, SlothPower.curve(50), .35f, "half");
        near(t, SlothPower.curve(75), .95f, "three quarters");
        near(t, SlothPower.curve(90), 1.64f, "high");
        near(t, SlothPower.curve(100), 2.3f, "peak");
        near(t, SlothPower.curve(-1), 0, "lower clamp");
        near(t, SlothPower.curve(101), 2.3f, "upper clamp");
        near(t, SlothPower.damage("heavy_slump", false, 10, 0, 1), 21, "tap");
        near(t, SlothPower.damage("heavy_slump", true, 10, 0, 1), 33.5f, "slam");
        near(t, SlothPower.damage("stasis_veil", true, 10, 0, 1), 27, "counter");
        near(t, SlothPower.damage("sloth_blink", true, 10, 0, 1), 25, "impact");
        float last = 0;
        for (int q = 1; q <= 100; q++) {
            float next = SlothPower.curve(q);
            t.assertTrue(next >= last, "curve dropped at " + q);
            last = next;
        }
        near(t, SlothPower.refund(80, 20, 20, 1), 0, "no excess");
        near(t, SlothPower.refund(80, 20, 22, 1), 0, "negative excess");
        near(t, SlothPower.refund(80, 0, 0, 0), 0, "zero denominator");
        near(t, SlothPower.refund(80, 20, 0, 1), 0, "zero loss refund");
        near(t, SlothPower.refund(0, 20, 10, 1), 0, "nothing spent");
        near(t, SlothPower.refund(80, 20, 10, 0), 16, "base refund");
        near(t, SlothPower.refund(80, 20, 10, .5f), 19, "partial enhancement");
        near(t, SlothPower.refund(80, 20, 10, 1), 22, "enhanced refund");
        near(t, SlothPower.refund(80, 100, 1, 1), 32, "40% of spent cap");
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="sloth")
    public static void directHitAndKarmaThreshold(GameTestHelper t) {
        for (float q : new float[]{59.9f, 60, 100}) {
            try (var p = new Sleeper(t)) {
                var mob = p.enemy();
                of(p).charge = q;
                float hp = mob.getHealth();
                mob.hurt(p.damageSources().playerAttack(p), 10);
                t.assertTrue(hp - mob.getHealth() > 10, "no direct bonus at " + q);
                near(t, charge(p), 0, "nonlethal spend at " + q);
                t.assertTrue(q < 60 ? p.path().karma() == 1100 : p.path().karma() > 1100, "karma at " + q);
            }
        }
        try (var p = new Sleeper(t, "heavy_slump", "crushing_inertia", "lingering_weight")) {
            var mob = p.enemy();
            mob.setHealth(1);
            of(p).charge = 100;
            mob.hurt(p.damageSources().playerAttack(p), 20);
            t.assertTrue(!mob.isAlive(), "overkill did not land");
            near(t, charge(p), 40, "overkill refund");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="sloth")
    public static void secondaryDamageDoesNotSpend(GameTestHelper t) {
        try (var p = new Sleeper(t)) {
            var mob = p.enemy();
            of(p).charge = 90;
            SinResonanceManager.pierce(p, mob, 4);
            t.assertTrue(mob.getHealth() < 500, "reaction missed");
            near(t, charge(p), 90, "reaction spent charge");
            var acid = new DamageSource(p.registryAccess().holderOrThrow(GluttonyDamage.ACID), p);
            for (var src : java.util.List.of(acid, p.damageSources().thorns(p))) {
                mob.invulnerableTime = 0;
                float hp = mob.getHealth();
                mob.hurt(src, 4);
                t.assertTrue(mob.getHealth() < hp, "damage did not land: " + src);
                near(t, charge(p), 90, "secondary spend: " + src);
            }
            t.assertTrue(p.path().karma() == 1100, "secondary income");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="sloth")
    public static void absorptionAndZeroLoss(GameTestHelper t) {
        try (var p = new Sleeper(t)) {
            var mob = p.enemy();
            mob.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(100);
            mob.setAbsorptionAmount(100);
            of(p).charge = 90;
            mob.hurt(p.damageSources().playerAttack(p), 4);
            t.assertTrue(mob.getHealth() == 500 && mob.getAbsorptionAmount() < 100, "hit was not fully absorbed");
            near(t, charge(p), 0, "absorption loss is real damage, not excess");
            t.assertTrue(p.path().karma() == 1103, "absorbed high hit");
            of(p).charge = 90;
            float shield = mob.getAbsorptionAmount();
            mob.hurt(p.damageSources().playerAttack(p), 1);
            near(t, mob.getAbsorptionAmount(), shield, "invulnerability frame did not block");
            near(t, charge(p), 90, "zero loss spent charge");
            t.assertTrue(p.path().karma() == 1103, "zero loss paid karma");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="sloth")
    public static void oneSpendPerSweep(GameTestHelper t) {
        var second = EntityType.HUSK.create(t.getLevel());
        try (var p = new Sleeper(t, "heavy_slump", "crushing_inertia", "lingering_weight")) {
            var first = p.enemy();
            first.setHealth(1);
            second.setPos(first.position().add(1, 0, 0));
            of(p).charge = 100;
            var source = p.damageSources().playerAttack(p);
            first.hurt(source, 20);
            float refund = charge(p);
            int karma = p.path().karma();
            t.assertTrue(!first.isAlive() && refund > 0 && refund <= 40, "first hit did not refund");
            float hp = second.getHealth();
            second.hurt(source, 2);
            t.assertTrue(second.getHealth() < hp, "sweep missed second target");
            near(t, charge(p), refund, "same-source sweep spent the refund");
            t.assertTrue(p.path().karma() == karma, "sweep duplicated karma");
        } finally { second.discard(); }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="sloth_hold", timeoutTicks=85)
    public static void stillnessSprintAndCloud(GameTestHelper t) {
        var p = new Sleeper(t);
        of(p).charge = 20;
        for (int i = 1; i <= 60; i++) {
            int tick = i;
            t.runAfterDelay(tick, () -> {
                try {
                    float before = charge(p);
                    if (tick > 40) {
                        p.setSprinting(true);
                        p.setDeltaMovement(0, 0, .28);
                        p.setPos(p.position().add(0, 0, .28));
                        p.setOnGround(true);
                        if (tick == 51) cloud(p, 20);
                    }
                    p.step();
                    if (tick == 39) t.assertTrue(charge(p) > 20 && shield(p) == 0, "stillness gain or early shield");
                    if (tick == 40) {
                        near(t, charge(p), 44, "stationary gain over two seconds");
                        t.assertTrue(shield(p) > 0, "missing inert poise shield");
                    }
                    if (tick > 40 && tick <= 50) near(t, charge(p), before - .8f, "sprint drain at " + tick);
                    if (tick > 50) t.assertTrue(charge(p) >= before, "cloud did not protect at " + tick);
                    if (tick == 60) t.succeed();
                } finally { if (tick == 60) p.close(); }
            });
        }
    }

    @GameTest(template=EMPTY, batch="sloth_target")
    public static void targetedTapIsAtomic(GameTestHelper t) {
        try (var p = new Sleeper(t, "heavy_slump")) {
            of(p).charge = 80;
            p.tap(1, 1);
            near(t, charge(p), 80, "no target cost");
            t.assertTrue(p.path().cooldowns().isEmpty(), "no target committed cooldown");
            var mob = p.enemy();
            t.getLevel().addFreshEntity(mob);
            t.assertTrue(!SlothInput.press(p, 1, 1), "replayed R sequence");
            p.tap(1, 2);
            t.assertTrue(mob.getHealth() < 500 && p.path().cooldowns().containsKey("heavy_slump"), "R missed");
            near(t, charge(p), 48, "R spent more than once");
            mob.invulnerableTime = 0;
            float hp = mob.getHealth();
            p.tap(1, 3);
            near(t, mob.getHealth(), hp, "R ignored cooldown");
            near(t, charge(p), 48, "cooldown cost");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="sloth_blink")
    public static void blinkTap(GameTestHelper t) {
        try (var p = new Sleeper(t, "sloth_blink")) {
            var start = p.position();
            var floor = p.blockPosition().below();
            var level = t.getLevel();
            var saved = new BlockState[16];
            for (int i = 0; i < saved.length; i++) saved[i] = level.getBlockState(floor.south(i));
            try {
                for (int i = 0; i < saved.length; i++) level.setBlockAndUpdate(floor.south(i), Blocks.STONE.defaultBlockState());
                of(p).charge = 80;
                var wall = floor.south().above();
                var prior = level.getBlockState(wall);
                try {
                    level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
                    p.tap(2, 1);
                    t.assertTrue(p.position().equals(start) && p.path().cooldowns().isEmpty(), "blink crossed wall or paid");
                    near(t, charge(p), 80, "blocked blink cost");
                } finally { level.setBlockAndUpdate(wall, prior); }
                p.setXRot(8);
                p.tap(2, 2);
                t.assertTrue(p.getZ() > start.z && !p.isInWall() && p.path().cooldowns().containsKey("sloth_blink"), "V landing");
                near(t, charge(p), 60, "V cost");
            } finally {
                for (int i = 0; i < saved.length; i++) level.setBlockAndUpdate(floor.south(i), saved[i]);
            }
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="sloth_bridge")
    public static void blinkAcrossGap(GameTestHelper t) {
        var level = t.getLevel();
        var origin = EntityType.HUSK.create(level);
        var saved = new java.util.HashMap<BlockPos, BlockState>();
        try (var p = new Sleeper(t, "sloth_blink", "cloud_drift", "dream_anchor")) {
            var start = p.position();
            var platform = p.blockPosition().south(16).above(3);
            saved.put(platform, level.getBlockState(platform));
            level.setBlockAndUpdate(platform, Blocks.STONE.defaultBlockState());
            p.setXRot(-7);
            // A full-height wall must stop the cast before payment.
            var wall = p.blockPosition().south(4);
            for (int i=0; i<7; i++) {
                saved.put(wall.above(i), level.getBlockState(wall.above(i)));
                level.setBlockAndUpdate(wall.above(i), Blocks.STONE.defaultBlockState());
            }
            p.brace(2, 1, 10);
            t.assertTrue(!SlothInput.release(p, 2, 1, false) && p.path().cooldowns().isEmpty()
                    && p.position().equals(start), "held blink crossed wall or charged");
            for (int i=0; i<7; i++) level.setBlockAndUpdate(wall.above(i), saved.get(wall.above(i)));
            of(p).lockUntil = 0;
            var destination = platform.above().getBottomCenter();
            origin.setPos(start.add(0,0,2));
            level.addFreshEntity(origin);
            var landing = p.enemy();
            landing.setPos(destination.add(0,0,2));
            level.addFreshEntity(landing);
            var node = SkillTrees.get(SLOTH).get("sloth_blink");
            t.assertTrue(p.path().cooldown(node, false) == 120 && PathProgress.NEW.cooldown(node, true) == 120
                    && p.path().withKarma(Integer.MAX_VALUE).cooldown(node, true) == 66, "karma cooldown limits");
            p.brace(2, 2, 10);
            t.assertTrue(SlothInput.release(p, 2, 2, false) && p.position().distanceTo(destination) < .01, "raised island landing");
            t.assertTrue(p.path().cooldowns().get("sloth_blink") == now(p)+91 && shield(p) > 0
                    && of(p).anchorUntil > now(p), "effective cooldown / dream anchor");
            t.assertTrue(origin.getHealth() == origin.getMaxHealth() && !origin.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "origin impact");
            t.assertTrue(landing.getHealth() < 500 && landing.getDeltaMovement().z > 0
                    && landing.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "missing landing blast / knockback");
        } finally {
            origin.discard();
            saved.forEach(level::setBlockAndUpdate);
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="sloth")
    public static void releaseMustMatchPress(GameTestHelper t) {
        try (var p = new Sleeper(t, "stasis_veil")) {
            of(p).charge = 80;
            SlothInput.release(p, 3, 1, false);
            SlothInput.press(p, 3, 2);
            SlothInput.release(p, 3, 1, false);
            SlothInput.release(p, 2, 2, false);
            t.assertTrue(p.path().cooldowns().isEmpty() && !stance(p), "orphan or mismatched release");
            near(t, charge(p), 80, "unmatched release cost");
            SlothInput.release(p, 3, 2, false);
            near(t, charge(p), 48, "Z cost");
            t.assertTrue(p.path().cooldowns().containsKey("stasis_veil") && shield(p) > 0, "Z shield");
            SlothInput.release(p, 3, 2, false);
            near(t, charge(p), 48, "duplicate release");
            SinEngine.select(p, ENVY);
            t.assertTrue(charge(p) == 0 && shield(p) == 0 && reduction(p) == 0, "path switch leaked defenses");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="sloth_hold", timeoutTicks=65)
    public static void stanceAndAutomaticRelease(GameTestHelper t) {
        var p = new Sleeper(t, "stasis_veil");
        of(p).charge = 80;
        SlothInput.press(p, 3, 1);
        // The player is not added to the level. Dispatch exactly one post-tick per real server tick.
        for (int i = 1; i <= 40; i++) {
            int held = i;
            t.runAfterDelay(held, () -> {
                try {
                    p.step();
                    if (held < 40) {
                        t.assertTrue(stance(p) == (held >= 5) && p.path().cooldowns().isEmpty(), "stance at tick " + held);
                        near(t, charge(p), 80, "priming leaked into real meter at " + held);
                        if (held == 39) {
                            t.assertTrue(!SinEngine.cast(p, 3), "legacy cast bypassed held input");
                            near(t, effective(p), 100, "full priming");
                            t.assertTrue(reduction(p) > 0 && reduction(p) < 1, "stance guard");
                        }
                    } else {
                        t.assertTrue(!stance(p) && p.path().cooldowns().containsKey("stasis_veil"), "missing automatic Z");
                        float remaining = charge(p);
                        SlothInput.release(p, 3, 1, false);
                        near(t, charge(p), remaining, "late release spent again");
                        t.succeed();
                    }
                } finally { if (held == 40) p.close(); }
            });
        }
    }

    @GameTest(template=EMPTY, batch="sloth_hold", timeoutTicks=55)
    public static void cancellationLockout(GameTestHelper t) {
        var p = new Sleeper(t, "stasis_veil");
        of(p).charge = 80;
        SlothInput.press(p, 3, 1);
        for (int i = 1; i <= 30; i++) {
            int tick = i;
            t.runAfterDelay(tick, () -> {
                try {
                    p.step();
                    if (tick == 5) {
                        t.assertTrue(stance(p), "cancel before stance");
                        float before = charge(p);
                        SlothInput.release(p, 3, 1, true);
                        near(t, charge(p), before, "cancel cost");
                        t.assertTrue(!stance(p) && p.path().cooldowns().isEmpty(), "cancel cast Z");
                        near(t, effective(p), charge(p), "cancel left priming");
                        t.assertTrue(!SlothInput.press(p, 3, 2), "immediate re-entry after cancel");
                    } else if (tick < 25) {
                        t.assertTrue(!stance(p), "re-entered stance at " + tick);
                        if (tick == 24) t.assertTrue(!SlothInput.press(p, 3, 3), "lockout ended at 19 ticks");
                    } else if (tick == 25) {
                        t.assertTrue(SlothInput.press(p, 3, 4), "lockout exceeded 20 ticks");
                    } else if (tick == 30) {
                        t.assertTrue(stance(p) && p.path().cooldowns().isEmpty(), "lockout did not expire");
                        SinEngine.select(p, ENVY);
                        t.assertTrue(!SlothInput.release(p, 3, 4, false) && !stance(p)
                                && p.path().cooldowns().isEmpty(), "stale cast after path change");
                        t.succeed();
                    }
                } finally { if (tick == 30) p.close(); }
            });
        }
    }

    @GameTest(template=EMPTY, batch="sloth")
    public static void personalGiftAndLegacySave(GameTestHelper t) {
        try (var p = new Sleeper(t, BRANCHES)) {
            t.assertTrue(SkillTrees.get(SLOTH).size() == 12 && !SinEngine.unlock(p, SLOTH, ETERNAL_SLUMBER), "early B purchase");
            var tree = p.path();
            var gift = tree.grantCapstone(ETERNAL_SLUMBER, 4);
            SinEngine.update(p, d -> d.update(SLOTH, gift));
            t.assertTrue(!SinEngine.cast(p, 4) && !ultimate(p), "gift bypassed personal clear");
            SinEngine.update(p, d -> d.defeatSloth().update(SLOTH, tree));
            t.assertTrue(!SinEngine.unlock(p, SLOTH, ETERNAL_SLUMBER) && !SinEngine.cast(p, 4), "clear bypassed gift");
            var paid = new java.util.HashMap<>(gift.unlocked());
            paid.put(ETERNAL_SLUMBER, 1);
            var forged = new PathProgress(tree.karma(), 0, tree.earned(), paid, tree.cooldowns(), gift.activeSlots());
            SinEngine.update(p, d -> d.update(SLOTH, forged));
            t.assertTrue(!p.getData(SinData.PLAYER).mastered() && !SinEngine.cast(p, 4), "paid B treated as gift");
            SinEngine.update(p, d -> d.update(SLOTH, gift));
            var data = p.getData(SinData.PLAYER);
            t.assertTrue(data.mastered() && data.rank(SLOTH) == 4 && gift.points() == tree.points()
                    && gift.reset().hasGift(ETERNAL_SLUMBER), "free gift / respec");
            var json = SinData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow().getAsJsonObject();
            t.assertTrue(SinData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow().equals(data), "save round trip");
            json.remove("sloth_cleared");
            var old = SinData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
            t.assertTrue(!old.cleared(SLOTH) && old.rank(SLOTH) == 3 && !old.mastered(), "legacy save granted B");
            of(p).charge = 80;
            p.tap(4, 1);
            t.assertTrue(ultimate(p) && p.path().cooldowns().containsKey(ETERNAL_SLUMBER), "B not active");
            near(t, charge(p), 80, "B tap charged real meter");
            t.assertTrue(effective(p) >= charge(p), "B reduced effective meter");
            SinEngine.select(p, ENVY);
            t.assertTrue(!ultimate(p) && charge(p) == 0, "ultimate survived path change");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="sloth")
    public static void lowKarmaGiftAfterReset(GameTestHelper t) {
        try (var p = new Sleeper(t)) {
            SinEngine.karma(p, SLOTH, 0, false);
            SinEngine.update(p, d -> d.defeatSloth().update(SLOTH,
                    d.paths().get(SLOTH).grantCapstone(ETERNAL_SLUMBER, 4).reset()));
            var data = p.getData(SinData.PLAYER);
            t.assertTrue(data.rank(SLOTH) == 4 && !data.mastered() && p.path().karma() == 0
                    && p.path().hasGift(ETERNAL_SLUMBER) && p.path().unlocked().size() == 1, "low karma gift lost or mastered");
            p.tap(4, 1);
            t.assertTrue(ultimate(p) && p.path().cooldowns().containsKey(ETERNAL_SLUMBER), "gift required branch purchases or karma");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="sloth_hammer")
    public static void hammerAndCurios(GameTestHelper t) {
        try (var p = new Sleeper(t)) {
            var inventory = CuriosApi.getCuriosInventory(p).orElseThrow();
            inventory.getStacksHandler(SinSlots.RELIC).orElseThrow().getStacks().setStackInSlot(0, new ItemStack(SlothItems.CROWN.get()));
            inventory.getStacksHandler(SinSlots.MARK).orElseThrow().getStacks().setStackInSlot(0, new ItemStack(SlothItems.MARK.get()));
            t.assertTrue(SlothItems.relic(p) && SlothItems.mark(p), "inactive Curios slots");
            var level = t.getLevel();
            var input = new SmithingRecipeInput(new ItemStack(SlumberRealm.CRYSTAL.get()), new ItemStack(SlothItems.HAMMER.get()),
                    new ItemStack(Items.AMETHYST_SHARD));
            var stack = level.getRecipeManager().getRecipeFor(RecipeType.SMITHING, input, level).orElseThrow().value()
                    .assemble(input, level.registryAccess());
            t.assertTrue(stack.is(SlothItems.HAMMER.get()) && stack.getOrDefault(SlothItems.ENERGY.get(), 0) == 100, "forge energy");
            p.setItemInHand(InteractionHand.MAIN_HAND, stack);
            of(p).charge = 80;
            var mob = p.enemy();
            t.getLevel().addFreshEntity(mob);
            t.assertTrue(!SlothInput.beginHammer(p, stack) && !p.isUsingItem() && p.path().cooldowns().isEmpty()
                    && stack.getOrDefault(SlothItems.ENERGY.get(), 0) == 100, "hammer bypassed locked R");
            t.assertTrue(SinEngine.unlock(p, SLOTH, "heavy_slump"), "unlock hammer R");
            stack.use(level, p, InteractionHand.MAIN_HAND);
            t.assertTrue(p.isUsingItem(), "start hammer");
            p.releaseUsingItem();
            int energy = stack.getOrDefault(SlothItems.ENERGY.get(), -1);
            t.assertTrue(energy == 90 && mob.getHealth() < 500, "hammer hit / energy: " + energy);
            t.assertTrue(p.path().cooldowns().getOrDefault("heavy_slump", 0L) > level.getGameTime()
                    && !SinEngine.cast(p, 1), "hammer did not commit R cooldown");
            SlothInput.releaseHammer(p, stack);
            t.assertTrue(stack.getOrDefault(SlothItems.ENERGY.get(), -1) == energy, "duplicate hammer release");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="sloth_energy")
    public static void hammerCombatAndRest(GameTestHelper t) {
        try (var p = new Sleeper(t, "stasis_veil")) {
            var stack = new ItemStack(SlothItems.HAMMER.get());
            stack.set(SlothItems.ENERGY.get(), 0);
            p.setItemInHand(InteractionHand.MAIN_HAND, stack);
            var enemy = p.enemy();
            t.getLevel().addFreshEntity(enemy);
            of(p).charge = 60;
            enemy.hurt(p.damageSources().playerAttack(p), 2);
            near(t, stack.get(SlothItems.ENERGY.get()), 10, "high charge hit");
            p.brace(3, 1, 6);
            SlothDamage.guard(p, p.damageSources().mobAttack(enemy), 4, 4);
            t.assertTrue(SlothInput.release(p, 3, 1, false), "counter release");
            near(t, stack.get(SlothItems.ENERGY.get()), 28, "counter hit");
            enemy.invulnerableTime = 0;
            enemy.setHealth(1);
            of(p).charge = 100;
            enemy.hurt(p.damageSources().playerAttack(p), 3);
            near(t, stack.get(SlothItems.ENERGY.get()), 53, "full hit plus kill");
            of(p).charge = 100;
            of(p).quiet = 0;
            for (int i=0; i<20; i++) p.step();
            near(t, stack.get(SlothItems.ENERGY.get()), 58, "rest at full");
            stack.set(SlothItems.ENERGY.get(), 99);
            for (int i=0; i<10; i++) p.step();
            near(t, stack.get(SlothItems.ENERGY.get()), 100, "overflow cap");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="sloth")
    public static void intentAndHudProtocol(GameTestHelper t) {
        var press = new SkillPressC2SPayload(3, 65537);
        var release = new SkillReleaseC2SPayload(3, 65537, true);
        var hud = new SlothHudPayload(5000000000L, 31.5f, 75, true, 3, 39, .35f, 8.5f,
                5000000123L, 12.5f, 65539, true, 11, 87, 56.25f, 1.2f);
        var field = new SlothFieldPayload(135791, 11, 217);
        var buf = Unpooled.buffer();
        try {
            SkillPressC2SPayload.CODEC.encode(buf, press);
            SkillReleaseC2SPayload.CODEC.encode(buf, release);
            SlothFieldPayload.CODEC.encode(buf, field);
            SlothHudPayload.CODEC.encode(buf, hud);
            t.assertTrue(press.equals(SkillPressC2SPayload.CODEC.decode(buf)), "press sequence");
            t.assertTrue(release.equals(SkillReleaseC2SPayload.CODEC.decode(buf)), "release cancel");
            t.assertTrue(field.equals(SlothFieldPayload.CODEC.decode(buf)), "tracking field round trip");
            t.assertTrue(hud.equals(SlothHudPayload.CODEC.decode(buf)) && !buf.isReadable(), "HUD round trip");
        } finally { buf.release(); }
        t.succeed();
    }
}
