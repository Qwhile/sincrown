package com.sincrown.sin;

import com.sincrown.data.SinData;
import com.sincrown.data.SinSlots;
import com.sincrown.data.SinWorldData;
import com.sincrown.envy.EnvyCombat;
import com.sincrown.wrath.WrathState;
import com.sincrown.greed.GreedState;
import com.sincrown.network.SinNetwork;
import com.sincrown.skill.SkillActions;
import com.sincrown.skill.SkillNode;
import com.sincrown.skill.SkillTrees;
import java.util.function.UnaryOperator;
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
        var after = operation.apply(before);
        if (before.equals(after)) return false;
        if (before.main().isPresent() && !before.main().equals(after.main())) EnvyCombat.clearPath(player);
        if (!before.main().equals(after.main()) || !after.paths().get(SinType.WRATH).unlocked().keySet()
                .containsAll(before.paths().get(SinType.WRATH).unlocked().keySet())) WrathState.clear(player);
        player.setData(SinData.PLAYER, after);
        if (!before.main().equals(after.main())) SinSlots.refresh(player);
        if (!before.main().equals(after.main()) || !before.paths().get(SinType.GREED).unlocked()
                .equals(after.paths().get(SinType.GREED).unlocked())) GreedState.refresh(player);
        SinNetwork.player(player);
        return true;
    }

    public static boolean select(ServerPlayer player, SinType sin) {
        return ready(player) && SinPath.get(sin).implemented() && update(player, data -> data.select(sin));
    }

    public static void karma(ServerPlayer player, SinType sin, int amount, boolean relative) {
        update(player, data -> {
            var path = data.paths().get(sin);
            return data.update(sin, path.withKarma(relative ? (long) path.karma() + amount : amount));
        });
    }

    public static boolean unlock(ServerPlayer player, SinType sin, String id) {
        if (!ready(player) || !SinPath.get(sin).implemented()) return false;
        var node = SkillTrees.get(sin).get(id);
        if (node == null) return false;
        return update(player, data -> data.main().orElse(null) == sin && data.eligible(sin, node)
                ? data.update(sin, data.paths().get(sin).unlock(node)) : data);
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
        if (!player.server.isSameThread() || !ready(player) || slot < 1 || slot > SkillNode.MAX_SLOTS) return Cast.NOT_READY;
        var data = player.getData(SinData.PLAYER);
        var sin = data.main().orElse(null);
        if (sin == null || !SinPath.get(sin).implemented()) return Cast.NOT_READY;
        var path = data.paths().get(sin);
        var id = path.activeSlots().get(Integer.toString(slot));
        if (id == null) return Cast.NOT_READY;
        var node = SkillTrees.get(sin).get(id);
        long now = player.server.overworld().getGameTime();
        if (!data.eligible(sin, node)) return Cast.NOT_READY;
        if (sin == SinType.ENVY && id.equals("envy_phantom") && EnvyCombat.hasMirror(player))
            return path.canCast(node, slot, Long.MAX_VALUE) && EnvyCombat.swap(player) ? Cast.SUCCESS : Cast.NOT_READY;
        if (sin == SinType.ENVY && slot == 3 && id.equals("pilfer_boon") && EnvyCombat.hasStolenSkill(player)) {
            if (!path.canCast(node, slot, Long.MAX_VALUE)) return Cast.NOT_READY;
            if (EnvyCombat.castStolenSkill(player)) return Cast.SUCCESS;
            return com.sincrown.wrath.WrathEcho.SKILLS.stream().anyMatch(key -> EnvyCombat.ownsEcho(player, key))
                    ? Cast.REJECTED : Cast.NOT_READY;
        }
        if (!path.canCast(node, slot, now)) return Cast.NOT_READY;
        Runnable action = SkillActions.prepare(player, sin, node.action());
        if (action == null) return sin == SinType.WRATH ? Cast.REJECTED : Cast.NOT_READY;
        // Commit before invoking effects so combat callbacks cannot bypass cooldown or lose rewards.
        if (!update(player, current -> current.update(sin, path.startCooldown(node, now)))) return Cast.NOT_READY;
        action.run();
        return Cast.SUCCESS;
    }

    public static boolean completeDimension(MinecraftServer server, SinType sin) {
        if (!server.isSameThread() || !SinWorldData.get(server).complete(sin)) return false;
        SinNetwork.worldChanged(server);
        return true;
    }
}
