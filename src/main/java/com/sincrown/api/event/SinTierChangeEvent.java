package com.sincrown.api.event;

import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.Event;

/** Posted once after a real world tier transition, including operator overrides. */
public final class SinTierChangeEvent extends Event {
    private final MinecraftServer server;
    private final int oldTier;
    private final int newTier;

    public SinTierChangeEvent(MinecraftServer server, int oldTier, int newTier) {
        this.server = server;
        this.oldTier = oldTier;
        this.newTier = newTier;
    }

    public MinecraftServer getServer() { return server; }
    public int getOldTier() { return oldTier; }
    public int getNewTier() { return newTier; }
}
