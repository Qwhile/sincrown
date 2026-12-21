package com.sincrown.network;

import com.sincrown.SinCrown;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record OpenVaultC2SPayload() implements CustomPacketPayload {
    public static final Type<OpenVaultC2SPayload> TYPE = new Type<>(SinCrown.id("open_vault"));
    public static final StreamCodec<ByteBuf, OpenVaultC2SPayload> CODEC = StreamCodec.unit(new OpenVaultC2SPayload());
    @Override public Type<OpenVaultC2SPayload> type() { return TYPE; }
}
