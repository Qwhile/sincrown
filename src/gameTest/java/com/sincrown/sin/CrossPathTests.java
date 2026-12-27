package com.sincrown.sin;

import com.mojang.authlib.GameProfile;
import com.sincrown.SinCrown;
import com.sincrown.api.event.SinResonanceEvent;
import com.sincrown.data.PathProgress;
import com.sincrown.data.SinData;
import com.sincrown.data.SinSlots;
import com.sincrown.data.SinWorldData;
import com.sincrown.gluttony.GluttonyState;
import com.sincrown.greed.GreedState;
import com.sincrown.lust.LustState;
import com.sincrown.registry.*;
import com.sincrown.sloth.SlothInput;
import com.sincrown.sloth.SlothState;
import com.sincrown.wrath.WrathState;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;

import static com.sincrown.sin.SinType.*;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class CrossPathTests {
    private static final String EMPTY = "bastion/mobs/empty";
    private static final List<SinType> PARTNERS = List.of(ENVY, GREED, WRATH, GLUTTONY);

    // FakePlayer's advancement tracker ignores awards. Use a real tracker with a silent connection.
    private static final class Hero extends ServerPlayer implements AutoCloseable {
        final EmbeddedChannel channel;
        final List<Husk> targets = new ArrayList<>();
        final List<SinResonanceEvent> events = new ArrayList<>();
        final Consumer<SinResonanceEvent> listener = e -> {
            if (e.getPlayers().contains(this)) events.add(e);
        };
        Hero(GameTestHelper t, SinType path) {
            super(t.getLevel().getServer(), t.getLevel(), new GameProfile(UUID.randomUUID(), "Dream" + path.name()),
                    ClientInformation.createDefault());
            var wire = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(wire);
            connection = new ServerGamePacketListenerImpl(server, wire, this, CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override public void send(Packet<?> packet) {}
            };
            setPos(t.absolutePos(new BlockPos(1, 18, 1)).getBottomCenter());
            setYRot(0);
            setXRot(0);
            serverLevel().addNewPlayer(this);
            SinEngine.select(this, path);
            SinEngine.karma(this, path, 1100, false);
            SinEngine.unlock(this, path, path.getSerializedName() + "_awakening");
            NeoForge.EVENT_BUS.addListener(SinResonanceEvent.class, listener);
        }
        @Override public boolean canHarmPlayer(Player other) { return false; }
        boolean earned(String id) {
            return getAdvancements().getOrStartProgress(server.getAdvancements().get(SinCrown.id(id))).isDone();
        }
        PathProgress path(SinType type) { return getData(SinData.PLAYER).paths().get(type); }
        Husk target() {
            var e = EntityType.HUSK.create(serverLevel());
            e.setPos(position().add(0, 0, 2));
            e.setNoAi(true);
            e.setNoGravity(true);
            e.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);
            e.getAttribute(Attributes.ARMOR).setBaseValue(0);
            e.setHealth(500);
            targets.add(e);
            serverLevel().addFreshEntity(e);
            return e;
        }
        void mark(int slot, Item item) {
            CuriosApi.getCuriosInventory(this).orElseThrow().getStacksHandler(SinSlots.MARK).orElseThrow()
                    .getStacks().setStackInSlot(slot, item == null ? ItemStack.EMPTY : new ItemStack(item));
        }
        void hit(LivingEntity e) {
            e.invulnerableTime = 0;
            e.hurt(damageSources().playerAttack(this), 2);
        }
        boolean tap(int slot) {
            return SlothInput.press(this, slot, 1) && SlothInput.release(this, slot, 1, false);
        }
        List<ItemEntity> drops() {
            return serverLevel().getEntitiesOfClass(ItemEntity.class, getBoundingBox().inflate(10), e -> getUUID().equals(e.getTarget()));
        }
        @Override public void close() {
            NeoForge.EVENT_BUS.unregister(listener);
            targets.forEach(Entity::discard);
            drops().forEach(Entity::discard);
            serverLevel().removePlayerImmediately(this, Entity.RemovalReason.DISCARDED);
            channel.finishAndReleaseAll();
        }
    }

    @GameTest(template=EMPTY, batch="slumber_pairs")
    public static void slumberPairsBothOrders(GameTestHelper t) {
        for (var path : PARTNERS) for (boolean first : List.of(true, false)) {
            try (var s = new Hero(t, SLOTH); var ally = new Hero(t, path)) {
                var target = s.target();
                var side = s.target();
                side.setPos(target.position().add(2, 0, 0));
                if (path == GLUTTONY) s.setHealth(10);
                (first ? s : ally).hit(target);
                (first ? ally : s).hit(target);
                t.assertTrue(s.events.size() == 2 && s.events.getFirst().getPhase() == SinResonanceEvent.Phase.PRE
                        && s.events.getLast().getPhase() == SinResonanceEvent.Phase.POST
                        && s.events.getLast().getPlayers().equals(Set.of(s, ally))
                        && s.events.getLast().getPaths().equals(Set.of(SLOTH, path)) && s.events.getLast().getDamage() > 0
                        && target.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) && s.path(SLOTH).karma() == 1108, "pair " + path + "/" + first);
                switch (path) {
                    case ENVY -> t.assertTrue(ally.getAbsorptionAmount() >= 4, "reflection ward");
                    case GREED -> t.assertTrue(GreedState.goldShield(s) == 5 && GreedState.goldShield(ally) == 7
                            && ally.drops().stream().anyMatch(e -> e.getItem().is(Items.GOLD_NUGGET) && e.getItem().getCount() == 2), "shared gold");
                    case WRATH -> t.assertTrue(WrathState.bloodShield(s) == 4 && side.getHealth() < 500
                            && side.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
                            && !SinResonanceManager.hit(first ? s : ally, side), "shockwave re-entered relay");
                    case GLUTTONY -> t.assertTrue(s.getHealth() == 14 && GluttonyState.shield(s) == 4
                            && GluttonyState.mass(ally) >= 20, "feast recovery");
                    default -> throw new AssertionError(path);
                }
                s.hit(target);
                ally.hit(target);
                t.assertTrue(s.events.size() == 2 && s.path(SLOTH).karma() == 1108, "target lock " + path);
                if (path == WRATH) {
                    float before = side.getHealth();
                    var next = s.target();
                    s.hit(next);
                    ally.hit(next);
                    t.assertTrue(s.events.size() == 4 && side.getHealth() == before, "overlapping shockwaves stacked");
                }
            }
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="slumber_casts")
    public static void slumberActiveRelay(GameTestHelper t) {
        for (boolean first : List.of(true, false)) try (var s = new Hero(t, SLOTH); var e = new Hero(t, ENVY)) {
            t.assertTrue(SinEngine.unlock(s, SLOTH, "inert_poise") && SinEngine.unlock(s, SLOTH, "heavy_slump")
                    && SinEngine.unlock(e, ENVY, "peering_eye") && SinEngine.unlock(e, ENVY, "pilfer_boon"), "unlock");
            var target = s.target();
            long now = t.getLevel().getGameTime();
            t.assertTrue(first ? s.tap(1) : SinEngine.cast(e, 3), "first cast");
            target.invulnerableTime = 0;
            t.assertTrue(first ? SinEngine.cast(e, 3) : s.tap(1), "second cast");
            t.assertTrue(s.events.size() == 2 && s.events.getLast().getTarget() == target
                    && s.path(SLOTH).cooldowns().get("heavy_slump") == now + 50
                    && e.path(ENVY).cooldowns().get("pilfer_boon") == now + 130, "cast relay / refund " + first);
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="slumber_marks")
    public static void slumberCuriosBothDirections(GameTestHelper t) {
        for (var path : PARTNERS) try (var p = new Hero(t, path); var s = new Hero(t, SLOTH)) {
            p.mark(0, SlothItems.MARK.get());
            var target = p.target();
            p.hit(target);
            p.hit(target);
            t.assertTrue(p.events.isEmpty(), "unprimed sloth mark " + path);
            for (int i = 0; i < 60; i++) NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(p));
            p.hit(target);
            t.assertTrue(p.events.size() == 2 && p.events.getLast().getPlayers().equals(Set.of(p))
                    && p.events.getLast().getPaths().equals(Set.of(SLOTH, path)), "rested mark " + path);
            p.hit(p.target());
            t.assertTrue(p.events.size() == 2, "spent mark reused");
            s.mark(0, switch (path) {
                case ENVY -> EnvyItems.MARK.get();
                case GREED -> GreedItems.MARK.get();
                case WRATH -> WrathItems.MARK.get();
                case GLUTTONY -> GluttonyItems.MARK.get();
                default -> throw new AssertionError(path);
            });
            var other = s.target();
            s.hit(other);
            s.hit(other);
            t.assertTrue(s.events.size() == 2 && s.events.getLast().getPaths().equals(Set.of(SLOTH, path))
                    && s.path(SLOTH).karma() == 1104, "sloth main " + path);
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="slumber_loadout")
    public static void slumberEquippedCrossCast(GameTestHelper t) {
        try (var e = new Hero(t, ENVY)) {
            SinEngine.update(e, d -> d.defeatEnvy().update(ENVY, d.paths().get(ENVY).grantMimicry(4)).grantChaotic(1));
            t.assertTrue(SinEngine.unlock(e, SLOTH, "heavy_slump") && SinEngine.unlock(e, ENVY, "peering_eye")
                    && SinEngine.unlock(e, ENVY, "pilfer_boon"), "cross purchase");
            var target = e.target();
            t.assertTrue(!e.tap(1) && e.events.isEmpty(), "unbound sloth cast");
            t.assertTrue(SinEngine.equip(e, 1, SLOTH, "heavy_slump") && e.tap(1), "bound sloth cast");
            t.assertTrue(e.events.size() == 2 && e.events.getLast().getPaths().equals(Set.of(SLOTH, ENVY))
                    && e.events.getLast().getTarget() == target, "missing cross pair");
            t.assertTrue(SinEngine.equip(e, 1, ENVY, "pilfer_boon"), "replace loadout");
            SinResonanceManager.skill(e, e.target(), SLOTH);
            t.assertTrue(e.events.size() == 2, "unequipped cross cast counted");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="slumber_solo_trinity")
    public static void slumberRestedTrinity(GameTestHelper t) {
        try (var p = new Hero(t, ENVY)) {
            SinEngine.update(p, d -> d.defeatWrath().defeatSloth());
            p.mark(0, SlothItems.MARK.get());
            p.mark(1, WrathItems.MARK.get());
            var target = p.target();
            p.hit(target);
            t.assertTrue(p.events.isEmpty(), "wearing marks was enough");
            for (int i = 0; i < 60; i++) NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(p));
            p.hit(target);
            t.assertTrue(p.events.size() == 2 && p.events.getLast().isTrinity()
                    && p.events.getLast().getPlayers().equals(Set.of(p))
                    && p.events.getLast().getPaths().equals(Set.of(ENVY, SLOTH, WRATH)), "rested mark trinity");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="slumber_trinity")
    public static void slumberTrinityAndWindow(GameTestHelper t) {
        try (var s = new Hero(t, SLOTH); var e = new Hero(t, ENVY); var w = new Hero(t, WRATH)) {
            for (int i = 0; i < 5; i++) {
                var target = s.target();
                e.hit(target);
                s.hit(target);
                w.hit(target);
                t.assertTrue(s.events.size() == (i + 1) * 4 && s.events.getLast().isTrinity()
                        && s.events.getLast().getPaths().equals(Set.of(SLOTH, ENVY, WRATH)), "trinity swallowed by pair lock");
                if (i == 0) t.assertTrue(s.path(SLOTH).karma() == 1123 && s.earned("tri_sin_resonance"), "first trinity");
                if (i == 1) t.assertTrue(s.path(SLOTH).karma() == 1140, "35-point soft threshold");
            }
            t.assertTrue(s.path(SLOTH).karma() == 1150, "50-point rolling cap");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="slumber_boss")
    public static void slumberFallbackAndLegality(GameTestHelper t) {
        try (var s = new Hero(t, SLOTH); var w = new Hero(t, WRATH)) {
            var boss = EntityType.WITHER.create(t.getLevel());
            boss.setPos(s.position().add(0, 0, 2));
            boss.getAttribute(Attributes.ARMOR).setBaseValue(0);
            SinResonanceManager.hit(w, boss);
            t.assertTrue(SinResonanceManager.hit(s, boss) && !boss.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "boss stasis");
            float hp = boss.getHealth();
            s.hit(boss);
            t.assertTrue(Math.abs(hp - boss.getHealth() - 2.3f) < .001f, "missing boss exposure");
            boss.discard();
            var target = s.target();
            SinResonanceManager.hit(w, target);
            w.setPos(s.position().add(70, 0, 0));
            t.assertTrue(!SinResonanceManager.hit(s, target) && !SinResonanceManager.hit(s, w), "remote relay / PvP");
            w.setPos(s.position());
            var fresh = s.target();
            SinResonanceManager.pierce(s, fresh, 3);
            SinResonanceManager.echo(s, fresh, 3);
            fresh.hurt(s.damageSources().thorns(s), 10);
            t.assertTrue(!SinResonanceManager.hit(w, fresh) && s.events.size() == 2, "passive damage seeded relay");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="slumber_crowns")
    public static void slumberDoubleCrown(GameTestHelper t) {
        for (boolean solo : List.of(true, false)) try (var s = new Hero(t, SLOTH); var w = new Hero(t, WRATH)) {
            long now = t.getLevel().getGameTime();
            SinEngine.update(s, d -> d.defeatSloth().update(SLOTH, d.paths().get(SLOTH).grantCapstone(PathProgress.ETERNAL_SLUMBER, 4)));
            if (solo) s.mark(0, WrathItems.MARK.get());
            else {
                SinEngine.update(w, d -> d.defeatWrath().update(WRATH, d.paths().get(WRATH).grantCapstone(PathProgress.INCARNATE, 4)));
                t.assertTrue(SinEngine.cast(w, 4), "wrath B");
            }
            t.assertTrue(s.tap(4) && SlothState.ultimate(s) && CrossSkills.dualUntil(s) == now + 160
                    && CrossSkills.dualUntil(w) == (solo ? 0 : now + 160), "slumber dual " + solo);
            var target = s.target();
            SinResonanceManager.pierce(s, target, 10);
            t.assertTrue(Math.abs(500 - target.getHealth() - 11.5f) < .001f, "dual damage applied twice");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="garden_pairs")
    public static void gardenPairsBothOrders(GameTestHelper t) {
        for (var path : List.of(ENVY, GREED, WRATH, GLUTTONY, SLOTH)) for (boolean first : List.of(true, false)) {
            try (var l = new Hero(t, LUST); var ally = new Hero(t, path)) {
                t.assertTrue(SinEngine.unlock(l, LUST, "crimson_bond"), "learn bond");
                var target = l.target();
                var state = LustState.of(l);
                var edge = state.mark(target);
                var side = l.target();
                side.setPos(target.position().add(3, 0, 0));
                state.mark(side);
                if (path == WRATH || path == GLUTTONY) l.setHealth(10);
                (first ? l : ally).hit(target);
                (first ? ally : l).hit(target);
                float meleePain = 2 * 1.21f * .25f;
                t.assertTrue(l.events.size() == 2 && l.events.getFirst().getPhase() == SinResonanceEvent.Phase.PRE
                        && l.events.getLast().getPhase() == SinResonanceEvent.Phase.POST && l.events.getLast().getDamage() > 0
                        && l.events.getLast().getPaths().equals(Set.of(LUST, path)) && l.events.getLast().getPlayers().equals(Set.of(l, ally))
                        && Math.abs(edge.pain() - 6 - meleePain) < .001 && l.path(LUST).karma() == 1108, "garden pair " + path + "/" + first);
                switch (path) {
                    case ENVY -> t.assertTrue(side.getHealth() < 500 && ally.getAbsorptionAmount() >= 4, "mirror and ward");
                    case GREED -> t.assertTrue(GreedState.goldShield(l) == 5 && ally.drops().stream()
                            .anyMatch(e -> e.getItem().is(Items.GOLD_NUGGET)), "gold shield and drop");
                    case WRATH -> t.assertTrue(WrathState.bloodShield(l) == 4 && l.getHealth() == 14, "blood ward and heal");
                    case GLUTTONY -> t.assertTrue(GluttonyState.shield(l) == 4 && l.getHealth() == 14
                            && GluttonyState.mass(ally) >= 20, "feast healing and mass");
                    case SLOTH -> t.assertTrue(state.shield() == 4 && target.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "stillness");
                    default -> throw new AssertionError(path);
                }
                l.hit(target);
                ally.hit(target);
                t.assertTrue(l.events.size() == 2 && Math.abs(edge.pain() - 6 - 2 * meleePain) < .001, "pair lock or reaction recursion");
            }
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="garden_relays")
    public static void gardenSkillsMarksAndMixedBuild(GameTestHelper t) {
        for (boolean first : List.of(true, false)) try (var l = new Hero(t, LUST); var ally = new Hero(t, ENVY)) {
            var target = l.target();
            t.assertTrue(SinEngine.unlock(l, LUST, "crimson_bond") && SinEngine.unlock(l, LUST, "thorn_kiss"), "learn R");
            if (!first) ally.hit(target);
            t.assertTrue(SinEngine.cast(l, 1), "cast R");
            if (first) ally.hit(target);
            t.assertTrue(l.events.size() == 2 && l.events.getLast().getPaths().equals(Set.of(LUST, ENVY)), "skill relay");
        }
        try (var ally = new Hero(t, WRATH)) {
            ally.mark(0, LustItems.MARK.get());
            var target = ally.target();
            ally.hit(target);
            t.assertTrue(ally.events.size() == 2 && ally.events.getLast().getPlayers().equals(Set.of(ally))
                    && ally.events.getLast().getPaths().equals(Set.of(WRATH, LUST)), "shallow charm proc");
            ally.hit(ally.target());
            t.assertTrue(ally.events.size() == 2, "shallow cooldown bypass");
        }
        try (var ally = new Hero(t, ENVY)) {
            SinEngine.update(ally, d -> d.defeatEnvy().update(ENVY, d.paths().get(ENVY).grantMimicry(4)).grantChaotic(1));
            var target = ally.target();
            t.assertTrue(SinEngine.unlock(ally, LUST, "thorn_kiss") && SinEngine.equip(ally, 1, LUST, "thorn_kiss")
                    && SinEngine.cast(ally, 1), "equip cross R");
            t.assertTrue(ally.events.size() == 2 && ally.events.getLast().getPaths().equals(Set.of(LUST, ENVY))
                    && ally.events.getLast().getTarget() == target, "missing mixed pair");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="garden_trinity")
    public static void gardenThirdPathAndKarmaWindow(GameTestHelper t) {
        try (var l = new Hero(t, LUST); var g = new Hero(t, GREED); var s = new Hero(t, SLOTH)) {
            for (int i = 0; i < 5; i++) {
                var target = l.target();
                l.hit(target);
                g.hit(target);
                s.hit(target);
                t.assertTrue(l.events.size() == (i + 1) * 4 && l.events.getLast().isTrinity()
                        && l.events.getLast().getPaths().equals(Set.of(LUST, GREED, SLOTH)), "trinity after pair lock");
                if (i == 0) t.assertTrue(l.earned("tri_sin_resonance") && l.path(LUST).karma() == 1123, "first trinity");
                if (i == 1) t.assertTrue(l.path(LUST).karma() == 1140, "window beyond 35");
            }
            t.assertTrue(l.path(LUST).karma() == 1150, "Lust bypassed shared karma cap");
        }
        try (var l = new Hero(t, LUST); var w = new Hero(t, WRATH)) {
            LustState.of(l).theater();
            LustState.of(l).finish();
            CrossSkills.crown(w, WRATH, w.level().getGameTime() + 240);
            t.assertTrue(CrossSkills.dualUntil(l) == 0, "expired theater paired");
            LustState.of(l).theater();
            t.assertTrue(CrossSkills.dualUntil(l) > l.level().getGameTime(), "active theater did not pair");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="slumber_world")
    public static void anyThreeOfSixCrowns(GameTestHelper t) {
        var paths = SinResonanceManager.PATHS;
        t.assertTrue(paths.size() == 6 && paths.contains(SLOTH) && paths.contains(LUST) && paths.containsAll(PARTNERS), "six paths");
        var server = t.getLevel().getServer();
        var storage = server.overworld().getDataStorage();
        var previous = SinWorldData.get(server);
        try {
            for (int i = 0; i < paths.size(); i++) for (int j = i + 1; j < paths.size(); j++) for (int k = j + 1; k < paths.size(); k++) {
                storage.set("sincrown_world", new SinWorldData());
                try (var p = new Hero(t, SLOTH)) {
                    SinEngine.completeDimension(server, paths.get(i));
                    SinEngine.completeDimension(server, paths.get(j));
                    SinEngine.completeDimension(server, paths.get(j));
                    SinWorldData.get(server).setTier(6);
                    Milestones.world(p);
                    t.assertTrue(!p.earned("three_crowns"), "duplicate or tier counted as third realm");
                    SinEngine.completeDimension(server, paths.get(k));
                    Milestones.world(p);
                    t.assertTrue(p.earned("three_crowns") && SinWorldData.get(server).cleared().size() == 3,
                            "three crowns " + List.of(paths.get(i), paths.get(j), paths.get(k)));
                }
            }
        } finally { storage.set("sincrown_world", previous); }
        t.succeed();
    }
}
