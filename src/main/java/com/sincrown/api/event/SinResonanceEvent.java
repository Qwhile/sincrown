package com.sincrown.api.event;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.server.level.ServerPlayer;
import java.util.Set;
import com.sincrown.sin.SinType;
import net.neoforged.bus.api.Event;

/** One pair or trinity. Damage is the proposed base in PRE and primary target HP loss in POST. */
public final class SinResonanceEvent extends Event {
    private final Phase phase;
    private final ServerPlayer trigger;
    private final LivingEntity target;
    private final Set<SinType> paths;
    private final Set<ServerPlayer> players;
    private float damage;

    public SinResonanceEvent(Phase phase, ServerPlayer trigger, LivingEntity target,
            Set<SinType> paths,
            Set<ServerPlayer> players, float damage) {
        this.phase = phase;
        this.trigger = trigger;
        this.target = target;
        this.paths = Set.copyOf(paths);
        this.players = Set.copyOf(players);
        this.damage = damage;
    }

    public Phase getPhase() { return phase; }
    public ServerPlayer getTrigger() { return trigger; }
    public LivingEntity getTarget() { return target; }
    public Set<SinType> getPaths() { return paths; }
    public Set<ServerPlayer> getPlayers() { return players; }
    public float getDamage() { return damage; }

    public enum Phase { PRE, POST }
    public boolean isTrinity() { return paths.size() == 3; }

    /** Zero suppresses damage only. Ignore invalid input and writes to completed events. */
    public void setDamage(float amount) {
        if (phase == Phase.PRE && Float.isFinite(amount) && amount >= 0) damage = amount;
    }
}
