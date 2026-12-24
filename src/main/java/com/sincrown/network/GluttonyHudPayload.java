package com.sincrown.network;

import com.sincrown.SinCrown;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record GluttonyHudPayload(float mass, int cap, int variety, float target, float applied, long feast,
                                 long eclipse, long fresh, boolean mark) implements CustomPacketPayload {
    public static final Type<GluttonyHudPayload> TYPE = new Type<>(SinCrown.id("gluttony_hud"));
    public static final StreamCodec<ByteBuf, GluttonyHudPayload> CODEC = StreamCodec.of((b, v) ->
            b.writeFloat(v.mass).writeByte(v.cap).writeByte(v.variety).writeFloat(v.target).writeFloat(v.applied)
                    .writeLong(v.feast).writeLong(v.eclipse).writeLong(v.fresh).writeBoolean(v.mark),
            b -> new GluttonyHudPayload(b.readFloat(), b.readUnsignedByte(), b.readUnsignedByte(), b.readFloat(),
                    b.readFloat(), b.readLong(), b.readLong(), b.readLong(), b.readBoolean()));
    @Override public Type<GluttonyHudPayload> type() { return TYPE; }
}
