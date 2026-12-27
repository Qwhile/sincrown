package com.sincrown.network;

import com.sincrown.SinCrown;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Private to the caster. The server owns line-of-sight, gaze progress and transfer rate. */
public record LustHudPayload(int gazeId, int gazeTicks, int gazeRequired, int limit, float transfer,
                             float shield, long theaterEnd) implements CustomPacketPayload {
    public static final Type<LustHudPayload> TYPE = new Type<>(SinCrown.id("lust_hud"));
    public static final StreamCodec<FriendlyByteBuf, LustHudPayload> CODEC = StreamCodec.of((buf, hud) -> {
        buf.writeVarInt(hud.gazeId);
        buf.writeVarInt(hud.gazeTicks);
        buf.writeVarInt(hud.gazeRequired);
        buf.writeVarInt(hud.limit);
        buf.writeFloat(hud.transfer);
        buf.writeFloat(hud.shield);
        buf.writeVarLong(hud.theaterEnd);
    }, buf -> new LustHudPayload(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
            buf.readFloat(), buf.readFloat(), buf.readVarLong()));

    @Override public Type<LustHudPayload> type() { return TYPE; }
}
