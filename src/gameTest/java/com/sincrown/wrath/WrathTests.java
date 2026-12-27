package com.sincrown.wrath;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import com.sincrown.data.PathProgress;
import com.sincrown.data.SinData;
import com.sincrown.data.SinSlots;
import com.sincrown.envy.MirrorMob;
import com.sincrown.network.WrathHudPayload;
import com.sincrown.sin.SinEngine;
import com.sincrown.sin.SinTargets;
import com.sincrown.skill.SkillTrees;
import io.netty.buffer.Unpooled;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;

import static com.sincrown.registry.WrathItems.*;
import static com.sincrown.sin.SinType.*;
import static com.sincrown.wrath.WrathState.*;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class WrathTests {
    private static final String[] TREE = ("wrath_awakening blood_furnace blood_cleave hemorrhage_edge execution_verdict "
            + "fissure_leap scorch_trail relentless_fury crimson_roar undying_ember blood_oath").split(" ");
    private static final String EMPTY = "bastion/mobs/empty";

    private static class Fighter extends FakePlayer implements AutoCloseable {
        Component message;
        Fighter(GameTestHelper t, String name) {
            super(t.getLevel(), new GameProfile(UUID.randomUUID(), name));
            setPos(t.absolutePos(new BlockPos(1,8,1)).getBottomCenter());
            setXRot(0);
            setYRot(0);
        }
        @Override public boolean isInvulnerableTo(DamageSource source) { return false; }
        @Override public void teleportTo(double x, double y, double z) { setPos(x,y,z); }
        @Override public void displayClientMessage(Component text, boolean actionBar) { if (actionBar) message = text; }
        @Override public void close() { clear(this); discard(); }
        // FakePlayer never ticks down spawn protection. Enter the real player damage pipeline just below it.
        float receive(DamageSource source, float amount) {
            float hp = getHealth();
            var damage = new DamageContainer(source, amount);
            damageContainers.push(damage);
            try {
                if (!CommonHooks.onEntityIncomingDamage(this, damage)) actuallyHurt(source, damage.getNewDamage());
            } finally { damageContainers.pop(); }
            return hp - getHealth();
        }
        void step() { NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(this)); }
        void wear(String slot, ItemStack stack) {
            CuriosApi.getCuriosInventory(this).orElseThrow().getStacksHandler(slot).orElseThrow().getStacks().setStackInSlot(0, stack);
        }
        PathProgress path() { return getData(SinData.PLAYER).paths().get(WRATH); }
        void hit(LivingEntity e, float amount) {
            e.invulnerableTime = 0;
            e.hurt(damageSources().playerAttack(this), amount);
        }
    }

    private static Fighter player(GameTestHelper t, int... indices) {
        var p = new Fighter(t,"SinForge");
        SinEngine.select(p, WRATH);
        SinEngine.karma(p, WRATH, 1100, false);
        t.assertTrue(SinEngine.unlock(p, WRATH, TREE[0]), "awakening");
        for (int i : indices) t.assertTrue(SinEngine.unlock(p, WRATH, TREE[i]), TREE[i]);
        return p;
    }

    private static void near(GameTestHelper t, double actual, double expected, String label) {
        t.assertTrue(Math.abs(actual - expected) < .001, label + ": expected " + expected + ", got " + actual);
    }

    @GameTest(template = EMPTY, batch = "wrath_wounds")
    public static void skillTargets(GameTestHelper t) {
        var level = t.getLevel();
        var cow = EntityType.COW.create(level);
        var wolf = EntityType.WOLF.create(level);
        var villager = EntityType.VILLAGER.create(level);
        var trader = EntityType.WANDERING_TRADER.create(level);
        var stand = EntityType.ARMOR_STAND.create(level);
        var config = com.sincrown.config.SinCrownConfig.ALLOW_SKILLS_HIT_VILLAGERS;
        boolean initial = config.get();
        try (var p = player(t, 1, 2, 3, 4)) {
            t.assertTrue(!SinTargets.canTarget(p, p) && !SinTargets.canTarget(p, stand), "self or decoration");
            t.assertTrue(SinTargets.canTarget(p, wolf), "wild neutral target");
            wolf.tame(p);
            config.set(false);
            for (var e : java.util.List.of(cow, wolf, villager, trader)) {
                e.setPos(p.position().add(0, 0, 2));
                level.addFreshEntity(e);
            }
            var targets = WrathCombat.nearby(p, 5.5, true);
            t.assertTrue(targets.contains(cow) && !targets.contains(wolf) && !targets.contains(villager)
                    && !targets.contains(trader), "cleave selection");
            float hp = cow.getHealth();
            t.assertTrue(SinEngine.cast(p, 1) && cow.getHealth() < hp && p.path().karma() == 1100, "animal hit or karma");
            p.hit(cow, 200);
            t.assertTrue(!SinTargets.canTarget(p, cow) && p.path().karma() == 1100, "passive execution reward");
            config.set(true);
            t.assertTrue(SinTargets.canTarget(p, villager) && SinTargets.canTarget(p, trader)
                    && !SinTargets.canTarget(p, wolf), "villager opt-in affects pets");
        } finally {
            config.set(initial);
            for (var e : java.util.List.of(cow, wolf, villager, trader, stand)) e.discard();
        }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "wrath_wounds")
    public static void noFreeKarma(GameTestHelper t) {
        var enemy = EntityType.HUSK.create(t.getLevel());
        var animal = EntityType.COW.create(t.getLevel());
        try (var p = player(t,1,2)) {
            p.hit(enemy, 200);
            t.assertTrue(!enemy.isAlive() && p.path().karma() == 1100, "ordinary kill paid karma");
            var d = p.damageSources();
            for (var source : java.util.List.of(d.fall(), d.cactus(), d.onFire(), d.lava(), d.drown(),
                    d.starve(), d.sweetBerryBush(), d.magic(), d.mobAttack(animal), d.playerAttack(p))) {
                p.setHealth(20);
                p.receive(source, 2);
                t.assertTrue(p.path().karma() == 1100, "non-combat damage: "+source);
            }
            p.setHealth(20);
            t.assertTrue(SinEngine.cast(p, 1) && p.getHealth() == 17 && p.path().karma() == 1100, "burn paid karma");
        } finally { enemy.discard(); animal.discard(); }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "wrath")
    public static void woundsAndArmor(GameTestHelper t) {
        var enemy = EntityType.HUSK.create(t.getLevel());
        try (var p = player(t)) {
            var src = p.damageSources().mobAttack(enemy);
            of(p).grant(p, 16, false);
            p.receive(src, .99f);
            t.assertTrue(p.path().karma() == 1100, "sub-point hit");
            near(t, p.receive(src, 4), 0, "ward did not absorb");
            var w = p.getData(WOUNDS);
            t.assertTrue(p.path().karma() == 1106 && w.nextHit == now(p)+30, "pre-ward income or ICD");
            p.setHealth(4);
            p.receive(src, 4);
            t.assertTrue(p.path().karma() == 1106, "same-tick income");
            w.nextHit = now(p);
            p.receive(src, 4);
            t.assertTrue(p.path().karma() == 1116, "20% health should pay 10 instead of 6");
            p.setHealth(20);
            p.getAttribute(Attributes.ARMOR).setBaseValue(30);
            w.nextHit = now(p);
            p.receive(src, 10);
            t.assertTrue(p.path().karma() == 1121, "35% pre-armor floor");
        } finally { enemy.discard(); }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "wrath")
    public static void pvpWounds(GameTestHelper t) {
        var server = t.getLevel().getServer();
        boolean previous = server.isPvpAllowed();
        var scale = com.sincrown.config.SinCrownConfig.KARMA;
        double original = scale.get();
        try (var p = player(t); var rival = new Fighter(t, "SinRival") {
            @Override public boolean canHarmPlayer(net.minecraft.world.entity.player.Player other) {
                return !isAlliedTo(other);
            }
        }) {
            var source = p.damageSources().playerAttack(rival);
            server.setPvpAllowed(false);
            t.assertTrue(!SinTargets.canTarget(rival, p), "skills bypassed PvP setting");
            p.receive(source, 4);
            t.assertTrue(p.path().karma() == 1100, "PvP disabled");
            server.setPvpAllowed(true);
            t.assertTrue(SinTargets.canTarget(rival, p), "PvP target rejected");
            scale.set(2.0);
            p.setHealth(20);
            p.receive(source, 4);
            t.assertTrue(p.path().karma() == 1112, "hostile PvP wound must scale once");
        } finally {
            scale.set(original);
            server.setPvpAllowed(previous);
        }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "wrath")
    public static void fightBack(GameTestHelper t) {
        var enemy = EntityType.RAVAGER.create(t.getLevel());
        try (var p = player(t)) {
            var w = p.getData(WOUNDS);
            w.lastCombat = now(p)-201;
            for (int expected : new int[]{1106, 1109, 1109, 1109}) {
                w.nextHit = now(p);
                p.setHealth(20);
                p.receive(p.damageSources().mobAttack(enemy), 8);
                t.assertTrue(p.path().karma() == expected, "idle decay, expected "+expected);
            }
            enemy.hurt(p.damageSources().thorns(p), 1);
            t.assertTrue(w.idle == 2, "passive thorns reset inactivity");
            p.hit(enemy, 2);
            t.assertTrue(w.lastCombat == now(p) && w.idle == 0, "attack did not reset inactivity");
            p.setHealth(20);
            w.nextHit = now(p);
            p.receive(p.damageSources().mobAttack(enemy), 8);
            t.assertTrue(p.path().karma() == 1121, "active payout not restored");
        } finally { enemy.discard(); }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "wrath")
    public static void woundLimits(GameTestHelper t) {
        var enemy = EntityType.HUSK.create(t.getLevel());
        var elite = EntityType.RAVAGER.create(t.getLevel());
        try (var p = player(t)) {
            var wounds = p.getData(WOUNDS);
            for (int i = 0; i < 10; i++) {
                wounds.nextHit = now(p);
                p.setHealth(20);
                p.receive(p.damageSources().mobAttack(enemy), 6);
            }
            t.assertTrue(p.path().karma() == 1128 && enemy.getData(PAID).get(p.getUUID()) == 28, "ordinary lifetime cap");
            for (int expected : new int[]{1138, 1145, 1150, 1150}) {
                wounds.nextHit = now(p);
                p.setHealth(20);
                p.receive(p.damageSources().mobAttack(elite), 10);
                t.assertTrue(p.path().karma() == expected, "elite / soft cap, expected "+expected);
            }
            var saved = Wounds.CODEC.encodeStart(JsonOps.INSTANCE, wounds).getOrThrow();
            var restored = Wounds.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow();
            t.assertTrue(restored.window.claim(now(p)+1199, 14) == 0
                    && restored.window.claim(now(p)+1200, 14) == 14, "saved window expiry");
        } finally { enemy.discard(); elite.discard(); }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "wrath")
    public static void furnace(GameTestHelper t) {
        try (var p = player(t)) {
            var chest = new ItemStack(Items.DIAMOND_CHESTPLATE);
            chest.enchant(p.registryAccess().holderOrThrow(Enchantments.PROTECTION), 3);
            p.setItemSlot(EquipmentSlot.CHEST, chest);
            p.getAttribute(Attributes.ARMOR).setBaseValue(8);
            var source = p.damageSources().generic();
            float baseline = p.receive(source, 5);
            t.assertTrue(baseline < 5, "armor and enchantment ignored");
            p.setHealth(12);
            double kAtk = com.sincrown.sin.KarmaScaling.primary(p, WRATH);
            double kDef = com.sincrown.sin.KarmaScaling.defense(p, WRATH);
            near(t, p.receive(source, 5), baseline * (1 - .575 * .32 * kDef) / (1 - .15 * .32 * kDef), "final guard");
            var mob = EntityType.RAVAGER.create(t.getLevel());
            try {
                of(p).nextHit = now(p) + 80;
                p.setHealth(12);
                p.hit(mob, 10);
                near(t, mob.getMaxHealth() - mob.getHealth(), 10 * (1 + .50 * .575 * kAtk), "mid-health melee");
                p.setHealth(3);
                near(t, power(p).guard(), .32 * kDef, "tier I cap");
                SinEngine.unlock(p, WRATH, TREE[1]);
                near(t, power(p).attack(), .75 * kAtk, "tier II cap");
                near(t, power(p).guard(), .46 * kDef, "tier II guard");
                p.wear(SinSlots.RELIC, new ItemStack(VAMBRACE.get()));
                near(t, power(p).attack(), .95 * kAtk, "vambrace cap");
                near(t, power(p).guard(), .56 * kDef, "vambrace guard");
            } finally { mob.discard(); }
        }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "wrath")
    public static void coreLifeSteal(GameTestHelper t) {
        try (var awakening = player(t); var furnace = player(t,1); var edge = player(t,1,2,3)) {
            near(t, power(awakening).attack(), .15 * .70, "awakening starts at 15%");
            near(t, power(awakening).guard(), .15 * .384, "awakening guard");
            near(t, power(furnace).attack(), .15 * 1.05, "furnace starts at 15%");
            near(t, power(furnace).guard(), .15 * .552, "furnace guard");
            checkDrain(t, awakening, .08, .10, 20, 6);
            checkDrain(t, furnace, .11, .14, 15, 8);
            checkDrain(t, edge, .17, .20, 15, 12);
            of(edge).incarnate = now(edge)+240;
            checkDrain(t, edge, .28, .28, 8, 12);
            furnace.wear(SinSlots.MARK, new ItemStack(MARK.get()));
            SinEngine.select(furnace, ENVY);
            furnace.setHealth(20);
            near(t, power(furnace).attack(), 0, "mark has no floor");
            furnace.setHealth(12);
            near(t, power(furnace).attack(), .14, "mark stays linear");
        }
        t.succeed();
    }

    private static void checkDrain(GameTestHelper t, Fighter p, double mid, double low, int ticks, int cap) {
        var target = EntityType.RAVAGER.create(t.getLevel());
        try {
            var s = of(p);
            s.nextHit = now(p)+80;
            s.nextDrain = now(p);
            p.setHealth(12);
            target.hurt(p.damageSources().thorns(p), 1);
            WrathDamage.strike(p, target, 2, true);
            near(t, p.getHealth(), 12, "no thorns or secondary drain");
            float before = target.getHealth();
            p.hit(target, 4);
            near(t, p.getHealth(), 12 + (before-target.getHealth())*mid, "weapon drain above half");
            t.assertTrue(s.nextDrain == now(p)+ticks, "drain interval "+ticks);
            p.setHealth(1);
            WrathDamage.drain(p, 10);
            near(t, p.getHealth(), 1, "shared cooldown");
            s.nextDrain = now(p);
            WrathDamage.drain(p, 10);
            near(t, p.getHealth(), 1 + 10*low, "low-health drain");
            p.setHealth(1);
            s.nextDrain = now(p);
            WrathDamage.drain(p, 300);
            near(t, p.getHealth(), 1 + cap, "single drain cap");
        } finally { target.discard(); }
    }

    @GameTest(template = EMPTY, batch = "wrath")
    public static void vitalityGate(GameTestHelper t) {
        for (float hp : new float[]{4, 3.99f, 2, 1}) try (var p = player(t,1,2,5,6,7,8)) {
            p.setHealth(hp);
            p.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 100));
            var state = of(p);
            state.grant(p, 4, false);
            SinEngine.castWithFeedback(p, 1);
            near(t, p.getHealth(), 1, "cleave floor at "+hp);
            t.assertTrue(p.message == null && state.fury==1 && boiling(p) && !SinEngine.cast(p,1), "cleave and cooldown");
            state.boiling = 0;
            t.assertTrue(SinEngine.cast(p,2) && boiling(p) && state.fury==2, "leap at half a heart");
            near(t, p.getHealth(), 1, "zero cost leap");
            p.setHealth(hp);
            t.assertTrue(SinEngine.cast(p,3) && state.fury==3, "roar at "+hp);
            near(t, p.getHealth(), 1, "roar floor");
            near(t, p.getAbsorptionAmount(), 4, "gold hearts spent");
            near(t, state.shield(now(p)), 4 + 6 + (hp-1), "old ward plus scaled roar");
        }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "wrath")
    public static void vambrace(GameTestHelper t) {
        try (var p = player(t,1,8)) {
            p.setHealth(4.3f);
            p.wear(SinSlots.RELIC, new ItemStack(VAMBRACE.get()));
            p.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60));
            p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60));
            t.assertTrue(SinEngine.cast(p, 3) && p.getActiveEffects().size() == 1, "discount or single cleanse");
            near(t, p.getHealth(), 1.1, "discounted threshold");
            near(t, of(p).shield(now(p)), 10, "theoretical shield");
            near(t, of(p).shield(now(p)+100), 0, "roar expired");
            var buf = Unpooled.buffer();
            try {
                var hud = of(p).last;
                WrathHudPayload.CODEC.encode(buf, hud);
                int expectedGuard = (int)Math.round(power(p).guard() * 100);
                t.assertTrue(WrathHudPayload.CODEC.decode(buf).equals(hud) && hud.shield()==10 && hud.guard()==expectedGuard, "HUD sync: "+hud.shield()+"/"+hud.guard());
            } finally { buf.release(); }
        }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "wrath")
    public static void bloodBoil(GameTestHelper t) {
        try (var p = player(t,1,2)) {
            p.setHealth(10);
            t.assertTrue(SinEngine.cast(p, 1) && of(p).boiling == now(p)+100, "blood boil deadline");
            var food = p.getFoodData();
            food.setSaturation(6);
            for (int i=0; i<10; i++) food.tick(p);
            near(t, p.getHealth(), 7.25, "fast regen");
            food.setSaturation(0);
            for (int i=0; i<80; i++) food.tick(p);
            near(t, p.getHealth(), 7.5, "slow regen");
            p.heal(1);
            near(t, p.getHealth(), 8.5, "direct heal reduced");
            near(t, p.receive(p.damageSources().onFire(), 1), 0, "fire tick penetrated");
            t.assertTrue(p.receive(p.damageSources().lava(), 1)>0, "lava blocked");
            of(p).boiling = now(p);
            food.setFoodLevel(20);
            food.setExhaustion(0);
            food.setSaturation(8);
            float before = p.getHealth();
            for (int i=0; i<10; i++) food.tick(p);
            near(t, p.getHealth()-before, 1, "regen stayed damped");
        }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "wrath_arc")
    public static void cleave(GameTestHelper t) {
        var level = t.getLevel();
        var mob = EntityType.RAVAGER.create(level);
        var back = EntityType.HUSK.create(level);
        var boss = MirrorMob.BOSS.get().create(level);
        try (var p = player(t,1,2)) {
            mob.getAttribute(Attributes.ARMOR).setBaseValue(10);
            mob.setPos(p.position().add(1,0,3));
            back.setPos(p.position().add(0,0,-2));
            boss.setPos(p.position().add(-1,0,3));
            level.addFreshEntity(mob);
            level.addFreshEntity(back);
            level.addFreshEntity(boss);
            boss.getAttribute(Attributes.ARMOR).setBaseValue(0);
            float before = boss.getHealth();
            of(p).brand(p, mob, 3);
            p.setHealth(7);
            double kAtk = com.sincrown.sin.KarmaScaling.primary(p, WRATH);
            t.assertTrue(SinEngine.cast(p, 1), "cleave");
            near(t, p.getHealth(), 20, "drain plus three embers");
            near(t, before - boss.getHealth(), 21.6 * (1 + .75 * kAtk) * 1.25, "peak cleave and boss fallback");
            near(t, back.getHealth(), back.getMaxHealth(), "hit behind");
            t.assertTrue(mob.getArmorValue()==2 && of(p).brands.get(mob).count(now(p))==0
                    && !of(p).brands.containsKey(boss) && p.path().karma()==1102, "melt or detonation");
            SinEngine.select(p, ENVY);
            t.assertTrue(mob.getArmorValue()==10 && !present(p), "stale brand");
        } finally { mob.discard(); back.discard(); boss.discard(); }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "wrath_jump")
    public static void leap(GameTestHelper t) {
        var level = t.getLevel();
        var mob = EntityType.RAVAGER.create(level);
        try (var p = player(t,1,5,6,7)) {
            mob.setPos(p.position().add(0,0,2));
            level.addFreshEntity(mob);
            double speed = p.getAttributeValue(Attributes.MOVEMENT_SPEED);
            t.assertTrue(SinEngine.cast(p, 2) && p.getDeltaMovement().z > 0 && p.getDeltaMovement().y > 0, "launch");
            p.causeFallDamage(20,1,p.damageSources().fall());
            var s = of(p);
            t.assertTrue(s.launch == null && s.surge == now(p)+80 && s.shield(now(p))==12 && s.brands.get(mob).count(now(p))==2, "landing");
            near(t, p.getHealth(), 17 + (100-mob.getHealth()) * .09125, "leap drain without fall damage");
            near(t,p.getAttributeValue(Attributes.MOVEMENT_SPEED),speed*1.25,"surge speed");
            near(t,p.getAttributeValue(Attributes.ATTACK_SPEED),4*1.38,"surge and fury");
            t.assertTrue(p.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)==1, "knockback");
            SinEngine.select(p, GREED);
            near(t,p.getAttributeValue(Attributes.ATTACK_SPEED),4,"speed leak");
            near(t,p.getAttributeValue(Attributes.MOVEMENT_SPEED),speed,"surge leak");
            near(t,p.getMaxHealth(),20,"base HP");
        } finally { mob.discard(); }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "wrath_counter")
    public static void anvil(GameTestHelper t) {
        var mob = EntityType.RAVAGER.create(t.getLevel());
        try (var p = player(t,1,8)) {
            mob.setPos(p.position().add(0,0,3));
            t.getLevel().addFreshEntity(mob);
            t.assertTrue(SinEngine.cast(p,3), "roar");
            p.receive(p.damageSources().mobAttack(mob), 8);
            near(t,of(p).shield(now(p)),10-4*(1 - .3625 * .46 * com.sincrown.sin.KarmaScaling.defense(1114)),"anvil + furnace");
            t.assertTrue(mob.getHealth()<mob.getMaxHealth() && p.path().karma()==1118 &&
                    p.path().cooldowns().get("crimson_roar")==now(p)+120,"counter hit or refund");
            p.receive(p.damageSources().mobAttack(mob), 2);
            t.assertTrue(p.path().karma()==1118, "double counter or wound");
        } finally { mob.discard(); }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "wrath_team")
    public static void rallyAndOath(GameTestHelper t) {
        var level = t.getLevel();
        var p = player(t,1,8,9,10);
        var ally = new Fighter(t,"SinAlly");
        var team = level.getScoreboard().addPlayerTeam("wrathTeam");
        try {
            ally.setPos(p.position().add(3,0,0));
            level.addNewPlayer(p);
            level.addNewPlayer(ally);
            level.getScoreboard().addPlayerToTeam(p.getScoreboardName(),team);
            level.getScoreboard().addPlayerToTeam(ally.getScoreboardName(),team);
            t.assertTrue(SinEngine.cast(p,3) && of(p).counter == now(p)+30,"counter window");
            of(p).counter = now(p);
            p.step();
            near(t,ally.getAttributeValue(Attributes.ATTACK_DAMAGE),1.2,"rally");
            of(ally).rally = now(p);
            ally.step();
            near(t,ally.getAttributeValue(Attributes.ATTACK_DAMAGE),1,"rally expiry");
            p.setHealth(12);
            float guard = power(p).guard();
            near(t,ally.receive(ally.damageSources().generic(),8),6,"quarter share");
            near(t,p.getHealth(),12 - 2 * (1 - guard),"own resistance");
            near(t,of(ally).shield(now(p)),3,"ally shield");
            near(t,of(p).shield(now(p)),13,"oath shield");
            near(t,ally.receive(ally.damageSources().generic(),4),1,"oath ICD");
            of(p).nextOath = now(p);
            p.setHealth(1.1f);
            ally.receive(ally.damageSources().generic(),4);
            near(t,p.getHealth(),1,"oath killed protector");
            t.assertTrue(p.path().karma() == 1100, "environmental oath paid karma");
            var mob = EntityType.HUSK.create(level);
            try {
                of(p).nextOath = now(p);
                of(ally).shield = 0;
                p.setHealth(20);
                ally.setHealth(20);
                near(t, ally.receive(ally.damageSources().mobAttack(mob), 12), 9, "hostile share");
                t.assertTrue(p.path().karma() == 1105, "oath should pay for three points before guard");
                p.receive(p.damageSources().mobAttack(mob), 4);
                t.assertTrue(p.path().karma() == 1105, "oath bypassed shared ICD");
            } finally { mob.discard(); }
        } finally {
            level.getScoreboard().removePlayerTeam(team);
            level.removePlayerImmediately(p, Entity.RemovalReason.DISCARDED);
            level.removePlayerImmediately(ally, Entity.RemovalReason.DISCARDED);
        }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "wrath")
    public static void undying(GameTestHelper t) {
        try (var p = player(t,1,8,9)) {
            p.setHealth(5);
            p.receive(p.damageSources().magic(), 30);
            var s = of(p);
            t.assertTrue(p.getHealth()==2 && s.undying==now(p)+900 && s.shield(now(p))==8
                    && s.anchored==now(p)+40, "undying save");
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHIELD));
            p.startUsingItem(InteractionHand.MAIN_HAND);
            NeoForge.EVENT_BUS.post(new LivingShieldBlockEvent(p,new DamageContainer(p.damageSources().generic(),2),true));
            near(t,s.shield(now(p)),9,"shield block");
            s.grant(p,32,false);
            near(t,s.shield(now(p)),24,"low-health shield cap");
            near(t,s.shield(now(p)+120),0,"shield expiry");
        }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "wrath")
    public static void sanctum(GameTestHelper t) {
        var storage = t.getLevel().getServer().overworld().getDataStorage();
        var original = com.sincrown.data.SinWorldData.get(t.getLevel().getServer());
        storage.set("sincrown_world", new com.sincrown.data.SinWorldData());
        try (var p = player(t,1,2,3,4,5,6,7,8,9,10)) {
            var data = p.getData(SinData.PLAYER).defeatGreed().defeatEnvy();
            var old = SinData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow().getAsJsonObject();
            old.remove("wrath_cleared");
            var legacy = SinData.CODEC.parse(JsonOps.INSTANCE,old).getOrThrow();
            t.assertTrue(legacy.envyCleared() && legacy.greedCleared() && !legacy.wrathCleared() && legacy.rank(WRATH)==3
                    && SkillTrees.get(WRATH).size()==12 && !SinEngine.unlock(p, WRATH, PathProgress.INCARNATE), "legacy gate");
            var commands = p.server.getCommands();
            var source = p.createCommandSourceStack().withPermission(2);
            commands.performPrefixedCommand(source,"sincrown boss clear wrath");
            t.assertTrue(p.getData(SinData.PLAYER).wrathCleared() && p.getInventory().countItem(CORE.get())==1
                    && p.getInventory().countItem(MARK.get())==1 && !SinEngine.cast(p,4), "personal clear");
            commands.performPrefixedCommand(source,"sincrown boss clear wrath sanctum");
            t.assertTrue(p.path().points()==1 && p.path().hasGift(PathProgress.INCARNATE),"free gift");
            commands.performPrefixedCommand(source,"sincrown skill reset wrath");
            SinEngine.karma(p, WRATH, 0, false);
            p.setHealth(1);
            t.assertTrue(p.path().points()==12 && SinEngine.cast(p,4) && !SinEngine.cast(p,4),"gift retention");
            var s = of(p);
            near(t, power(p).guard(),.46,"gift guard");
            near(t, power(p).attack(),.75,"peak lock");
            t.assertTrue(s.saved && p.getHealth()==2 && s.shield(now(p))==6 && s.incarnate==now(p)+240,"flashpoint");
            s.incarnate = now(p);
            p.step();
            near(t,s.shield(now(p)),6,"no exit bonus without lifesteal");
            near(t,power(p).attack(),0,"stale peak");
        } finally { storage.set("sincrown_world", original); }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "wrath_axe")
    public static void greataxe(GameTestHelper t) {
        var level = t.getLevel();
        var mob = EntityType.RAVAGER.create(level);
        try (var p = player(t,1)) {
            var axe = new ItemStack(AXE.get());
            p.setItemInHand(InteractionHand.MAIN_HAND, axe);
            mob.setPos(p.position().add(0,0,2));
            level.addFreshEntity(mob);
            p.hit(mob, 4);
            p.hit(mob, 4);
            t.assertTrue(axe.get(ENERGY.get())==50 && of(p).brands.get(mob).count(now(p))==1 && level.getEntitiesOfClass(
                    ItemEntity.class,mob.getBoundingBox().inflate(2), e -> e.getItem().is(CINDER.get())).size()==1,"cinder cadence");
            p.setHealth(1);
            axe.set(ENERGY.get(), 19);
            t.assertTrue(!WrathCombat.arc(p,axe) && !p.getCooldowns().isOnCooldown(AXE.get()), "insufficient energy");
            axe.set(ENERGY.get(), 50);
            t.assertTrue(WrathCombat.arc(p,axe) && !WrathCombat.arc(p,axe) && axe.get(ENERGY.get())==30, "free blood, paid energy and cooldown");
            near(t, p.getHealth(), 1, "arc floor during drain cooldown");
            p.getCooldowns().removeCooldown(AXE.get());
            p.setHealth(2.7f);
            p.wear(SinSlots.RELIC, new ItemStack(VAMBRACE.get()));
            t.assertTrue(WrathCombat.arc(p,axe) && axe.get(ENERGY.get())==10 && p.path().karma()==1102 && boiling(p),"discount arc");
            near(t,p.getHealth(),1.1,"arc price");
            var input = new SmithingRecipeInput(new ItemStack(CORE.get()),axe,new ItemStack(CINDER.get()));
            var result = level.getRecipeManager().getRecipeFor(RecipeType.SMITHING,input,level).orElseThrow().value()
                    .assemble(input,level.registryAccess());
            t.assertTrue(result.is(AXE.get()) && result.get(ENERGY.get())==100,"forge charge");
        } finally { mob.discard(); }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "wrath")
    public static void authority(GameTestHelper t) {
        try (var p = player(t,1)) {
            p.wear(SinSlots.MARK, new ItemStack(MARK.get()));
            p.setHealth(4);
            near(t, power(p).attack(), .75 * com.sincrown.sin.KarmaScaling.primary(p, WRATH), "own mark stacked");
            SinEngine.select(p, ENVY);
            var mob = EntityType.RAVAGER.create(t.getLevel());
            try {
                p.hit(mob,10);
                near(t, mob.getMaxHealth()-mob.getHealth(),12.8,"mark melee");
                near(t,p.receive(p.damageSources().generic(),2),1.6,"mark guard");
                p.wear(SinSlots.MARK, ItemStack.EMPTY);
                near(t,power(p).attack(),0,"stale mark");
            } finally { mob.discard(); }
        }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "wrath_verdict")
    public static void execution(GameTestHelper t) {
        var enemy = EntityType.HUSK.create(t.getLevel());
        var boss = MirrorMob.BOSS.get().create(t.getLevel());
        try (var p = player(t,1,2,3,4)) {
            p.setHealth(13);
            SinEngine.cast(p,1);
            of(p).nextHit = now(p)+80;
            of(p).nextDrain = now(p)+20;
            enemy.setHealth(3);
            p.hit(enemy,10);
            near(t,p.getHealth(),11.5,"missing HP recovery");
            t.assertTrue(p.path().karma()==1102 && p.path().cooldowns().get("blood_cleave")==now(p)+84,
                    "kill income or cooldown");
            boss.getAttribute(Attributes.ARMOR).setBaseValue(0);
            boss.setHealth(boss.getMaxHealth()*.91f);
            p.hit(boss,4);
            t.assertTrue(p.path().karma()==1104,"boss threshold");
            boss.setHealth(boss.getMaxHealth()*.91f);
            p.hit(boss,4);
            t.assertTrue(p.path().karma()==1104,"repeated boss threshold");
        } finally { enemy.discard(); boss.discard(); }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "wrath_trail")
    public static void scorchAndFury(GameTestHelper t) {
        var mob = EntityType.RAVAGER.create(t.getLevel());
        try (var p = player(t,1,2,5,6,7,8)) {
            var ground = p.blockPosition().below();
            var previous = t.getLevel().getBlockState(ground);
            t.getLevel().setBlockAndUpdate(ground,Blocks.STONE.defaultBlockState());
            try {
                double speed = p.getAttributeValue(Attributes.MOVEMENT_SPEED);
                p.setHealth(12);
                t.assertTrue(SinEngine.cast(p,2) && SinEngine.cast(p,3) && SinEngine.cast(p,1),"stack casts");
                var s = of(p);
                t.assertTrue(s.fury==3 && s.primed==3 && s.frenzy==now(p)+120,"fury stacks");
                p.causeFallDamage(20,1,p.damageSources().fall());
                mob.setPos(p.position().add(0,0,.7));
                t.getLevel().addFreshEntity(mob);
                p.step();
                t.assertTrue(s.trails.getFirst().until()==now(p)+80 && mob.isOnFire() && mob.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                        "trail burn or slow");
                near(t,p.getAttributeValue(Attributes.MOVEMENT_SPEED),speed*1.40,"trail haste");
                s.nextHit = now(p)+80;
                s.nextDrain = now(p)+15; // Hold Fury constant across the three attacks.
                float hp = mob.getHealth();
                p.hit(mob,4);
                double kAtk = com.sincrown.sin.KarmaScaling.primary(p, WRATH);
                double wrathAtk = .75 * kAtk;
                near(t,hp-mob.getHealth(), (4 + 3*2.9) * (1 + wrathAtk), "three stacks at one attack");
                t.assertTrue(s.nextFuryHit == now(p)+10, "missing fury interval");
                hp = mob.getHealth();
                p.hit(mob,4);
                near(t,hp-mob.getHealth(), 4 * (1 + wrathAtk), "fury repeated during cooldown");
                s.nextFuryHit = now(p);
                hp = mob.getHealth();
                p.hit(mob,4);
                near(t,hp-mob.getHealth(), (4 + 3*2.9) * (1 + wrathAtk), "fury should persist without another burn");
            } finally { t.getLevel().setBlockAndUpdate(ground,previous); }
        } finally { mob.discard(); }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "wrath")
    public static void workbench(GameTestHelper t) {
        var level = t.getLevel();
        for (String pattern : new String[]{"DCCDAC O ", "ICIODOICI", "OCOCDCOCO"}) {
            var grid = CraftingInput.of(3,3,pattern.chars().mapToObj(c -> switch(c) {
                case 'C' -> new ItemStack(CINDER.get());
                case 'A' -> new ItemStack(Items.IRON_AXE);
                case 'I' -> new ItemStack(Items.IRON_INGOT);
                case 'O' -> new ItemStack(Items.OBSIDIAN);
                case 'D' -> new ItemStack(Items.DIAMOND);
                default -> ItemStack.EMPTY;
            }).toList());
            var result = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING,grid,level).orElseThrow().value()
                    .assemble(grid,level.registryAccess());
            t.assertTrue(result.is(pattern.startsWith("D") ? AXE.get() : pattern.startsWith("I") ? VAMBRACE.get() : CORE.get()),
                    "crafting mismatch");
        }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "wrath_range")
    public static void leapRange(GameTestHelper t) {
        try (var p = player(t,1,5)) {
            var start = p.position();
            t.assertTrue(SinEngine.cast(p, 2), "launch");
            p.setPos(start.add(0,0,9.6));
            p.causeFallDamage(9,1,p.damageSources().fall());
            near(t, p.position().distanceTo(start),9,"overshoot");
            var next = new net.neoforged.neoforge.event.entity.living.LivingFallEvent(p,9,1);
            NeoForge.EVENT_BUS.post(next);
            t.assertTrue(!next.isCanceled(), "second fall still protected");
        }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "wrath")
    public static void edge(GameTestHelper t) {
        var mob = EntityType.RAVAGER.create(t.getLevel());
        try (var p = player(t,1,2,3)) {
            mob.getAttribute(Attributes.ARMOR).setBaseValue(20);
            var s = of(p);
            s.nextHit = now(p)+80;
            s.brand(p,mob,4);
            near(t,s.brands.get(mob).count(now(p)),3,"base cap");
            p.wear(SinSlots.RELIC, new ItemStack(VAMBRACE.get()));
            s.brand(p,mob,4);
            near(t,s.brands.get(mob).count(now(p)),5,"relic cap");
            near(t,s.brands.get(mob).count(now(p)+160),0,"expiry");
            var arrow = EntityType.ARROW.create(t.getLevel());
            mob.hurt(p.damageSources().arrow(arrow, p), 10);
            double arrowDamage = 10 * (1 + .95 * .15 * 1.4);
            near(t,mob.getMaxHealth()-mob.getHealth(),arrowDamage * (1-(13-arrowDamage/2)/25),"projectile against effective 13 armor");
            mob.getAttribute(Attributes.ARMOR).setBaseValue(0);
            p.setHealth(4);
            s.nextDrain = now(p);
            mob.invulnerableTime = 0;
            mob.hurt(p.damageSources().indirectMagic(arrow, p), 42);
            near(t,p.getHealth(),16,"spell life steal cap");
            arrow.discard();
            p.hit(mob,10);
            near(t,p.getHealth(),16,"life steal ICD");
        } finally { mob.discard(); }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="scaling")
    public static void cleaveScalesWithEquipmentAndBlood(GameTestHelper t) {
        var target = EntityType.HUSK.create(t.getLevel());
        try (var p = player(t,1,2)) {
            target.setPos(p.position().add(0,0,2));
            target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);
            target.getAttribute(Attributes.ARMOR).setBaseValue(0);
            t.getLevel().addFreshEntity(target);
            of(p).nextDrain = now(p)+15;
            for (int attack : new int[]{10,30}) {
                p.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(attack);
                p.setHealth(20);
                target.setHealth(500);
                target.invulnerableTime = 0;
                WrathCombat.prepare(p, "blood_cleave").run();
                near(t, p.getHealth(), 17, "blood price");
                near(t, 500 - target.getHealth(), (attack == 10 ? 31.5 : 53.5) * (1 + .309375 * 1.05), "cleave after burn");
            }
            p.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(1);
            for (float hp : new float[]{4, 2, 1}) {
                p.setHealth(hp);
                target.setHealth(500);
                WrathCombat.prepare(p, "blood_cleave").run();
                near(t, 500-target.getHealth(), (17.1 + 1.5*(hp-1))*2.05, "paid blood damage");
            }
            of(p).nextDrain = now(p);
            of(p).brand(p, target, 1);
            t.assertTrue(SinEngine.cast(p, 1), "zero-payment detonation");
            near(t, p.getHealth(), 1 + 17.1*2.05*.14 + 3, "direct damage drain plus Ember heal");
        } finally { target.discard(); }
        t.succeed();
    }
}
