package com.sincrown.sin;

import com.sincrown.api.event.SinDimensionClearEvent;
import com.sincrown.api.event.SinPathChangeEvent;
import com.sincrown.data.SinData;
import com.sincrown.seed.SinSeeds;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.data.SinSlots;
import com.sincrown.data.SinWorldData;
import com.sincrown.envy.EnvyCombat;
import com.sincrown.wrath.WrathState;
import com.sincrown.greed.GreedState;
import com.sincrown.lust.LustState;
import com.sincrown.network.SinNetwork;
import com.sincrown.skill.SkillActions;
import com.sincrown.skill.SkillNode;
import com.sincrown.skill.SkillTrees;
import java.util.function.UnaryOperator;
import java.util.Set;
import java.util.HashSet;
import java.util.UUID;
import net.neoforged.neoforge.common.NeoForge;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;

/** Server-thread entry points shared by packets, combat events and operator commands. */
public final class SinEngine {
    private SinEngine() {}

    private static boolean ready(ServerPlayer player) {
        return !player.level().isClientSide && player.isAlive() && !player.isSpectator() && !player.isRemoved();
    }

    public static boolean update(ServerPlayer player, UnaryOperator<SinData> operation) {
        if (player.level().isClientSide || !player.server.isSameThread()) return false;
        var before = player.getData(SinData.PLAYER);
        var after = operation.apply(before).reconcile(SinCrownConfig.CHAOTIC_KARMA_PER_POINT.get());
        if (before.equals(after)) return false;
        boolean changed = !before.main().equals(after.main());
        boolean sealed = before.mastered() && !after.mastered();
        if (changed || sealed) {
            EnvyCombat.clearPath(player);
            GreedState.clearPath(player);
            WrathState.clear(player);
            CrossSkills.clear(player);
            SinResonanceManager.clear(player);
            CrownEffects.clear(player);
            CombatHud.reset(player);
        } else if (!after.paths().get(SinType.WRATH).unlocked().keySet()
                .containsAll(before.paths().get(SinType.WRATH).unlocked().keySet())) WrathState.clear(player);
        if (changed || sealed || !after.paths().get(SinType.GLUTTONY).unlocked().keySet()
                .containsAll(before.paths().get(SinType.GLUTTONY).unlocked().keySet()))
            com.sincrown.gluttony.GluttonyState.clear(player);
        if (changed || sealed || !after.paths().get(SinType.SLOTH).unlocked().keySet()
                .containsAll(before.paths().get(SinType.SLOTH).unlocked().keySet())
                || before.hasSlumber() && !after.hasSlumber() || !before.loadouts().equals(after.loadouts()))
            com.sincrown.sloth.SlothState.clear(player);
        if (changed || sealed || !after.paths().get(SinType.LUST).unlocked().keySet()
                .containsAll(before.paths().get(SinType.LUST).unlocked().keySet())
                || before.hasTheater() && !after.hasTheater() || !before.loadouts().equals(after.loadouts()))
            LustState.clear(player);
        if (changed || !after.paths().get(SinType.PRIDE).unlocked().keySet()
                .containsAll(before.paths().get(SinType.PRIDE).unlocked().keySet())) com.sincrown.pride.Pride.clear(player);
        player.setData(SinData.PLAYER, after);
        if (changed) SinSlots.refresh(player);
        boolean mainKarma = after.main().isPresent() && before.paths().get(after.main().get()).karma()
                != after.paths().get(after.main().get()).karma();
        if (changed || sealed || !before.paths().get(SinType.GREED).unlocked()
                .equals(after.paths().get(SinType.GREED).unlocked())) GreedState.refresh(player);
        else if (mainKarma && after.main().get() == SinType.GREED) GreedState.refresh(player, false);
        if (!before.mastered() && after.mastered() && after.paths().entrySet().stream().anyMatch(e ->
                e.getKey() != after.main().get() && (e.getValue().karma() > 0 || e.getValue().unlocked().keySet().stream().anyMatch(SinData::branch)))) {
            player.sendSystemMessage(Component.translatable("track.sincrown.convergence", after.chaoticKarma(),
                    after.chaoticEarned() - before.chaoticEarned()));
            com.sincrown.registry.ModSounds.resonate(player.serverLevel(), player);
            player.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.TOTEM_OF_UNDYING,
                    player.getX(), player.getY(.6), player.getZ(), 42, .55, .7, .55, .12);
        }
        if (changed || sealed || mainKarma || before.mastered() != after.mastered()) CombatHud.refresh(player);
        SinNetwork.player(player);
        if (changed) NeoForge.EVENT_BUS.post(new SinPathChangeEvent(player, before.main().orElse(null), after.main().orElse(null)));
        return true;
    }

    public static boolean select(ServerPlayer player, SinType sin) {
        return ready(player) && SinPath.get(sin).implemented() && update(player, data -> data.select(sin));
    }

    public static void karma(ServerPlayer player, SinType sin, int amount, boolean relative) {
        if (!player.server.isSameThread()) return;
        int before = player.getData(SinData.PLAYER).paths().get(sin).karma();
        if (update(player, data -> {
            var path = data.paths().get(sin);
            return data.update(sin, path.withKarma(relative ? path.karma() + SinCrownConfig.karmaGain(amount) : amount));
        }) && player.getData(SinData.PLAYER).paths().get(sin).karma() > before) SinSeeds.trigger(player);
    }

    public static boolean unlock(ServerPlayer player, SinType sin, String id) {
        if (!ready(player) || !SinPath.get(sin).implemented()) return false;
        var node = SkillTrees.get(sin).get(id);
        if (node == null || node.requiredRealms() > SinWorldData.get(player.server).cleared().size()) return false;
        if (player.getData(SinData.PLAYER).main().orElse(null) != sin)
            return update(player, data -> data.unlockChaotic(sin, id, SkillTrees.get(sin)));
        return update(player, data -> data.eligible(sin, node)
                ? data.update(sin, data.paths().get(sin).unlock(node)) : data);
    }

    public static boolean equip(ServerPlayer player, int slot, SinType source, String skill) {
        if (slot < 1 || slot > 3 || !ready(player) || !player.server.isSameThread() || !SinPath.get(source).implemented()) return false;
        var node = SkillTrees.get(source).get(skill);
        if (node == null || !node.id().equals(node.action())) return false;
        return update(player, data -> data.equip(slot, source, node));
    }

    public static boolean cast(ServerPlayer player, int slot) {
        return attempt(player, slot) == Cast.SUCCESS;
    }

    public static void castWithFeedback(ServerPlayer player, int slot) {
        if (attempt(player, slot) == Cast.NOT_READY)
            player.displayClientMessage(Component.translatable("message.sincrown.not_ready"), true);
    }

    private enum Cast { SUCCESS, NOT_READY, REJECTED }

    private static Cast attempt(ServerPlayer player, int slot) {
        var result = execute(player, slot);
        if (result == Cast.SUCCESS) SinSeeds.trigger(player);
        return result;
    }

    private static Cast execute(ServerPlayer player, int slot) {
        if (!player.server.isSameThread() || !ready(player) || slot < 1 || slot > SkillNode.MAX_SLOTS) return Cast.NOT_READY;
        var data = player.getData(SinData.PLAYER);
        var binding = data.binding(slot);
        if (binding == null || !com.sincrown.sloth.SlothInput.permits(player, slot)) return Cast.NOT_READY;
        var sin = binding.source();
        var id = binding.id();
        var path = data.paths().get(sin);
        var node = SkillTrees.get(sin).get(id);
        long now = player.server.overworld().getGameTime();
        if (node == null || node.slot() < 1 || (node.slot() == 4) != (slot == 4)
                || !id.equals(node.action()) || !SinPath.get(sin).implemented()) return Cast.NOT_READY;
        if (data.skillMode(sin, id) == SinData.SkillMode.MAIN
                && (!data.eligible(sin, node) || !path.canCast(node, node.slot(), Long.MAX_VALUE))) return Cast.NOT_READY;
        if (node.requiredRealms() > SinWorldData.get(player.server).cleared().size()) return Cast.NOT_READY;
        if (sin == SinType.PRIDE && slot == 4 && com.sincrown.pride.Pride.finish(player)) return feedback(player, id);
        // Recast closes the active theater without replacing its original cooldown.
        if (sin == SinType.LUST && slot == 4) {
            var state = LustState.of(player);
            if (state.active()) {
                state.finish();
                return feedback(player, id);
            }
        }
        if (sin == SinType.ENVY && id.equals("envy_phantom") && EnvyCombat.hasMirror(player)) {
            if (!EnvyCombat.swap(player)) return Cast.NOT_READY;
            CrownEffects.afterCast(player);
            return feedback(player, id);
        }
        if (sin == SinType.ENVY && id.equals("pilfer_boon") && EnvyCombat.hasStolenSkill(player)) {
            if (EnvyCombat.castStolenSkill(player)) return Cast.SUCCESS;
            return com.sincrown.wrath.WrathEcho.SKILLS.stream().anyMatch(key -> EnvyCombat.ownsEcho(player, key))
                    ? Cast.REJECTED : Cast.NOT_READY;
        }
        boolean free = com.sincrown.command.SinCommands.noCooldown(player.getUUID());
        if (!free && path.cooldowns().getOrDefault(id, 0L) > now) return Cast.NOT_READY;
        Runnable action = SkillActions.prepare(player, binding);
        if (action == null) return sin == SinType.WRATH ? Cast.REJECTED : Cast.NOT_READY;
        com.sincrown.sloth.SlothBow.interrupt(player);
        // Commit before invoking effects so combat callbacks cannot bypass cooldown or lose rewards.
        boolean mainSloth = sin == SinType.SLOTH && data.main().orElse(null) == sin;
        // The debug no-cooldown mode casts without committing a timer at all.
        if (!free && !update(player, current -> current.update(sin, path.startCooldown(node, now, mainSloth)))) return Cast.NOT_READY;
        if (slot == 4) {
            com.sincrown.sloth.SlothCombat.cast(player, action);
            if (sin != SinType.PRIDE) CrownEffects.start(player, sin);
        } else CrownEffects.cast(player, () -> com.sincrown.sloth.SlothCombat.cast(player, action));
        if (!free && slot < 4) CrossSkills.link(player, binding, now);
        if (!free) PackCombat.arm(player);
        return feedback(player, node.action());
    }

    private static Cast feedback(ServerPlayer player, String id) {
        com.sincrown.sloth.SlothState.activity(player);
        CombatHud.cast(player, id);
        return Cast.SUCCESS;
    }

    public static boolean completeDimension(MinecraftServer server, SinType sin) {
        return completeDimension(server, sin, Set.of());
    }

    /** Commit the victory before distributing loot; a deferred claim is not a second victory. */
    public static boolean completeDimension(MinecraftServer server, SinType sin, Set<UUID> contributors) {
        if (!server.isSameThread() || sin == SinType.PRIDE) return false;
        var world = SinWorldData.get(server);
        int old = world.tier();
        var online = new HashSet<ServerPlayer>();
        var first = new HashSet<UUID>();
        for (var id : contributors) {
            var player = server.getPlayerList().getPlayer(id);
            if (player == null) for (var level : server.getAllLevels()) {
                if (level.getPlayerByUUID(id) instanceof ServerPlayer local) { player = local; break; }
            }
            if (player != null) online.add(player);
            if (world.recordWinner(sin, id) && (player == null || !player.getData(SinData.PLAYER).cleared(sin))) first.add(id);
        }
        boolean worldFirst = world.complete(sin);
        if (worldFirst || !first.isEmpty()) SinNetwork.worldChanged(server);
        if (worldFirst || !first.isEmpty()) NeoForge.EVENT_BUS.post(new SinDimensionClearEvent(
                server, sin, old, world.tier(), worldFirst, online, contributors, first));
        return worldFirst;
    }
}
