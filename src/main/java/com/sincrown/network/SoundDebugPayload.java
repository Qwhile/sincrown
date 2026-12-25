package com.sincrown.network;

import com.sincrown.SinCrown;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record SoundDebugPayload(boolean enabled) implements CustomPacketPayload {
    public static final Type<SoundDebugPayload> TYPE = new Type<>(SinCrown.id("sound_debug"));
    public static final StreamCodec<ByteBuf, SoundDebugPayload> CODEC =
            ByteBufCodecs.BOOL.map(SoundDebugPayload::new, SoundDebugPayload::enabled);

    @Override public Type<SoundDebugPayload> type() { return TYPE; }
}
