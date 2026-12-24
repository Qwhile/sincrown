package com.sincrown.network;

import com.sincrown.SinCrown;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.EnumMap;
import java.util.Map;

/** First frame replaces the cache. A zero in a subsequent sparse frame explicitly clears a value. */
public record PlayerStatsHudPayload(boolean reset, Map<Field, Float> values) implements CustomPacketPayload {
    public enum Field {
        ATTACK, SPEED, ARMOR, TOUGHNESS, GUARD, SHIELD, MOVE, DAMAGE, WEALTH,
        HEALTH, COST_R, COST_V, COST_Z, COST_B, CAP, ULT_CAP, FREE, BUDGET, COMBAT,
        OVERLOAD, RUSH, INCARNATE, ANVIL, CROWN, MIMICRY, DUAL, TRINITY, TEMPER, PAIR, VORTEX, ESSENCE,
        BASE, BORROW, FURNACE, FUNDED, STOLEN, GOLD, BLOOD, ABSORPTION, CROSS, RAW_ATTACK, AFFINITY, MASK, LENS, BRACE, ENVY_MARK, GREED_MARK, WRATH_MARK, MAX_HP, MAW_SHIELD, MASS, VARIETY, MAW_SCALE, FEAST, ECLIPSE, GLUTTONY_MARK;
        static { if (values().length > 63) throw new IllegalStateException("HUD mask overlaps reset bit"); }
        public static final Field[] COSTS = {COST_R, COST_V, COST_Z, COST_B};
    }
    public PlayerStatsHudPayload { values = Map.copyOf(values); }
    public float get(Field key) { return values.getOrDefault(key, 0f); }
    public PlayerStatsHudPayload delta(PlayerStatsHudPayload last) {
        if (last == null) return this;
        var changed = new EnumMap<Field, Float>(Field.class);
        values.forEach((k, v) -> { if (last.get(k) != v) changed.put(k, v); });
        return new PlayerStatsHudPayload(false, changed);
    }
    public static final Type<PlayerStatsHudPayload> TYPE = new Type<>(SinCrown.id("stats_hud"));
    public static final StreamCodec<ByteBuf, PlayerStatsHudPayload> CODEC = StreamCodec.of((b, msg) -> {
        long mask = msg.reset ? Long.MIN_VALUE : 0;
        for (var key : msg.values.keySet()) mask |= 1L << key.ordinal();
        b.writeLong(mask);
        for (var key : Field.values()) if (msg.values.containsKey(key)) b.writeFloat(msg.get(key));
    }, b -> {
        long mask = b.readLong();
        var values = new EnumMap<Field, Float>(Field.class);
        for (var key : Field.values()) if ((mask & (1L << key.ordinal())) != 0) values.put(key, b.readFloat());
        return new PlayerStatsHudPayload(mask < 0, values);
    });
    @Override public Type<PlayerStatsHudPayload> type() { return TYPE; }
}
