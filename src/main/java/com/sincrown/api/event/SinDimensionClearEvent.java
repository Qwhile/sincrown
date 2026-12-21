package com.sincrown.api.event;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import java.util.Set;
import com.sincrown.sin.SinType;
import java.util.UUID;
import net.neoforged.bus.api.Event;

/** One victory snapshot. Players are online contributors; ID sets include offline contributors. */
public final class SinDimensionClearEvent extends Event {
    private final MinecraftServer server;
    private final SinType path;
    private final int oldTier;
    private final int newTier;
    private final boolean worldFirst;
    private final Set<ServerPlayer> players;
    private final Set<UUID> contributorIds;
    private final Set<UUID> firstClearIds;

    public SinDimensionClearEvent(MinecraftServer server, SinType path, int oldTier, int newTier,
            boolean worldFirst,
            Set<ServerPlayer> players,
            Set<UUID> contributorIds,
            Set<UUID> firstClearIds) {
        this.server = server;
        this.path = path;
        this.oldTier = oldTier;
        this.newTier = newTier;
        this.worldFirst = worldFirst;
        this.players = Set.copyOf(players);
        this.contributorIds = Set.copyOf(contributorIds);
        this.firstClearIds = Set.copyOf(firstClearIds);
    }

    public MinecraftServer getServer() { return server; }
    public SinType getPath() { return path; }
    public int getOldTier() { return oldTier; }
    public int getNewTier() { return newTier; }
    public boolean isWorldFirst() { return worldFirst; }
    public Set<ServerPlayer> getPlayers() { return players; }
    public Set<UUID> getContributorIds() { return contributorIds; }
    public Set<UUID> getFirstClearIds() { return firstClearIds; }
}
