package com.sincrown.network;

import com.sincrown.SinCrown;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record PrideHudPayload(float cap, float percent, long contempt, float overflow, long throne, float shield, int armor)
        implements CustomPacketPayload {
    public static final Type<PrideHudPayload> TYPE = new Type<>(SinCrown.id("pride_hud"));
    public static final StreamCodec<FriendlyByteBuf, PrideHudPayload> CODEC = StreamCodec.of((b,h) -> {
        b.writeFloat(h.cap);
        b.writeFloat(h.percent);
        b.writeVarLong(h.contempt);
        b.writeFloat(h.overflow);
        b.writeVarLong(h.throne);
        b.writeFloat(h.shield);
        b.writeVarInt(h.armor);
    }, b -> new PrideHudPayload(b.readFloat(),b.readFloat(),b.readVarLong(),b.readFloat(),b.readVarLong(),b.readFloat(),b.readVarInt()));
    @Override public Type<PrideHudPayload> type() { return TYPE; }
}
