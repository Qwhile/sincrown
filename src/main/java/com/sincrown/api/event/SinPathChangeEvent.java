package com.sincrown.api.event;

import net.minecraft.server.level.ServerPlayer;
import com.sincrown.sin.SinType;
import net.neoforged.bus.api.Event;

/** After the server commits a main path. Old path is null on first awakening. */
public final class SinPathChangeEvent extends Event {
    private final ServerPlayer player;
    private final SinType oldPath;
    private final SinType newPath;

    public SinPathChangeEvent(ServerPlayer player, SinType oldPath, SinType newPath) {
        this.player = player;
        this.oldPath = oldPath;
        this.newPath = newPath;
    }

    public ServerPlayer getPlayer() { return player; }
    public SinType getOldPath() { return oldPath; }
    public SinType getNewPath() { return newPath; }
}
