package com.sincrown.garden;

import com.sincrown.data.PathProgress;
import com.sincrown.data.SinWorldData;
import com.sincrown.registry.LustItems;
import com.sincrown.registry.Milestones;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.SinEngine;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import static com.sincrown.sin.SinType.LUST;

/** World victory, per-kill shares and permanent gifts have different lifetimes. */
public final class AsmodeusRewards {
    private AsmodeusRewards() {}

    static void complete(ServerLevel level, Set<UUID> contributors) {
        var server = level.getServer();
        if (!server.isSameThread() || contributors.isEmpty()) return;
        var winners = Set.copyOf(contributors);
        var world = SinWorldData.get(server);
        SinEngine.completeDimension(server, LUST, winners);
        com.sincrown.pride.Pride.realmVictory(server, winners);
        // Reserve the entire party before any player-specific inventory or advancement hooks.
        for (var id : winners) world.reserveLust(id);
        for (var id : winners) {
            var player = server.getPlayerList().getPlayer(id);
            if (player == null && level.getPlayerByUUID(id) instanceof ServerPlayer local) player = local;
            if (player != null) claim(player);
        }
    }

    public static void claim(ServerPlayer p) {
        if (!p.server.isSameThread() || !p.isAlive() || p.isRemoved() || p.isSpectator()) return;
        int count = SinWorldData.get(p.server).claimLust(p.getUUID());
        if (count <= 0) return;
        SinEngine.update(p, data -> data.defeatLust().update(LUST,
                data.paths().get(LUST).grantCapstone(PathProgress.THEATER, 4)));
        for (int i = 0; i < count; i++) for (var item : List.of(LustItems.MARK, LustItems.CORE)) {
            var stack = new ItemStack(item.get());
            if (!p.addItem(stack) && !stack.isEmpty()) {
                var drop = p.drop(stack, false);
                if (drop != null) drop.setTarget(p.getUUID());
            }
        }
        Milestones.refresh(p);
        p.displayClientMessage(Component.translatable("garden.sincrown.reward", count), false);
        ModSounds.unlock(p);
    }
}
