package com.sincrown.network;

import com.sincrown.SinCrown;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record ProcPayload(String id, float value, float extra, int count) implements CustomPacketPayload {
    public static final Type<ProcPayload> TYPE = new Type<>(SinCrown.id("proc_feed"));
    public static final StreamCodec<ByteBuf, ProcPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(24), ProcPayload::id, ByteBufCodecs.FLOAT, ProcPayload::value,
            ByteBufCodecs.FLOAT, ProcPayload::extra, ByteBufCodecs.VAR_INT, ProcPayload::count, ProcPayload::new);
    @Override public Type<ProcPayload> type() { return TYPE; }
}
