package com.sincrown.firmament;

import com.sincrown.data.SinWorldData;
import com.sincrown.pride.PrideItems;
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
import static com.sincrown.sin.SinType.PRIDE;

/** World victory, per-kill shares and permanent gifts have different lifetimes. */
public final class LuciferRewards {
    private LuciferRewards() {}

    static void complete(ServerLevel level, Set<UUID> contributors) {
        var server = level.getServer();
        if (!server.isSameThread() || contributors.isEmpty()) return;
        var winners = Set.copyOf(contributors);
        var world = SinWorldData.get(server);
        com.sincrown.pride.Pride.realmVictory(server, winners);
        // Reserve the entire party before any player-specific inventory or advancement hooks.
        for (var id : winners) world.reservePride(id);
        for (var id : winners) {
            var player = server.getPlayerList().getPlayer(id);
            if (player == null && level.getPlayerByUUID(id) instanceof ServerPlayer local) player = local;
            if (player != null) claim(player);
        }
    }

    public static void claim(ServerPlayer p) {
        if (!p.server.isSameThread() || !p.isAlive() || p.isRemoved() || p.isSpectator()) return;
        int count = SinWorldData.get(p.server).claimPride(p.getUUID());
        if (count <= 0) return;
        SinEngine.update(p, data -> data.update(PRIDE,
                data.paths().get(PRIDE).grantCapstone("eclipse_throne", 4)));
        for (int i = 0; i < count; i++) for (var item : List.of(PrideItems.MARK, PrideItems.CORE)) {
            var stack = new ItemStack(item.get());
            if (!p.addItem(stack) && !stack.isEmpty()) {
                var drop = p.drop(stack, false);
                if (drop != null) drop.setTarget(p.getUUID());
            }
        }
        Milestones.refresh(p);
        p.displayClientMessage(Component.translatable("firmament.sincrown.reward", count), false);
        ModSounds.unlock(p);
    }
}
