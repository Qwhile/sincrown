package com.sincrown.network;

import com.sincrown.SinCrown;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record SelectPathC2SPayload(String path) implements CustomPacketPayload {
    public static final Type<SelectPathC2SPayload> TYPE = new Type<>(SinCrown.id("select_path"));
    public static final StreamCodec<ByteBuf, SelectPathC2SPayload> CODEC =
            ByteBufCodecs.stringUtf8(16).map(SelectPathC2SPayload::new, SelectPathC2SPayload::path);

    @Override public Type<SelectPathC2SPayload> type() { return TYPE; }
}
