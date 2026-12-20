package com.sincrown.network;

import com.sincrown.SinCrown;
import com.sincrown.data.SinData;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record SyncSinDataS2CPayload(SinData data, long gameTime) implements CustomPacketPayload {
    public static final Type<SyncSinDataS2CPayload> TYPE = new Type<>(SinCrown.id("player"));
    public static final StreamCodec<ByteBuf, SyncSinDataS2CPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.fromCodec(SinData.CODEC), SyncSinDataS2CPayload::data,
            ByteBufCodecs.VAR_LONG, SyncSinDataS2CPayload::gameTime, SyncSinDataS2CPayload::new);

    @Override public Type<SyncSinDataS2CPayload> type() { return TYPE; }
}
