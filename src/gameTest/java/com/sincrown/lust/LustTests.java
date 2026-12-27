package com.sincrown.lust;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.data.PathProgress;
import com.sincrown.data.SinData;
import com.sincrown.data.SinSlots;
import com.sincrown.network.LustHudPayload;
import com.sincrown.network.LustLinksPayload;
import com.sincrown.registry.LustItems;
import com.sincrown.sin.SinEngine;
import com.sincrown.sin.SinResonanceManager;
import com.sincrown.skill.SkillTrees;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;

import static com.sincrown.data.PathProgress.THEATER;
import static com.sincrown.sin.SinType.ENVY;
import static com.sincrown.sin.SinType.LUST;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class LustTests {
    private static final String EMPTY = "bastion/mobs/empty";
    private static final String[] BRANCHES = ("thorn_kiss shared_agony devoted_finale silk_step scent_snare "
            + "unbroken_thread thorn_vow velvet_leech scapegoat_oath").split(" ");

    private static final class Binder extends FakePlayer implements AutoCloseable {
        final GameTestHelper test;
        final HashMap<BlockPos, BlockState> blocks = new HashMap<>();
        final List<Entity> targets = new ArrayList<>();

        Binder(GameTestHelper t) {
            super(t.getLevel(), new GameProfile(UUID.randomUUID(), "Binder" + UUID.randomUUID().toString().substring(0, 8)));
            test = t;
            setPos(t.absolutePos(new BlockPos(1, 16, 1)).getBottomCenter());
            setXRot(0);
            setYRot(0);
            setNoGravity(true);
            setOnGround(true);
            t.assertTrue(SinEngine.select(this, LUST) && SinEngine.unlock(this, LUST, "lust_awakening"), "awakening");
        }

        Binder bond(String... branches) {
            SinEngine.karma(this, LUST, 1100, false);
            test.assertTrue(SinEngine.unlock(this, LUST, "crimson_bond"), "second trunk");
            for (String id : branches) test.assertTrue(SinEngine.unlock(this, LUST, id), id);
            return this;
        }

        SinData data() { return getData(SinData.PLAYER); }
        PathProgress path() { return data().paths().get(LUST); }
        LustState state() { return LustState.of(this); }
        void gift() { SinEngine.update(this, d -> d.defeatLust().update(LUST, path().grantCapstone(THEATER, 4))); }
        void step() {
            tickCount++;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(this));
        }
        void wear(String slot, ItemStack item) {
            CuriosApi.getCuriosInventory(this).orElseThrow().getStacksHandler(slot).orElseThrow()
                    .getStacks().setStackInSlot(0, item);
        }
        void stone(BlockPos pos) {
            blocks.putIfAbsent(pos, serverLevel().getBlockState(pos));
            serverLevel().setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        void runway() {
            for (int i = 0; i <= 8; i++) stone(blockPosition().below().south(i));
        }
        WitherBoss boss() {
            var boss = EntityType.WITHER.create(serverLevel());
            boss.setPos(position().add(0, 0, 3));
            boss.setNoAi(true);
            boss.setNoGravity(true);
            targets.add(boss);
            test.assertTrue(serverLevel().addFreshEntity(boss), "spawn solo boss");
            return boss;
        }
        Husk enemy(double x, double z) {
            var mob = EntityType.HUSK.create(serverLevel());
            mob.setPos(position().add(x, 0, z));
            mob.setPersistenceRequired();
            mob.setNoAi(true);
            mob.setNoGravity(true);
            mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);
            mob.getAttribute(Attributes.ARMOR).setBaseValue(0);
            mob.setHealth(500);
            targets.add(mob);
            test.assertTrue(serverLevel().addFreshEntity(mob), "spawn husk");
            return mob;
        }
        CharmMark bind(LivingEntity target) {
            var mark = state().mark(target);
            test.assertTrue(mark != null && mark.target() == target, "mark " + target.getId());
            return mark;
        }
        float hit(LivingEntity target, float amount) {
            target.invulnerableTime = 0;
            float hp = target.getHealth();
            target.hurt(damageSources().playerAttack(this), amount);
            return hp - target.getHealth();
        }
        // FakePlayer vetoes all PvP; let the server setting decide for non-teammates.
        @Override public boolean canHarmPlayer(net.minecraft.world.entity.player.Player other) {
            return !isAlliedTo(other);
        }
        // FakePlayer never ticks down spawn protection. Keep the real incoming, pre, post and absorption hooks.
        @Override public boolean isInvulnerableTo(DamageSource source) { return false; }
        @Override public boolean hurt(DamageSource source, float amount) {
            test.assertTrue(damageContainers.size() < 2, "recursive transfer: " + source);
            var damage = new DamageContainer(source, amount);
            damageContainers.push(damage);
            try {
                if (CommonHooks.onEntityIncomingDamage(this, damage)) return false;
                actuallyHurt(source, damage.getNewDamage());
                return true;
            } finally { damageContainers.pop(); }
        }
        float receive(DamageSource source, float amount) {
            float hp = getHealth();
            hurt(source, amount);
            return hp - getHealth();
        }
        @Override public void teleportTo(double x, double y, double z) { setPos(x, y, z); }
        @Override public void close() {
            LustState.clear(this);
            blocks.forEach(serverLevel()::setBlockAndUpdate);
            targets.forEach(Entity::discard);
            if (serverLevel().getPlayerByUUID(getUUID()) == this)
                serverLevel().removePlayerImmediately(this, Entity.RemovalReason.DISCARDED);
            else discard();
        }
    }

    private static void near(GameTestHelper t, double actual, double expected, String label) {
        t.assertTrue(Math.abs(actual - expected) < .001, label + ": expected " + expected + ", got " + actual);
    }

    @GameTest(template=EMPTY, batch="lust")
    public static void slotsRatesAndBossProtection(GameTestHelper t) {
        try (var p = new Binder(t)) {
            var s = p.state();
            near(t, s.rate(), 0, "empty");
            var boss = EntityType.WITHER.create(t.getLevel());
            boss.setPos(p.position().add(-4, 0, 1));
            boss.setNoAi(true);
            p.targets.add(boss);
            t.assertTrue(t.getLevel().addFreshEntity(boss), "spawn boss");
            p.bind(boss);
            near(t, s.rate(), .35, "one");
            p.bind(p.enemy(0, 2));
            near(t, s.rate(), .42, "two");
            p.bind(p.enemy(1, 2));
            near(t, s.rate(), .48, "three");
            var newest = p.enemy(2, 2);
            p.bind(newest);
            t.assertTrue(s.marks().size() == 3 && s.get(boss) != null && s.get(newest) != null, "overflow evicted boss");
        }
        try (var p = new Binder(t).bond()) {
            for (int i = 0; i < 5; i++) p.bind(p.enemy(i, 2));
            t.assertTrue(p.state().marks().size() == 4, "second trunk cap");
            near(t, p.state().rate(), .54 * 1.2, "four / defense");
            near(t, p.state().power(), 1.4, "primary");
            near(t, p.state().cap(), (45 + 3 * p.getAttributeValue(Attributes.ATTACK_DAMAGE)) * 1.4, "pain cap");
            p.wear(SinSlots.RELIC, new ItemStack(LustItems.VEIL.get()));
            t.assertTrue(LustItems.relic(p), "veil slot");
            p.bind(p.enemy(5, 2));
            near(t, p.state().rate(), .65, "five / veil capped");
            SinEngine.karma(p, LUST, 100, false);
            near(t, p.state().rate(), .58 * (1 + .2 * 100 / 1100), "five / veil before cap");
            SinEngine.karma(p, LUST, 100000, false);
            near(t, p.state().rate(), .65, "transfer hard cap");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lust")
    public static void singleBossTransferAndThread(GameTestHelper t) {
        try (var p = new Binder(t).bond("silk_step", "scent_snare", "unbroken_thread")) {
            var boss = p.boss();
            var mark = p.bind(boss);
            float hit = p.hit(boss, 10);
            t.assertTrue(hit > 0, "melee must land");
            near(t, mark.pain(), hit * .25, "post-armor melee pain");
            p.state().dash();
            near(t, p.hit(boss, 10), hit * 1.35, "piercing solo thread");
            near(t, mark.pain(), hit * .50, "thread cannot charge itself");
            near(t, p.hit(boss, 10), hit, "thread spent once");
            near(t, p.state().rate(), .42, "solo boss defense at 1100 karma");
            float hp = boss.getHealth();
            near(t, p.receive(p.damageSources().mobAttack(boss), 10), 5.8, "solo mitigation");
            near(t, hp - boss.getHealth(), 4.2 * 2.2 * 1.4, "karma-scaled retaliation");
            near(t, mark.pain(), hit * .75 + 4.2 * 3.08, "melee and transfer pain");
        }
        t.succeed();
    }

    // Two Kiss cycles, no Theater or external buffs. Keep normal armor and hurt cooldowns.
    @GameTest(template=EMPTY, batch="lust_duel", timeoutTicks=260)
    public static void sustainedBossDuel(GameTestHelper t) {
        var p = new Binder(t).bond(BRANCHES);
        // Keep the boss in the test's ticking chunk even when the origin borders another chunk.
        p.setPos(t.absolutePos(BlockPos.ZERO).above(16).north(3).getBottomCenter());
        p.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(9);
        var boss = p.boss();
        boss.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024);
        boss.setHealth(1024);
        for (int i = 1; i <= 240; i++) {
            int tick = i;
            t.runAfterDelay(tick, () -> {
                try {
                    p.step();
                    if (tick == 1 || tick == 181) t.assertTrue(SinEngine.cast(p, 3), "duel vow");
                    if (tick == 60 || tick == 200) t.assertTrue(SinEngine.cast(p, 2), "duel step before burst");
                    if (tick % 12 == 0) boss.hurt(p.damageSources().playerAttack(p), 9);
                    if (tick % 20 == 12) p.receive(p.damageSources().mobAttack(boss), 8);
                    if (tick % 120 == 0) t.assertTrue(SinEngine.cast(p, 1), "duel kiss");
                    t.assertTrue(p.isAlive() && boss.isAlive(), "duel ended early at tick " + tick);
                    if (tick == 240) {
                        float dps = (boss.getMaxHealth() - boss.getHealth()) / 12;
                        com.mojang.logging.LogUtils.getLogger().info("Lust duel: {} DPS, {} HP, {} shield", dps, p.getHealth(), p.state().shield());
                        t.assertTrue(dps >= 65 && dps <= 85, "12s solo DPS: " + dps);
                        p.close();
                        t.succeed();
                    }
                } catch (RuntimeException | Error failure) { p.close(); throw failure; }
            });
        }
    }

    @GameTest(template=EMPTY, batch="lust")
    public static void transferExclusionsAndAbsorption(GameTestHelper t) {
        try (var p = new Binder(t).bond()) {
            var e = p.enemy(0, 2);
            var mark = p.bind(e);
            var d = p.damageSources();
            for (var source : List.of(d.fellOutOfWorld(), d.drown(), d.inWall(), d.playerAttack(p))) {
                near(t, p.receive(source, 1), 1, "excluded " + source);
                near(t, e.getHealth(), 500, "excluded retaliation");
                near(t, mark.pain(), 0, "excluded pain");
            }
            e.getAttribute(Attributes.ARMOR).setBaseValue(20);
            e.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(10);
            e.setAbsorptionAmount(2);
            e.invulnerableTime = 20;
            near(t, p.receive(d.mobAttack(e), 10), 5.8, "single transfer");
            near(t, e.getAbsorptionAmount(), 0, "absorption not consumed");
            near(t, e.getHealth(), 500 + 2 - 4.2 * 3.08, "single x3.08 through armor and frames");
            near(t, mark.pain(), 4.2 * 3.08, "pain includes actual absorption loss");
            mark.add(1000);
            double cap = p.state().cap();
            near(t, mark.pain(), cap, "pain overflow");
            near(t, mark.drain(.3f), cap * .3, "partial drain");
            near(t, mark.pain(), cap * .7, "partial remainder");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lust")
    public static void splitAndWeaponBonus(GameTestHelper t) {
        try (var p = new Binder(t).bond()) {
            var first = p.enemy(0, 2);
            var second = p.enemy(2, 2);
            p.bind(first);
            near(t, p.hit(first, 10), 14.2, "single marked weapon");
            p.bind(second);
            near(t, p.hit(second, 10), 12.1, "multi marked weapon");
            float a = first.getHealth(), b = second.getHealth();
            near(t, p.receive(p.damageSources().mobAttack(first), 10), 4.96, "two marks");
            near(t, a - first.getHealth(), 5.04 * 1.5 * 1.4 / 2, "first share");
            near(t, b - second.getHealth(), 5.04 * 1.5 * 1.4 / 2, "second share");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lust")
    public static void transfersCannotBounce(GameTestHelper t) {
        var server = t.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        try (var a = new Binder(t); var b = new Binder(t)) {
            server.setPvpAllowed(true);
            b.setPos(a.position().add(2, 0, 0));
            t.getLevel().addNewPlayer(a);
            t.getLevel().addNewPlayer(b);
            a.bind(b);
            b.bind(a);
            var attacker = a.enemy(0, 3);
            near(t, a.receive(a.damageSources().mobAttack(attacker), 10), 6.5, "nested damage came back");
            near(t, b.getHealth(), 12.3, "transferred damage was transferred again");
            server.setPvpAllowed(false);
            t.assertTrue(a.state().mark(b) == null, "ally setting allowed a non-team link with PvP disabled");
            near(t, b.receive(b.damageSources().mobAttack(attacker), 5), 5, "old link still redirected after PvP disabled");
            near(t, a.getHealth(), 13.5, "non-teammate took transfer damage with PvP disabled");
        } finally { server.setPvpAllowed(pvp); }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lust")
    public static void backlashAndCleanup(GameTestHelper t) {
        for (boolean veil : new boolean[]{false, true}) {
            try (var p = new Binder(t).bond()) {
                if (veil) p.wear(SinSlots.RELIC, new ItemStack(LustItems.VEIL.get()));
                for (float pain : new float[]{14.9f, 15}) {
                    var e = p.enemy(2, 0);
                    p.bind(e).add(pain);
                    e.setPos(p.position().add(40, 0, 0));
                    p.step();
                    t.assertTrue(p.state().marks().isEmpty(), "out-of-range bond survived");
                    near(t, p.getHealth(), pain < 15 ? 20 : veil ? 18.5 : 17, "backlash threshold / veil");
                }
                t.assertTrue(p.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "no backlash slow");
                p.setHealth(2);
                var e = p.enemy(1, 0);
                p.bind(e).add(20);
                e.setPos(p.position().add(40, 0, 0));
                p.step();
                near(t, p.getHealth(), 1, "lethal backlash");
                p.bind(p.enemy(-2, 0)).add(20);
                p.state().shield(5);
                SinEngine.update(p, d -> d.update(LUST, p.path().reset()));
                t.assertTrue(p.state().marks().isEmpty() && p.state().shield() == 0, "respec leaked bonds or shield");
            }
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lust")
    public static void kissAndRefraction(GameTestHelper t) {
        try (var p = new Binder(t).bond("thorn_kiss", "shared_agony")) {
            var front = p.enemy(0, 3);
            var behind = p.enemy(0, -9);
            p.bind(front).add(10);
            p.bind(behind);
            long now = p.state().now();
            t.assertTrue(SinEngine.cast(p, 1) && !SinEngine.cast(p, 1), "R cooldown");
            near(t, p.path().cooldowns().get("thorn_kiss") - now, 120, "R timer");
            near(t, p.state().get(front).pain(), 0, "R did not drain");
            double base = (12 + .95 * p.getAttributeValue(Attributes.ATTACK_DAMAGE)) * 1.4;
            double burst = 10 * 1.40 * 1.4;
            near(t, 500 - front.getHealth(), base + burst, "R strike and burst");
            near(t, 500 - behind.getHealth(), burst * .35, "distant refraction");
            near(t, p.state().shield(), (base + burst * 1.35) * .25, "R ward");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lust")
    public static void silkSwapAndSplash(GameTestHelper t) {
        try (var p = new Binder(t).bond("silk_step", "scent_snare", "unbroken_thread")) {
            p.runway();
            var e = p.enemy(0, 4);
            var other = p.enemy(3, 2);
            p.bind(e);
            p.bind(other);
            var start = p.position();
            var end = e.position();
            t.assertTrue(SinEngine.cast(p, 2) && !SinEngine.cast(p, 2), "V timer");
            near(t, p.position().distanceTo(end) + e.position().distanceTo(start), 0, "swap");
            t.assertTrue(e.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) && e.hasEffect(MobEffects.WEAKNESS)
                    && p.hasEffect(MobEffects.MOVEMENT_SPEED), "snare effects");
            p.receive(p.damageSources().mobAttack(e), 10);
            near(t, 500 - e.getHealth(), 5.04 * 1.05 * 1.4, "focused share");
            near(t, 500 - other.getHealth(), 5.04 * .45 * 1.4, "unfocused share");
            float before = other.getHealth();
            float hit = p.hit(e, 5);
            near(t, before - other.getHealth(), hit * .3, "V splash");
            before = other.getHealth();
            p.hit(e, 5);
            near(t, other.getHealth(), before, "V repeated splash");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lust")
    public static void vowCostAndRealDamage(GameTestHelper t) {
        try (var p = new Binder(t).bond("thorn_vow")) {
            for (int i = 1; i <= 4; i++) p.enemy(i, 2);
            var far = p.enemy(0, 10);
            t.assertTrue(SinEngine.cast(p, 3) && !SinEngine.cast(p, 3), "Z timer");
            near(t, p.getHealth(), 17, "Z cost must not transfer");
            near(t, p.state().shield(), 15.5, "Z shield");
            t.assertTrue(p.state().marks().size() == 3 && p.state().get(far) == null, "Z count/range");
            for (var m : p.state().marks()) {
                near(t, m.pain(), 500 - m.target().getHealth(), "Z pain from real loss");
                near(t, m.pain(), (10 + .85 * p.getAttributeValue(Attributes.ATTACK_DAMAGE) + 7.5) * 1.4 / 3, "Z split");
            }
        }
        try (var p = new Binder(t).bond("thorn_vow")) {
            p.setHealth(2);
            var only = p.enemy(0, 2);
            t.assertTrue(SinEngine.cast(p, 3), "low life Z");
            near(t, p.getHealth(), 1, "Z floor");
            near(t, p.state().shield(), 10.5, "Z shield uses only the one health actually paid");
            near(t, p.state().get(only).pain(), (10 + .85 * p.getAttributeValue(Attributes.ATTACK_DAMAGE) + 2.5) * 1.4,
                    "Z counted unpaid health");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lust")
    public static void recoveryAndShieldCaps(GameTestHelper t) {
        try (var p = new Binder(t).bond("thorn_kiss", "thorn_vow", "velvet_leech")) {
            var e = p.enemy(0, 2);
            p.setHealth(2);
            p.state().leech(e, 24);
            p.state().leech(e, 24);
            near(t, p.getHealth(), 12, "combined leech in one window");
            p.bind(e).add(100);
            t.assertTrue(SinEngine.cast(p, 1), "full-pool kiss");
            near(t, p.state().shield(), 26, "kiss shield cap");
            p.state().shield(4);
            near(t, p.state().shield(), 26, "total shield cap");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lust")
    public static void leechShieldAndOath(GameTestHelper t) {
        try (var p = new Binder(t).bond("thorn_vow", "velvet_leech", "scapegoat_oath")) {
            var first = p.enemy(0, 2);
            p.bind(first);
            p.setHealth(10);
            p.state().shield(8);
            var source = p.damageSources().mobAttack(first);
            p.receive(source, 10);
            near(t, first.getHealth(), 500 - 4.2 * 3.08, "transfer before shield");
            near(t, p.getHealth(), 10 + 4.2 * 3.08 * .25, "real-loss leech");
            near(t, p.state().shield(), 2.2, "shield paid the remainder");
            var highest = p.enemy(2, 0);
            p.bind(highest);
            p.receive(source, 40);
            near(t, p.getHealth(), 4, "fatal oath floor");
            near(t, highest.getHealth(), 460, "full lethal hit on highest health target");
            near(t, first.getHealth(), 500 - 4.2 * 3.08, "oath also redirected a normal share");
            t.assertTrue(p.state().get(highest) == null && p.state().get(first) != null, "wrong oath bond broken");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lust")
    public static void transferIncomeUsesActualLoss(GameTestHelper t) {
        try (var p = new Binder(t).bond()) {
            var e = p.enemy(0, 2);
            p.bind(e);
            for (int i = 1; i <= 4; i++) {
                p.setHealth(20);
                p.receive(p.damageSources().mobAttack(e), 3);
                near(t, p.path().karma(), i == 1 ? 1100 : 1102, "six-point threshold and transfer ICD #" + i);
            }
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lust")
    public static void livestockCannotFarmPainOrKarma(GameTestHelper t) {
        try (var p = new Binder(t).bond("thorn_kiss")) {
            var cow = EntityType.COW.create(t.getLevel());
            cow.setPos(p.position().add(0, 0, 2));
            cow.setNoAi(true);
            cow.setNoGravity(true);
            cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(60);
            cow.setHealth(60);
            p.targets.add(cow);
            t.assertTrue(t.getLevel().addFreshEntity(cow), "spawn livestock");
            var mark = p.bind(cow);
            mark.add(16);
            t.assertTrue(SinEngine.cast(p, 1), "R on livestock");
            near(t, p.path().karma(), 1100, "passive livestock yielded detonation karma");
            cow.setHealth(1);
            p.receive(p.damageSources().generic(), 10);
            near(t, mark.pain(), 1, "overkill counted as pain");
            near(t, p.path().karma(), 1100, "passive livestock yielded death karma");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lust")
    public static void theaterDuelAndDetonationWindow(GameTestHelper t) {
        try (var p = new Binder(t).bond("thorn_kiss")) {
            var e = p.enemy(0, 2);
            var second = p.enemy(1, 3);
            p.bind(e).add(18);
            p.bind(second).add(18);
            t.assertTrue(SinEngine.cast(p, 1), "detonate both");
            near(t, p.path().karma(), 1103, "shared two-second ICD");
        }
        try (var p = new Binder(t).bond()) {
            var boss = p.boss();
            p.gift();
            t.assertTrue(SinEngine.cast(p, 4), "B in duel");
            float before = boss.getHealth();
            p.receive(p.damageSources().mobAttack(boss), 10);
            near(t, before - boss.getHealth(), 7.5 * 3.08, "duel keeps single-target retaliation");
            near(t, p.state().get(boss).pain(), 7.5 * 3.08 * 1.5, "duel pain");
            near(t, LustTransferDamage.hit(p, boss, 5, true, false), 6, "duel vulnerability");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lust")
    public static void personalGiftAndLegacySave(GameTestHelper t) {
        try (var p = new Binder(t).bond(BRANCHES)) {
            t.assertTrue(SkillTrees.get(LUST).size() == 12 && !SinEngine.unlock(p, LUST, THEATER), "B purchased");
            var tree = p.path();
            var gift = tree.grantCapstone(THEATER, 4);
            SinEngine.update(p, d -> d.update(LUST, gift));
            t.assertTrue(!p.data().mastered() && !SinEngine.cast(p, 4), "gift bypassed clear");
            SinEngine.update(p, d -> d.defeatLust().update(LUST, tree));
            t.assertTrue(!SinEngine.unlock(p, LUST, THEATER) && !SinEngine.cast(p, 4), "clear bypassed gift");
            var paid = new HashMap<>(gift.unlocked());
            paid.put(THEATER, 1);
            var forged = new PathProgress(1100, 0, tree.earned(), paid, tree.cooldowns(), gift.activeSlots());
            SinEngine.update(p, d -> d.update(LUST, forged));
            t.assertTrue(!p.data().hasTheater() && !SinEngine.cast(p, 4), "paid B accepted");
            SinEngine.update(p, d -> d.update(LUST, gift));
            var data = p.data();
            t.assertTrue(data.mastered() && data.rank(LUST) == 4 && gift.points() == tree.points()
                    && gift.reset().hasGift(THEATER), "free B / respec");
            var json = SinData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow().getAsJsonObject();
            t.assertTrue(SinData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow().equals(data), "save roundtrip");
            json.remove("lust_cleared");
            var old = SinData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
            t.assertTrue(!old.cleared(LUST) && old.rank(LUST) == 3 && !old.mastered(), "legacy save granted B");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lust")
    public static void theaterMirrorsAndEndsOnce(GameTestHelper t) {
        try (var p = new Binder(t).bond()) {
            p.gift();
            var first = p.enemy(0, 2);
            for (int i = 1; i <= 5; i++) p.enemy(i, 2);
            var far = p.enemy(0, 16);
            long now = p.state().now();
            t.assertTrue(SinEngine.cast(p, 4) && p.state().active(), "theater");
            p.step();
            t.assertTrue(p.state().marks().size() == 6 && p.state().get(far) == null, "theater radius / limit");
            near(t, p.receive(p.damageSources().mobAttack(first), 10), 2.5, "theater rate");
            for (var m : p.state().marks()) near(t, m.target().getHealth(), 492.5, "B must mirror, not divide");
            t.assertTrue(SinEngine.cast(p, 4) && !p.state().active() && first.getHealth() < 492.5, "early finale");
            float hp = first.getHealth();
            t.assertTrue(!SinEngine.cast(p, 4) && first.getHealth() == hp, "double finale");
            near(t, p.path().cooldowns().get(THEATER) - now, 1200, "B deadline");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lust")
    public static void mixedBuildAndSealing(GameTestHelper t) {
        try (var p = new Binder(t).bond("thorn_kiss", "shared_agony")) {
            p.gift();
            p.state().shield(5);
            p.bind(p.enemy(0, 3));
            t.assertTrue(SinEngine.select(p, ENVY) && p.state().marks().isEmpty() && p.state().shield() == 0, "path cleanup");
            SinEngine.karma(p, ENVY, 1100, false);
            SinEngine.update(p, d -> d.defeatEnvy().update(ENVY, d.paths().get(ENVY).grantMimicry(4)));
            for (String id : List.of("lust_awakening", "crimson_bond", THEATER)) {
                t.assertTrue(!p.data().hasSkill(LUST, id) && !SinEngine.equip(p, 2, LUST, id), "cross core: " + id);
            }
            t.assertTrue(SinEngine.equip(p, 2, LUST, "thorn_kiss"), "equip cross R");
            near(t, p.state().power(), .7, "active scale");
            near(t, p.state().passive("shared_agony"), .45, "passive scale");
            for (int i = 0; i < 41; i++) p.step();
            t.assertTrue(p.state().gaze() == 0 && p.state().marks().isEmpty(), "borrowed gaze");
            p.enemy(-1, 3);
            p.enemy(1, 3);
            t.assertTrue(SinEngine.cast(p, 2) && p.state().marks().size() == 2, "cross cap");
            near(t, p.state().rate(), .18, "cross transfer ignored fixed rate");
            t.assertTrue(p.path().cooldowns().containsKey("thorn_kiss") && p.data().paths().get(ENVY).cooldowns().isEmpty(),
                    "mixed cooldown owner");
            SinEngine.karma(p, ENVY, 1099, false);
            t.assertTrue(p.state().marks().isEmpty() && !p.data().hasSkill(LUST, "shared_agony"), "seal leaked bonds");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lust")
    public static void whipEnergyAndSmithing(GameTestHelper t) {
        try (var p = new Binder(t).bond()) {
            var level = t.getLevel();
            var stack = new ItemStack(LustItems.WHIP.get());
            p.setItemInHand(InteractionHand.MAIN_HAND, stack);
            p.runway();
            var e = p.enemy(0, 5);
            var mark = p.bind(e);
            mark.add(10);
            near(t, LustItems.energy(stack), 40, "fresh whip");
            stack.use(level, p, InteractionHand.MAIN_HAND);
            near(t, LustItems.energy(stack), 20, "whip cost");
            near(t, p.distanceTo(e), 2, "pull");
            near(t, p.state().get(e).pain(), 7, "whip drains only 30%");
            t.assertTrue(e.getHealth() < 500 && p.getCooldowns().isOnCooldown(stack.getItem()), "whip hit/cooldown");
            stack.use(level, p, InteractionHand.MAIN_HAND);
            near(t, LustItems.energy(stack), 20, "cooldown spent energy");
            SinResonanceManager.pierce(p, e, 1);
            LustTransferDamage.hit(p, e, 2, true, false);
            near(t, LustItems.energy(stack), 20, "secondary damage recharged");
            p.hit(e, 2);
            near(t, LustItems.energy(stack), 26, "marked melee recharge");
            var input = new SmithingRecipeInput(new ItemStack(LustItems.CORE.get()), stack, new ItemStack(LustItems.PETAL.get()));
            var result = level.getRecipeManager().getRecipeFor(RecipeType.SMITHING, input, level).orElseThrow().value()
                    .assemble(input, level.registryAccess());
            t.assertTrue(result.is(LustItems.WHIP.get()) && LustItems.energy(result) == 100
                    && LustItems.energy(stack) == 26, "smithing output / mutated input");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lust")
    public static void shallowCharmAndIcd(GameTestHelper t) {
        try (var p = new Binder(t)) {
            SinEngine.select(p, ENVY);
            p.wear(SinSlots.MARK, new ItemStack(LustItems.MARK.get()));
            t.assertTrue(LustItems.mark(p), "mark slot");
            var e = p.enemy(0, 2);
            var other = p.enemy(-2, 2);
            p.hit(e, 2);
            p.hit(other, 2);
            t.assertTrue(p.state().get(e) != null && p.state().get(other) == null, "shallow charm ICD");
            p.hit(e, 2);
            near(t, p.state().get(e).pain(), 0, "shallow melee charged pain");
            near(t, p.receive(p.damageSources().mobAttack(other), 10), 8.5, "shallow transfer");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lust")
    public static void markedDeathNoBacklash(GameTestHelper t) {
        try (var p = new Binder(t).bond("thorn_kiss", "shared_agony", "devoted_finale")) {
            t.getLevel().addNewPlayer(p);
            p.setHealth(10);
            var doomed = p.enemy(0, 2);
            p.bind(doomed).add(20);
            var heir = p.bind(p.enemy(0, -9));
            doomed.setHealth(1);
            t.assertTrue(SinEngine.cast(p, 1) && !doomed.isAlive(), "R kill");
            p.step();
            near(t, p.getHealth(), 14, "death heal without backlash");
            near(t, heir.pain(), 12, "heir did not inherit 60% of remaining pain");
            near(t, p.state().shield(), 6.25, "death shield or R overkill");
            t.assertTrue(p.state().marks().size() == 1 && p.path().karma() == 1104, "death did not settle exactly once");
            near(t, p.path().cooldowns().get("thorn_kiss") - p.state().now(), 60, "R kill refund");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lust_gaze", timeoutTicks=80)
    public static void gazeThroughBriefOcclusion(GameTestHelper t) {
        var p = new Binder(t);
        var target = p.enemy(0, 5);
        var wall = p.blockPosition().south(2).above();
        // The player is not in the tick list. Drive the public post-tick hook once per real server tick.
        for (int i = 1; i <= 47; i++) {
            int tick = i;
            t.runAfterDelay(tick, () -> {
                try {
                    if (tick == 11) p.stone(wall);
                    if (tick == 18) p.serverLevel().setBlockAndUpdate(wall, p.blocks.get(wall));
                    p.step();
                    if (tick == 10 || tick == 17) near(t, p.state().gaze(), 10, "7-tick obstruction grace");
                    if (tick < 47) t.assertTrue(p.state().marks().isEmpty(), "early charm at tick " + tick);
                    else {
                        var mark = p.state().get(target);
                        t.assertTrue(mark != null && mark.expires == p.state().now() + 300, "40 visible ticks / duration");
                        t.succeed();
                    }
                } catch (RuntimeException | Error failure) { p.close(); throw failure; }
                if (tick == 47) p.close();
            });
        }
    }

    @GameTest(template=EMPTY, batch="lust")
    public static void extendedGazeAndExpiry(GameTestHelper t) {
        try (var p = new Binder(t).bond("silk_step", "scent_snare", "unbroken_thread")) {
            p.wear(SinSlots.RELIC, new ItemStack(LustItems.VEIL.get()));
            // Stay in the test chunk regardless of the randomized origin. A horizontal 23-block ray
            // may leave the ticking area or intersect another test running in the same batch.
            p.setXRot(-90);
            var e = p.enemy(0, 0);
            e.setPos(p.position().add(0, 23, 0));
            t.assertTrue(p.state().aim(28) == e && p.state().aim(20) == null, "extended ray must see only this target");
            near(t, p.state().range(), 28, "extended gaze range");
            for (int i = 0; i < 23; i++) p.step();
            near(t, p.state().gaze(), 23, "visible gaze ticks");
            t.assertTrue(p.state().get(e) == null, "premature extended gaze");
            p.step();
            var mark = p.state().get(e);
            t.assertTrue(mark != null && mark.expires == p.state().now() + 400, "24-tick gaze / veil extension");
            mark.add(20);
            mark.expires = p.state().now();
            p.setXRot(0);
            p.step();
            near(t, p.getHealth(), 18.5, "expiry backlash");
            t.assertTrue(p.state().marks().isEmpty(), "expired mark");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lust")
    public static void allyConfigAndScale(GameTestHelper t) {
        var allies = SinCrownConfig.LUST_ALLOW_ALLY_TRANSFER;
        var scale = SinCrownConfig.LUST_POWER;
        boolean initial = allies.get();
        double power = scale.get();
        try (var p = new Binder(t).bond()) {
            var pet = EntityType.WOLF.create(t.getLevel());
            p.targets.add(pet);
            pet.tame(p);
            pet.setPos(p.position().add(1, 0, 0));
            t.getLevel().addFreshEntity(pet);
            allies.set(false);
            t.assertTrue(p.state().mark(pet) == null, "pet ignored ally opt-out");
            allies.set(true);
            p.bind(pet);
            scale.set(.5);
            near(t, p.state().power(), .7, "configured power");
        } finally {
            allies.set(initial);
            scale.set(power);
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lust_curtain", timeoutTicks=265)
    public static void theaterDeadlineAndReentry(GameTestHelper t) {
        var p = new Binder(t).bond();
        p.gift();
        var e = p.enemy(0, 3);
        long start = p.state().now();
        t.assertTrue(SinEngine.cast(p, 4), "open theater");
        for (int i = 1; i <= 241; i++) {
            int tick = i;
            t.runAfterDelay(tick, () -> {
                try {
                    p.step();
                    long age = p.state().now() - start;
                    if (age < 240) {
                        t.assertTrue(p.state().active() && e.getHealth() == 500, "premature finale");
                    } else {
                        t.assertTrue(!p.state().active() && !SinEngine.cast(p, 4), "reentry during B cooldown");
                        near(t, 500 - e.getHealth(), (12 + .95 * p.getAttributeValue(Attributes.ATTACK_DAMAGE)) * 1.4, "one free R");
                        t.assertTrue(!p.path().cooldowns().containsKey("thorn_kiss"), "free R started a cooldown");
                    }
                    if (tick == 241) {
                        t.assertTrue(age >= 240, "server deadline not reached");
                        p.close();
                        t.succeed();
                    }
                } catch (RuntimeException | Error failure) { p.close(); throw failure; }
            });
        }
    }

    @GameTest(template=EMPTY, batch="lust")
    public static void alliedLeechAndGoldShieldOrder(GameTestHelper t) {
        try (var p = new Binder(t).bond("thorn_vow", "velvet_leech"); var ally = new Binder(t)) {
            var board = t.getLevel().getScoreboard();
            var team = board.addPlayerTeam("lust_allies");
            try {
                board.addPlayerToTeam(p.getScoreboardName(), team);
                board.addPlayerToTeam(ally.getScoreboardName(), team);
                team.setAllowFriendlyFire(false);
                ally.setPos(p.position().add(2, 0, 0));
                p.bind(ally);
                com.sincrown.greed.GreedState.shield(p, 12);
                p.setHealth(12);
                p.receive(p.damageSources().generic(), 10);
                near(t, p.getHealth(), 12, "teammate must shield instead of healing");
                near(t, ally.getHealth(), 15.8, "friendly transfer without amplification");
                near(t, com.sincrown.greed.GreedState.goldShield(p), 6.2, "gold pays only the unredirected remainder");
                near(t, p.state().shield(), 1.05, "caster missing shield");
                near(t, ally.state().shield(), 1.05, "ally missing shield");
                var enemy = p.enemy(0, 3);
                p.bind(enemy);
                p.state().focus(p.state().get(ally));
                ally.state().absorb(1.05f);
                p.receive(p.damageSources().generic(), 10);
                near(t, ally.getHealth(), 15.8 - 5.04 * .7, "focused ally keeps original share");
                near(t, enemy.getHealth(), 500 - 5.04 * .45 * 1.4, "enemy keeps boosted share");
            } finally { board.removePlayerTeam(team); }
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lust")
    public static void snapshotProtocol(GameTestHelper t) {
        var hud = new LustHudPayload(412, 23, 24, 5, .65f, 6.25f, 5000000000L);
        var mark = new LustLinksPayload.Mark(713, 3.25f, 5000000001L, 400, 32769, 2.5f);
        var links = new LustLinksPayload(401, 28, 67.2f, 713, List.of(mark));
        var clear = new LustLinksPayload(401, 20, 0, -1, List.of());
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            LustHudPayload.CODEC.encode(buf, hud);
            LustLinksPayload.CODEC.encode(buf, links);
            LustLinksPayload.CODEC.encode(buf, clear);
            t.assertTrue(hud.equals(LustHudPayload.CODEC.decode(buf)), "HUD roundtrip");
            t.assertTrue(links.equals(LustLinksPayload.CODEC.decode(buf)), "link roundtrip");
            t.assertTrue(clear.equals(LustLinksPayload.CODEC.decode(buf)) && !buf.isReadable(), "unlink roundtrip");
        } finally { buf.release(); }
        t.succeed();
    }
}
