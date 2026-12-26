package com.sincrown.slumber;

import com.mojang.authlib.GameProfile;
import com.sincrown.sin.SinEngine;
import com.sincrown.sloth.SlothInput;
import com.sincrown.sloth.SlothState;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static com.sincrown.sin.SinType.SLOTH;
import static com.sincrown.slumber.SlumberMob.Action.*;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class DreamMobTests {
    private static final String EMPTY = "bastion/mobs/empty";

    private static final class Walker extends FakePlayer implements AutoCloseable {
        Walker(GameTestHelper t) {
            super(t.getLevel(), new GameProfile(UUID.randomUUID(), "DreamWalker"));
            setPos(t.absolutePos(new BlockPos(1, 12, 1)).getBottomCenter());
            setYRot(0);
            setXRot(0);
            setOnGround(true);
            SinEngine.select(this, SLOTH);
            SinEngine.karma(this, SLOTH, 1100, false);
            for (var node : List.of("sloth_awakening", "inert_poise", "heavy_slump", "sloth_blink", "stasis_veil"))
                t.assertTrue(SinEngine.unlock(this, SLOTH, node), node);
        }
        boolean tap(int slot) {
            return SlothInput.press(this, slot, slot) && SlothInput.release(this, slot, slot, false);
        }
        @Override public void teleportTo(double x, double y, double z) { setPos(x,y,z); }
        @Override public void close() { SlothState.clear(this); discard(); }
    }

    @GameTest(template=EMPTY, batch="keeper_break")
    public static void wakeAndInterrupt(GameTestHelper t) {
        var l = t.getLevel();
        for (boolean skill : List.of(true, false)) try (var p = new Walker(t)) {
            var k = SlumberMob.KEEPER.get().create(l);
            k.setPos(p.position().add(0,0,2));
            k.getAttribute(Attributes.ARMOR).setBaseValue(0);
            k.setNoGravity(true);
            l.addFreshEntity(k);
            try {
                k.tick();
                t.assertTrue(k.getTarget()==null && k.action()==IDLE, "proximity wake");
                var hit = p.damageSources().playerAttack(p);
                k.setInvulnerable(true);
                t.assertTrue(!k.hurt(hit, 4) && k.getTarget()==null, "rejected attack wakes keeper");
                k.setInvulnerable(false);
                t.assertTrue(k.hurt(hit, 4) && k.getTarget()==p, "first hit did not wake");
                k.fight(l, k.getTarget());
                p.getAttribute(Attributes.ATTACK_SPEED).setBaseValue(1);
                k.invulnerableTime = 0;
                t.assertTrue(k.hurt(hit, 4) && k.action()==WINDUP, "slow interrupt");
                k.invulnerableTime = 0;
                if (skill) t.assertTrue(p.tap(1), "tap R not cast");
                else {
                    p.getAttribute(Attributes.ATTACK_SPEED).setBaseValue(1.5);
                    k.hurt(hit, 4);
                }
                t.assertTrue(k.action()==STAGGER, "interrupt missed");
                var hp = k.getHealth();
                k.invulnerableTime = 0;
                k.hurt(k.damageSources().generic(), 5);
                t.assertTrue(Math.abs(hp-k.getHealth()-8)<.001, "exposure multiplier");
                for (int i=1;i<30;i++) k.fight(l,p);
                t.assertTrue(k.action()==STAGGER, "early recovery");
                k.fight(l,p);
                hp = k.getHealth();
                k.invulnerableTime = 0;
                k.hurt(k.damageSources().generic(), 5);
                t.assertTrue(k.action()==IDLE && Math.abs(hp-k.getHealth()-5)<.001, "exposure leaked");
            } finally { k.discard(); }
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="keeper_impact")
    public static void delayedCleave(GameTestHelper t) {
        var l = t.getLevel();
        for (boolean dodge : List.of(false,true)) {
            var k = SlumberMob.KEEPER.get().create(l);
            var target = EntityType.HUSK.create(l);
            try {
                k.setPos(t.absolutePos(new BlockPos(1,12,1)).getBottomCenter());
                target.setPos(k.position().add(0,0,2));
                target.getAttribute(Attributes.ARMOR).setBaseValue(0);
                k.scale(1);
                k.setHealth(64);
                k.scale(6);
                t.assertTrue(Math.abs(k.getHealth()-134.4)<.01 && k.damage()==27, "tier health fraction or attack");
                k.scale(1);
                k.fight(l,target);
                for (int i=1;i<24;i++) k.fight(l,target);
                t.assertTrue(k.action()==WINDUP, "windup <24");
                k.fight(l,target);
                if (dodge) target.setPos(k.position().add(0,0,-2));
                for (int i=1;i<5;i++) k.fight(l,target);
                t.assertTrue(k.action()==SLAM && target.getHealth()==20, "early impact");
                k.fight(l,target);
                t.assertTrue(target.getHealth()==(dodge?20:5), "locked cleave");
            } finally { k.discard(); target.discard(); }
        }
        t.succeed();
    }

    private static List<DreamBubble> shots(VeilDreamweaver w) {
        return w.level().getEntitiesOfClass(DreamBubble.class,w.getBoundingBox().inflate(26),b -> b.getOwner()==w);
    }

    @GameTest(template=EMPTY, batch="weaver_cast")
    public static void weaveAndDispel(GameTestHelper t) {
        var l = t.getLevel();
        var w = SlumberMob.WEAVER.get().create(l);
        try (var p = new Walker(t)) {
            var floor = p.blockPosition().below();
            w.setPos(p.position().add(0,0,4));
            l.addFreshEntity(w);
            try {
                for (int i=0;i<=7;i++) l.setBlockAndUpdate(floor.south(i), Blocks.STONE.defaultBlockState());
                w.fight(l,p);
                for (int i=1;i<15;i++) w.fight(l,p);
                t.assertTrue(w.action()==CAST && w.isNoGravity() && shots(w).isEmpty(), "early volley");
                w.fight(l,p);
                var volley = shots(w);
                t.assertTrue(volley.size()==7 && volley.stream().allMatch(b -> Math.abs(b.getDeltaMovement().length()-.115)<1e-6), "spread speed/count");
                var b = volley.stream().min(java.util.Comparator.comparingDouble(v -> Math.abs(v.getDeltaMovement().x))).orElseThrow();
                p.setPos(p.position().add(.2,0,0));
                b.tick();
                var direction = b.getDeltaMovement();
                t.assertTrue(direction.x>0, "lost walking target");
                var start = p.position();
                t.assertTrue(p.tap(2) && p.position().distanceTo(start)>5, "blink failed");
                b.tick();
                p.setPos(p.position().add(-.1,0,0));
                b.tick();
                t.assertTrue(b.getDeltaMovement().equals(direction), "blink did not permanently break tracking");
                t.assertTrue(p.tap(3) && volley.stream().allMatch(DreamBubble::isRemoved), "tap Z did not intercept");
                for (int i=0;i<54;i++) w.fight(l,p);
                t.assertTrue(w.action()==IDLE && shots(w).isEmpty(), "cast cooldown");
                w.fight(l,p);
                t.assertTrue(w.action()==CAST, "weaver never resumed");
            } finally {
                for (int i=0;i<=7;i++) l.removeBlock(floor.south(i),false);
                shots(w).forEach(DreamBubble::discard);
                w.discard();
            }
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="weaver_damage")
    public static void bubbleImpact(GameTestHelper t) {
        var l = t.getLevel();
        var w = SlumberMob.WEAVER.get().create(l);
        var target = EntityType.HUSK.create(l);
        try {
            w.setPos(t.absolutePos(new BlockPos(1,12,1)).getBottomCenter());
            target.setPos(w.position().add(0,0,3));
            target.getAttribute(Attributes.ARMOR).setBaseValue(0);
            l.addFreshEntity(w);
            l.addFreshEntity(target);
            w.scale(6);
            DreamBubble.volley(l,w,target);
            var b = shots(w).stream().min(java.util.Comparator.comparingDouble(v -> Math.abs(v.getDeltaMovement().x))).orElseThrow();
            for (int i=0;i<35 && !b.isRemoved();i++) b.tick();
            t.assertTrue(b.isRemoved() && target.getHealth()==11, "tier 6 bubble did not deal 9 once");
        } finally { shots(w).forEach(DreamBubble::discard); w.discard(); target.discard(); }
        t.succeed();
    }
}
