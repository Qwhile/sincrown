package com.sincrown.network;

import com.sincrown.SinCrown;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record OpenAltarS2CPayload(boolean offered) implements CustomPacketPayload {
    public static final Type<OpenAltarS2CPayload> TYPE = new Type<>(SinCrown.id("open_altar"));
    public static final StreamCodec<ByteBuf, OpenAltarS2CPayload> CODEC =
            ByteBufCodecs.BOOL.map(OpenAltarS2CPayload::new, OpenAltarS2CPayload::offered);

    @Override public Type<OpenAltarS2CPayload> type() { return TYPE; }
}
