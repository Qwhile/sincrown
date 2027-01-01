package com.sincrown.test;

import com.mojang.authlib.GameProfile;
import com.sincrown.SinCrown;
import com.sincrown.api.event.*;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.data.SinWorldData;
import com.sincrown.envy.EnvyCombat;
import com.sincrown.greed.GreedState;
import com.sincrown.greed.GreedVault;
import com.sincrown.registry.Milestones;
import com.sincrown.sin.*;
import com.sincrown.wrath.WrathState;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegisterEvent;

import static com.sincrown.sin.SinType.*;

@GameTestHolder
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = SinCrown.MODID)
public final class ModpackApiTests {
    private static final String EMPTY = "bastion/mobs/empty";
    private static EntityType<Zombie> foreign;

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(Registries.ENTITY_TYPE, ResourceLocation.parse("packtest:brute"), () ->
                foreign = EntityType.Builder.<Zombie>of(Zombie::new, MobCategory.MONSTER).sized(.6f, 1.95f).build("packtest:brute"));
    }

    @SubscribeEvent
    public static void attributes(EntityAttributeCreationEvent event) {
        event.put(foreign, Zombie.createAttributes().build());
    }

    // Use an actual advancement tracker, not FakePlayerAdvancements (award is a no-op there).
    private static final class Hero extends ServerPlayer implements AutoCloseable {
        private final EmbeddedChannel channel;
        Hero(GameTestHelper t, SinType path) {
            super(t.getLevel().getServer(), t.getLevel(), new GameProfile(UUID.randomUUID(), "Api" + path.name()),
                    ClientInformation.createDefault());
            var wire = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(wire);
            connection = new ServerGamePacketListenerImpl(server, wire, this, CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override public void send(Packet<?> packet) {}
            };
            setPos(t.absolutePos(new BlockPos(1, 18, 1)).getBottomCenter());
            serverLevel().addNewPlayer(this);
            SinEngine.select(this, path);
            SinEngine.unlock(this, path, path.getSerializedName() + "_awakening");
        }
        boolean earned(String id) {
            return getAdvancements().getOrStartProgress(server.getAdvancements().get(SinCrown.id(id))).isDone();
        }
        Zombie target() {
            var e = foreign.create(serverLevel());
            e.setPos(position().add(0, 0, 2));
            e.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
            e.getAttribute(Attributes.ARMOR).setBaseValue(0);
            e.setHealth(200);
            return e;
        }
        @Override public void close() {
            for (var drop : serverLevel().getEntitiesOfClass(ItemEntity.class, getBoundingBox().inflate(8),
                    e -> getUUID().equals(e.getTarget()))) drop.discard();
            serverLevel().removePlayerImmediately(this, Entity.RemovalReason.DISCARDED);
            channel.finishAndReleaseAll();
        }
    }

    @GameTest(template=EMPTY, batch="pack_api")
    public static void optionalSilverAndBlacklist(GameTestHelper t) {
        t.assertTrue(GreedVault.price(new ItemStack(Items.BRICK)) == 12, "optional silver tag");
        t.assertTrue(GreedVault.price(new ItemStack(Items.NETHER_BRICK)) == 0, "blacklist must win over silver");
        t.assertTrue(GreedVault.price(new ItemStack(Items.DIAMOND_BLOCK)) == 360
                && GreedVault.price(new ItemStack(Items.AMETHYST_SHARD)) == 4, "vanilla price drift");
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="pack_api")
    public static void foreignEnemyAndBossTags(GameTestHelper t) {
        var e = foreign.create(t.getLevel());
        var config = SinCrownConfig.CROSS_MOD_ELITES;
        boolean prior = config.get();
        try {
            config.set(true);
            e.getAttribute(Attributes.MAX_HEALTH).setBaseValue(79);
            t.assertTrue(!SinTargets.isElite(e), "below threshold");
            e.getAttribute(Attributes.MAX_HEALTH).setBaseValue(80);
            t.assertTrue(SinTargets.isElite(e) && !SinTargets.isBoss(e), "foreign high HP enemy");
            config.set(false);
            t.assertTrue(!SinTargets.isElite(e), "config opt out");
            var boss = EntityType.ILLUSIONER.create(t.getLevel());
            t.assertTrue(SinTargets.isBoss(boss) && SinTargets.isElite(boss), "explicit boss must override config");
        } finally { config.set(prior); }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="pack_api")
    public static void finiteDamageAndImmunity(GameTestHelper t) {
        try (var p = new Hero(t, ENVY); var other = new Hero(t, GREED)) {
            var e = p.target();
            for (float bad : new float[]{Float.NaN, Float.POSITIVE_INFINITY, -10}) {
                SinResonanceManager.pierce(p, e, bad);
                EnvyCombat.shadow(p, e, bad);
                e.hurt(p.damageSources().playerAttack(p), bad);
                t.assertTrue(e.getHealth() == 200, "invalid damage escaped " + bad);
            }
            var immune = EntityType.SILVERFISH.create(t.getLevel());
            t.assertTrue(!SinResonanceManager.hit(p, immune) && !SinResonanceManager.hit(other, immune), "immune relay");
            float hp = immune.getHealth();
            SinResonanceManager.pierce(p, immune, 2);
            t.assertTrue(immune.getHealth() == hp - 2, "immunity suppressed unrelated pierce");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="pack_api")
    public static void foreignWeaponProcs(GameTestHelper t) {
        var key = ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.parse("packtest:slash"));
        for (var path : List.of(ENVY, GREED, WRATH)) try (var p = new Hero(t, path)) {
            var e = p.target();
            p.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STICK));
            e.hurt(new DamageSource(p.registryAccess().holderOrThrow(key), p), 3);
            t.assertTrue(switch (path) {
                case ENVY -> EnvyCombat.essenceUntil(p) > p.level().getGameTime();
                case GREED -> GreedState.goldShield(p) > 0;
                case WRATH -> WrathState.embers(p, e) == 1;
                default -> false;
            }, "missing foreign weapon proc: " + path);
        }
        t.succeed();
    }
    @GameTest(template=EMPTY, batch="pack_api")
    public static void worldAndPersonalEvents(GameTestHelper t) {
        var server = t.getLevel().getServer();
        var storage = server.overworld().getDataStorage();
        var previous = SinWorldData.get(server);
        storage.set("sincrown_world", new SinWorldData());
        var clears = new ArrayList<SinDimensionClearEvent>();
        var tiers = new ArrayList<SinTierChangeEvent>();
        Consumer<SinDimensionClearEvent> clear = clears::add;
        Consumer<SinTierChangeEvent> tier = tiers::add;
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(SinDimensionClearEvent.class, clear);
        bus.addListener(SinTierChangeEvent.class, tier);
        try (var p = new Hero(t, ENVY); var other = new Hero(t, GREED)) {
            var offline = UUID.randomUUID();
            var ids = Set.of(p.getUUID(), offline);
            SinEngine.completeDimension(server, ENVY, ids);
            var hit = clears.getFirst();
            t.assertTrue(hit.isWorldFirst() && hit.getPlayers().equals(Set.of(p)) && hit.getFirstClearIds().equals(ids)
                    && hit.getOldTier() == 1 && hit.getNewTier() == 2, "first clear snapshot");
            var access = t.getLevel().registryAccess();
            storage.set("sincrown_world", SinWorldData.load(SinWorldData.get(server).save(new CompoundTag(), access), access));
            SinEngine.completeDimension(server, ENVY, ids);
            var world = SinWorldData.get(server);
            t.assertTrue(world.tier(p) == 2 && world.tier(other) == 1 && world.won(ENVY, offline)
                    && world.encounterTier(List.of(other)) == 2
                    && com.sincrown.network.SyncSinWorldS2CPayload.forPlayer(other).tier() == 1, "tier leaked to bystander");
            var newcomer = other.getUUID();
            SinEngine.completeDimension(server, ENVY, Set.of(newcomer, offline, p.getUUID()));
            t.assertTrue(world.tier(p) == 2 && world.tier(other) == 2, "personal first clear on replay");
            t.assertTrue(clears.size() == 2 && !clears.getLast().isWorldFirst()
                    && clears.getLast().getFirstClearIds().equals(Set.of(newcomer)) && tiers.size() == 1
                    && tiers.getFirst().getOldTier() == 1 && tiers.getFirst().getNewTier() == 2, "replay or tier duplication");
            for (var path : SinType.values()) if (path != PRIDE) SinEngine.completeDimension(server, path, Set.of(p.getUUID()));
            t.assertTrue(world.tier(p) == 7 && world.tier(other) == 2, "six-realm personal tier");
        } finally {
            bus.unregister(clear);
            bus.unregister(tier);
            storage.set("sincrown_world", previous);
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="pack_api")
    public static void worldCrownAdvancements(GameTestHelper t) {
        checkThreeCrowns(t, GREED);
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="pack_api")
    public static void gluttonyCountsForThreeCrowns(GameTestHelper t) {
        checkThreeCrowns(t, GLUTTONY);
        t.succeed();
    }

    private static void checkThreeCrowns(GameTestHelper t, com.sincrown.sin.SinType third) {
        var server = t.getLevel().getServer();
        var storage = server.overworld().getDataStorage();
        var previous = SinWorldData.get(server);
        storage.set("sincrown_world", new SinWorldData());
        try (var p = new Hero(t, GREED)) {
            SinWorldData.get(server).setTier(6);
            Milestones.refresh(p);
            t.assertTrue(!p.earned("two_crowns") && !p.earned("three_crowns"), "override alone must not grant clears");
            SinEngine.completeDimension(server, WRATH);
            SinEngine.completeDimension(server, ENVY);
            Milestones.refresh(p);
            t.assertTrue(p.earned("two_crowns") && !p.earned("three_crowns"), "two realms");
            SinEngine.completeDimension(server, third);
            Milestones.refresh(p);
            t.assertTrue(p.earned("three_crowns"), "third realm: " + third);
        } finally { storage.set("sincrown_world", previous); }
    }

    @GameTest(template=EMPTY, batch="pack_api")
    public static void armoredAbsorptionDoesNotReenter(GameTestHelper t) {
        try (var a = new Hero(t, ENVY); var b = new Hero(t, WRATH)) {
            var e = a.target();
            e.getAttribute(Attributes.ARMOR).setBaseValue(30);
            e.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(20);
            e.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(64);
            e.setAbsorptionAmount(40);
            var calls = new ArrayList<SinResonanceEvent>();
            Consumer<SinResonanceEvent> listener = event -> {
                if (event.getTarget() != e) return;
                calls.add(event);
                event.setDamage(12);
            };
            NeoForge.EVENT_BUS.addListener(SinResonanceEvent.class, listener);
            try {
                SinResonanceManager.hit(a, e);
                SinResonanceManager.hit(b, e);
                t.assertTrue(e.getHealth() == 200 && e.getAbsorptionAmount() == 28 && calls.size() == 2
                        && calls.getLast().getDamage() == 0, "pierce must respect absorption and report zero HP loss");
                float pierce = 40 * (1 + WrathState.power(b).attack());
                SinResonanceManager.pierce(b, e, 40);
                t.assertTrue(Math.abs(200-e.getHealth() - (pierce-28)) < .001 && e.getAbsorptionAmount() == 0 && calls.size() == 2
                        && WrathState.embers(b, e) == 0, "secondary damage re-entered combat hooks");
            } finally { NeoForge.EVENT_BUS.unregister(listener); }
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="pack_api")
    public static void adjustablePairAndTrinity(GameTestHelper t) {
        try (var a = new Hero(t, ENVY); var b = new Hero(t, GREED); var c = new Hero(t, WRATH)) {
            var target = a.target();
            var events = new ArrayList<SinResonanceEvent>();
            Consumer<SinResonanceEvent> listener = event -> {
                if (event.getTarget() != target) return;
                events.add(event);
                event.setDamage(event.isTrinity() ? 13 : 7);
                event.setDamage(Float.NaN);
                event.setDamage(-1);
            };
            NeoForge.EVENT_BUS.addListener(SinResonanceEvent.class, listener);
            try {
                SinResonanceManager.hit(a, target);
                SinResonanceManager.hit(b, target);
                t.assertTrue(events.size() == 2 && events.getFirst().getPhase() == SinResonanceEvent.Phase.PRE
                        && events.getFirst().getPaths().equals(Set.of(ENVY, GREED)) && events.getLast().getDamage() == 7
                        && target.getHealth() == 193 && !a.earned("tri_sin_resonance"), "pair modification");
                SinResonanceManager.hit(c, target);
                t.assertTrue(events.size() == 4 && events.getLast().getPhase() == SinResonanceEvent.Phase.POST
                        && events.getLast().getPlayers().equals(Set.of(a, b, c)) && events.getLast().isTrinity()
                        && events.getLast().getDamage() == 13 && target.getHealth() == 180, "trinity modification");
                for (var p : List.of(a, b, c)) t.assertTrue(p.earned("tri_sin_resonance"), "missing participant award");
            } finally { NeoForge.EVENT_BUS.unregister(listener); }
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="pack_api")
    public static void pathAndCommandResults(GameTestHelper t) throws Exception {
        var server = t.getLevel().getServer();
        var source = server.createCommandSourceStack().withSuppressedOutput();
        var commands = server.getCommands().getDispatcher();
        var storage = server.overworld().getDataStorage();
        var previous = SinWorldData.get(server);
        storage.set("sincrown_world", new SinWorldData());
        var changes = new ArrayList<SinPathChangeEvent>();
        Consumer<SinPathChangeEvent> listener = changes::add;
        NeoForge.EVENT_BUS.addListener(SinPathChangeEvent.class, listener);
        try (var p = new Hero(t, ENVY)) {
            SinEngine.select(p, WRATH);
            SinEngine.select(p, WRATH);
            t.assertTrue(changes.size() == 2 && changes.getFirst().getOldPath() == null
                    && changes.getLast().getOldPath() == ENVY && changes.getLast().getNewPath() == WRATH, "path event count");
            t.assertTrue(commands.execute("sincrown tier add 2", source) == 3
                    && commands.execute("sincrown tier get", source) == 3, "Brigadier tier result");
            t.assertTrue(commands.execute("sincrown tier add 2147483647", source) == 7
                    && commands.execute("sincrown tier add -2147483648", source) == 1, "tier overflow");
            t.assertTrue(commands.execute("sincrown stats", source.withEntity(p)) == 1
                    && commands.execute("sincrown guidance reset", source.withEntity(p)) == 1, "player commands");
            t.assertTrue(!commands.getRoot().getChild("sincrown").canUse(source.withPermission(1)), "operator gate");
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
            storage.set("sincrown_world", previous);
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="pack_api")
    public static void clearEnvyCommand(GameTestHelper t) {
        var server = t.getLevel().getServer();
        var storage = server.overworld().getDataStorage();
        var previous = SinWorldData.get(server);
        var world = new SinWorldData();
        storage.set("sincrown_world", world);
        try (var p = new Hero(t, ENVY)) {
            var source = p.createCommandSourceStack().withPermission(2);
            server.getCommands().performPrefixedCommand(source, "sincrown boss clear envy");
            var data = p.getData(com.sincrown.data.SinData.PLAYER);
            t.assertTrue(data.envyCleared() && world.tier() == 2 && !data.paths().get(ENVY).hasMimicryGift()
                    && p.getInventory().countItem(com.sincrown.registry.EnvyItems.CORE.get()) == 1
                    && p.getInventory().countItem(com.sincrown.registry.EnvyItems.MARK.get()) == 1, "personal clear and loot");
            server.getCommands().performPrefixedCommand(source, "sincrown boss clear envy sanctum");
            t.assertTrue(world.tier() == 2 && p.earned("faceless_mimic")
                    && p.getData(com.sincrown.data.SinData.PLAYER).paths().get(ENVY).hasMimicryGift(), "sanctum and milestone");
        } finally { storage.set("sincrown_world", previous); }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="pack_api")
    public static void sovereignBaseStats(GameTestHelper t) {
        var level = t.getLevel();
        var bosses = List.of(com.sincrown.envy.MirrorMob.FACELESS.get().create(level),
                com.sincrown.treasury.TreasuryMob.SOVEREIGN.get().create(level),
                com.sincrown.fissure.FissureMob.BEHEMOTH.get().create(level));
        int[] health = {680,740,780}, shield = {240,240,260};
        for (int i=0; i<bosses.size(); i++) {
            LivingEntity boss = bosses.get(i);
            boss.setAbsorptionAmount(300);
            t.assertTrue(boss.getAbsorptionAmount() == shield[i] && boss.getMaxHealth() == health[i],
                    boss.getType() + " health/ward: " + boss.getMaxHealth() + "/" + boss.getAbsorptionAmount());
            boss.discard();
        }
        t.succeed();
    }
}
