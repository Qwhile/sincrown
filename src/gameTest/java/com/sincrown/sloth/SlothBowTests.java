package com.sincrown.sloth;

import com.mojang.authlib.GameProfile;
import com.sincrown.sin.SinEngine;
import com.sincrown.registry.SlothItems;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static com.sincrown.sin.SinType.SLOTH;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class SlothBowTests {
    private static final String EMPTY = "bastion/mobs/empty";

    private static final class Shooter extends FakePlayer implements AutoCloseable {
        Shooter(GameTestHelper t) {
            super(t.getLevel(), new GameProfile(UUID.randomUUID(), "BowTester"));
            setPos(t.absolutePos(new BlockPos(1, 8, 1)).getBottomCenter());
            setYRot(0);
            setXRot(0);
            setOnGround(true);
            t.assertTrue(SinEngine.select(this, SLOTH), "select sloth");
            SinEngine.karma(this, SLOTH, 1100, false);
            t.assertTrue(SinEngine.unlock(this, SLOTH, "sloth_awakening"), "awakening");
            setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(SlothItems.BOW.get()));
        }
        ItemStack bow() { return getMainHandItem(); }
        void draw(GameTestHelper t) {
            var result = bow().use(serverLevel(), this, InteractionHand.MAIN_HAND);
            t.assertTrue(result.getResult().consumesAction(), "bow should start drawing");
        }
        void step() { tickCount++; NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(this)); }
        @Override public void close() {
            SlothBow.clearState(this);
            SlothState.clear(this);
            discard();
        }
    }

    private static java.util.List<SlothArrow> arrowsOf(GameTestHelper t, Shooter s) {
        return t.getLevel().getEntitiesOfClass(SlothArrow.class, s.getBoundingBox().inflate(150)).stream()
                .filter(arrow -> arrow.getOwner() == s).toList();
    }

    private static void clearArrows(GameTestHelper t, Shooter s) {
        for (var arrow : arrowsOf(t, s)) arrow.discard();
    }

    @GameTest(template = EMPTY, batch = "sloth_bow")
    public static void drawScheduleCountsAndCooldown(GameTestHelper t) {
        int[] ticks = {0, 23, 24, 38, 39, 53, 54, 68, 69, 83, 84, 98, 99, 100};
        int[] counts = {0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6};
        for (int i = 0; i < ticks.length; i++) t.assertTrue(SlothBow.countForTest(ticks[i]) == counts[i],
                "count at " + ticks[i]);
        try (var s = new Shooter(t)) {
            t.assertTrue(SlothBow.cooldownFor(1) == 15 && SlothBow.cooldownFor(6) == 40, "cooldown formula");
            s.draw(t);
            SlothState.of(s).charge = 40;
            SlothState.of(s).quiet = 0;
            s.step();
            t.assertTrue(Math.abs(SlothState.charge(s) - 40f) < 1e-4, "drawing must freeze Inertia");
            SlothBow.backdateForTest(s, 23);
            s.releaseUsingItem();
            t.assertTrue(arrowsOf(t, s).isEmpty(), "released before 1.2s must not fire");
            t.assertTrue(SlothBow.cooldownLeftForTest(s) == 0, "early release must not start cooldown");

            s.draw(t);
            SlothBow.backdateForTest(s, 24);
            s.releaseUsingItem();
            SlothBow.flushVolleyForTest(s);
            t.assertTrue(arrowsOf(t, s).size() == 1, "1.2s release should fire one arrow, got " + arrowsOf(t, s).size());
            t.assertTrue(SlothBow.cooldownLeftForTest(s) == 15, "one arrow cooldown");
            t.assertTrue(!SlothBow.begin(s, s.bow()), "cooldown must block a new draw");
            s.stopUsingItem();
            clearArrows(t, s);
            SlothBow.clearCooldownForTest(s);

            s.draw(t);
            SlothBow.backdateForTest(s, 100);
            s.step();
            SlothBow.flushVolleyForTest(s);
            var arrows = arrowsOf(t, s);
            t.assertTrue(arrows.size() == 6, "5s draw must auto-fire six arrows, got " + arrows.size());
            t.assertTrue(SlothBow.cooldownLeftForTest(s) == 40, "six arrows cooldown is 2s");
            t.assertTrue(!s.isUsingItem(), "auto-fire ends the use");
            t.assertTrue(!SlothBow.begin(s, s.bow()), "cannot redraw during cooldown");
            clearArrows(t, s);
        }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "sloth_bow")
    public static void volleySpendsInertiaOnceAndIgnoresIFrames(GameTestHelper t) {
        try (var s = new Shooter(t)) {
            var target = EntityType.HUSK.create(t.getLevel());
            target.setPos(t.absolutePos(new BlockPos(1, 8, 6)).getBottomCenter());
            target.setNoAi(true);
            target.setNoGravity(true);
            target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);
            target.getAttribute(Attributes.ARMOR).setBaseValue(0);
            target.setHealth(500);
            t.getLevel().addFreshEntity(target);
            SlothState.of(s).charge = 100;
            s.draw(t);
            SlothBow.backdateForTest(s, 100);
            s.step();
            SlothBow.flushVolleyForTest(s);
            var arrows = arrowsOf(t, s);
            t.assertTrue(arrows.size() == 6, "six arrows for the damage check, got " + arrows.size());

            t.assertTrue(SlothDamage.claimResonance(arrows.get(0), target), "first volley hit claims resonance");
            t.assertTrue(!SlothDamage.claimResonance(arrows.get(1), target), "later arrows share the resonance claim");
            t.assertTrue(!SlothDamage.claimResonance(arrows.get(5), target), "last arrow shares the resonance claim");
            float before = target.getHealth();
            SlothBow.impact(s, arrows.get(0), target);
            float first = before - target.getHealth();
            t.assertTrue(first > 0, "first arrow must hurt");
            t.assertTrue(Math.abs(SlothState.charge(s)) < 1e-4, "first hit spends all Inertia");
            float beforeSecond = target.getHealth();
            SlothBow.impact(s, arrows.get(1), target);
            float second = beforeSecond - target.getHealth();
            t.assertTrue(second > first * 1.04f, "normal target takes +8% exposure after the first hit");
            for (int i = 2; i < 6; i++) {
                float hp = target.getHealth();
                SlothBow.impact(s, arrows.get(i), target);
                t.assertTrue(hp - target.getHealth() > 0, "arrow " + i + " was swallowed");
            }
            t.assertTrue(Math.abs(SlothState.charge(s)) < 1e-4, "later arrows do not spend twice");
            float total = before - target.getHealth();
            t.assertTrue(total > first * 4f, "all six arrows should deal damage, first=" + first + " total=" + total);
            target.discard();
        }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "sloth_bow")
    public static void arrowFlightAndTargetCap(GameTestHelper t) {
        try (var s = new Shooter(t)) {
            var arrow = SlothArrow.fire(SlothBow.ARROW.get(), s, null, new Vec3(0, 0, 1),
                    SlothDamage.bowAttack(0, 0, 0), new int[0]);
            double z0 = arrow.getZ();
            arrow.tick();
            t.assertTrue(Math.abs(arrow.getZ() - z0 - SlothArrow.SPEED) < .02, "arrow speed 0.85");
            for (int i = 0; i < 130 && arrow.isAlive(); i++) arrow.tick();
            t.assertTrue(!arrow.isAlive(), "arrow must expire at the 100 block range");
            arrow.discard();

            var a = husk(t, 0, 4);
            var b = husk(t, 2, 4);
            var c = husk(t, 3, 4);
            var d = husk(t, 5.5, 4);
            var e = husk(t, 1, 6);
            var list = SlothBow.candidatesForTest(s);
            t.assertTrue(list.size() == 3, "candidate cap is three, got " + list.size());
            t.assertTrue(list.contains(a) && list.contains(e) && list.contains(b), "best aim-first ordering");
            t.assertTrue(!list.contains(d) && !list.contains(c), "cone limit and three-target cap");
            for (var mob : List.of(a, b, c, d, e)) mob.discard();
        }
        t.succeed();
    }

    private static Husk husk(GameTestHelper t, double x, double z) {
        var mob = EntityType.HUSK.create(t.getLevel());
        var origin = t.absolutePos(new BlockPos(1, 8, 1));
        mob.setPos(origin.getX() + x, origin.getY(), origin.getZ() + z);
        mob.setNoAi(true);
        mob.setNoGravity(true);
        t.getLevel().addFreshEntity(mob);
        return mob;
    }
}
