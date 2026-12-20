package com.sincrown.network;

import com.sincrown.SinCrown;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record CastSkillC2SPayload(int slot) implements CustomPacketPayload {
    public static final Type<CastSkillC2SPayload> TYPE = new Type<>(SinCrown.id("cast_skill"));
    public static final StreamCodec<ByteBuf, CastSkillC2SPayload> CODEC =
            ByteBufCodecs.VAR_INT.map(CastSkillC2SPayload::new, CastSkillC2SPayload::slot);

    @Override public Type<CastSkillC2SPayload> type() { return TYPE; }
}
