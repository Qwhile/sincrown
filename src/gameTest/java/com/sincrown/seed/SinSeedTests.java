package com.sincrown.seed;

import com.mojang.authlib.GameProfile;
import com.sincrown.SinCrown;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.data.SinData;
import com.sincrown.envy.MirrorMob;
import com.sincrown.seed.SinSeed.Grade;
import com.sincrown.sin.SinEngine;
import com.sincrown.sin.SinTargets;
import com.sincrown.sin.SinType;
import com.sincrown.slumber.SlumberMob;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = SinCrown.MODID)
public final class SinSeedTests {
    private static final String EMPTY = "bastion/mobs/empty";

    // Other combat fixtures require repeatable damage across consecutive casts. Never ship this hook.
    @SubscribeEvent
    public static void deterministicTargets(ServerStartedEvent event) {
        if (event.getServer() instanceof GameTestServer) SinCrownConfig.SIN_SEED_CHANCE.set(0.0);
    }

    @GameTest(template = EMPTY, batch = "seed_distribution")
    public static void distributionAndDimensions(GameTestHelper t) {
        var chance = SinCrownConfig.SIN_SEED_CHANCE;
        var random = RandomSource.create(712849);
        int[] counts = new int[Grade.values().length];
        for (int i = 0; i < 200000; i++) counts[SinSeeds.roll(random, chance.getDefault()).ordinal()]++;
        double[] expected = {.20, .56, .16, .064, .016};
        for (int i = 0; i < counts.length; i++) t.assertTrue(Math.abs(counts[i]/200000.0 - expected[i]) < .003,
                "grade distribution: " + Grade.values()[i] + "=" + counts[i]);
        double old = chance.get();
        try {
            chance.set(1.0);
            for (var dimension : List.of(Level.OVERWORLD, Level.NETHER, Level.END)) {
                var level = t.getLevel().getServer().getLevel(dimension);
                var cow = EntityType.COW.create(level);
                cow.setPos(0, 100, 0);
                level.addFreshEntity(cow);
                t.assertTrue(cow.getData(SinData.SEED).sleeping(), "not seeded in " + dimension);
                cow.discard();
            }
        } finally { chance.set(old); }
        t.succeed();
    }

    private static <T extends Mob> T host(GameTestHelper t, EntityType<T> type, Vec3 pos, Grade grade) {
        var mob = type.create(t.getLevel());
        mob.setNoAi(true);
        mob.setNoGravity(true);
        mob.setPersistenceRequired();
        mob.setPos(pos);
        t.getLevel().addFreshEntity(mob);
        t.assertTrue(mob.getData(SinData.SEED).rolled(), "unrolled " + type);
        mob.setData(SinData.SEED, SinSeed.dormant(grade));
        return mob;
    }

    private static FakePlayer player(GameTestHelper t, int height) {
        var p = new FakePlayer(t.getLevel(), new GameProfile(UUID.randomUUID(), "SeedTest"));
        // Only the 1x1 template's chunk is guaranteed to tick. Keep hosts and adjacent spawns inside it.
        var origin = t.absolutePos(new BlockPos(0, height, 0));
        p.setPos(new ChunkPos(origin).getMiddleBlockPosition(origin.getY()).getBottomCenter());
        SinEngine.select(p, SinType.WRATH);
        return p;
    }

    private static List<Mob> natives(FakePlayer p) {
        return p.serverLevel().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(30), mob ->
                BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getNamespace().equals(SinCrown.MODID));
    }

    @GameTest(template = EMPTY, batch = "seed_persistence")
    public static void rolledOnce(GameTestHelper t) {
        var p = player(t, 50);
        var chance = SinCrownConfig.SIN_SEED_CHANCE;
        double old = chance.get();
        try {
            chance.set(0.0);
            var cow = EntityType.COW.create(t.getLevel());
            cow.setPos(p.position());
            t.getLevel().addFreshEntity(cow);
            t.assertTrue(cow.getData(SinData.SEED).equals(SinSeed.dormant(Grade.NONE)), "miss must be recorded");
            var saved = cow.saveWithoutId(new CompoundTag());
            cow.discard();
            chance.set(1.0);
            var loaded = EntityType.COW.create(t.getLevel());
            loaded.load(saved);
            loaded.setUUID(UUID.randomUUID());
            t.getLevel().addFreshEntity(loaded);
            t.assertTrue(loaded.getData(SinData.SEED).equals(SinSeed.dormant(Grade.NONE)), "miss rerolled on load");
            loaded.discard();
            t.assertTrue(!SinSeeds.eligible(p) && !SinSeeds.eligible(EntityType.WITHER.create(t.getLevel()))
                    && !SinSeeds.eligible(SlumberMob.KEEPER.get().create(t.getLevel()))
                    && !SinSeeds.eligible(SlumberMob.WEAVER.get().create(t.getLevel()))
                    && !SinSeeds.eligible(MirrorMob.MIRROR.get().create(t.getLevel()))
                    && !SinSeeds.eligible(MirrorMob.STALKER.get().create(t.getLevel())), "technical exclusions");
        } finally { chance.set(old); }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "seed_cast")
    public static void castAndFallen(GameTestHelper t) {
        var p = player(t, 50);
        // The 30-block query can include the previous batch's arena. Count only new births.
        var existing = natives(p).stream().map(Entity::getUUID).collect(java.util.stream.Collectors.toSet());
        SinEngine.karma(p, SinType.WRATH, 1100, false);
        for (var id : List.of("wrath_awakening", "blood_furnace", "blood_cleave"))
            t.assertTrue(SinEngine.unlock(p, SinType.WRATH, id), id);
        var wolf = host(t, EntityType.WOLF, p.position().add(0, 4, 0), Grade.FALLEN);
        wolf.tame(p);
        wolf.setCustomName(Component.literal("Luna"));
        var trader = host(t, EntityType.WANDERING_TRADER, p.position().add(0, 7, 0), Grade.GUILTY);
        var safe = host(t, EntityType.COW, p.position().add(0, 10, 0), Grade.INNOCENT);
        var villager = host(t, EntityType.VILLAGER, p.position().add(0, 13, 0), Grade.GUILTY);
        t.assertTrue(!SinEngine.cast(p, 4) && !wolf.getData(SinData.SEED).awakened(), "failed cast awakened");
        t.assertTrue(SinEngine.cast(p, 1) && trader.isInvulnerable() && wolf.isInvulnerable() && villager.isInvulnerable(), "protected host");
        var saved = wolf.saveWithoutId(new CompoundTag());
        var restored = EntityType.WOLF.create(t.getLevel());
        restored.load(saved);
        t.assertTrue(restored.getData(SinData.SEED).equals(wolf.getData(SinData.SEED)), "pending transformation lost");
        wolf.discard();
        restored.setUUID(UUID.randomUUID());
        t.getLevel().addFreshEntity(restored);
        var late = host(t, EntityType.PIG, p.position().add(0, 2, 0), Grade.GUILTY);
        SinEngine.karma(p, SinType.ENVY, 1, true);
        t.assertTrue(!late.getData(SinData.SEED).awakened(), "cooldown did not cover karma");
        t.runAfterDelay(26, () -> t.assertTrue(trader.isAlive() && trader.isInvulnerable(), "short windup"));
        t.runAfterDelay(30, () -> {
            t.assertTrue(!trader.isAlive() && !villager.isAlive() && safe.getData(SinData.SEED).sleeping(), "ordinary grades");
            t.assertTrue(restored.isAlive() && !restored.isInvulnerable() && restored.hasEffect(MobEffects.DAMAGE_BOOST)
                    && !SinSeeds.awaken(restored, Optional.empty()), "fallen did not survive exactly once");
            var spawns = natives(p).stream().filter(e -> !existing.contains(e.getUUID())).toList();
            t.assertTrue(spawns.size() == 3, "expected three births, got " + spawns);
            t.assertTrue(spawns.stream().noneMatch(e -> SinTargets.isBoss(e) || e.hasData(SinData.SEED)), "boss or recursive seed: " + spawns);
            spawns.forEach(Entity::discard);
            List.of(restored, late, safe).forEach(Entity::discard);
            t.succeed();
        });
    }

    @GameTest(template = EMPTY, batch = "seed_wave", timeoutTicks = 110)
    public static void primeWave(GameTestHelper t) {
        var p = player(t, 50);
        var prime = host(t, EntityType.COW, p.position(), Grade.PRIME);
        var chain = host(t, EntityType.PIG, p.position().add(0, 20, 0), Grade.PRIME);
        var outside = host(t, EntityType.COW, p.position().add(0, 24, 0), Grade.INNOCENT);
        var fallen = host(t, EntityType.COW, p.position().add(0, 18, 0), Grade.FALLEN);
        var group = new ArrayList<Mob>();
        for (int i = 1; i <= 16; i++) group.add(host(t, EntityType.CHICKEN, p.position().add(0, i, 0), Grade.INNOCENT));
        SinEngine.karma(p, SinType.WRATH, -1, true);
        t.assertTrue(!prime.getData(SinData.SEED).awakened(), "negative karma");
        SinEngine.karma(p, SinType.WRATH, 1, true);
        t.assertTrue(prime.isInvulnerable() && !SinSeeds.awaken(prime, Optional.empty()), "not reserved exactly once");
        t.runAfterDelay(35, () -> t.assertTrue(prime.isAlive() && group.stream().noneMatch(e -> e.getData(SinData.SEED).awakened()), "early wave"));
        t.runAfterDelay(38, () -> {
            t.assertTrue(!prime.isAlive() && group.stream().allMatch(e -> e.getData(SinData.SEED).awakened()), "capped wave");
            t.assertTrue(chain.getData(SinData.SEED).hatch().orElseThrow().delay() == 12
                    && group.getFirst().getData(SinData.SEED).hatch().orElseThrow().delay() <= 3, "wrong wave travel");
            t.assertTrue(natives(p).stream().anyMatch(e -> e.getAttribute(Attributes.MAX_HEALTH).hasModifier(SinCrown.id("prime_seed"))), "weak prime");
        });
        t.runAfterDelay(86, () -> {
            t.assertTrue(!chain.isAlive() && group.stream().noneMatch(Entity::isAlive), "incomplete replacement");
            t.assertTrue(fallen.isAlive() && fallen.getData(SinData.SEED).awakened() && outside.getData(SinData.SEED).sleeping(), "secondary wave or dead fallen");
            natives(p).forEach(Entity::discard);
            fallen.discard();
            outside.discard();
            t.succeed();
        });
    }
}
