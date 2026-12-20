package com.sincrown.network;

import com.sincrown.SinCrown;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record UnlockSkillC2SPayload(String path, String node) implements CustomPacketPayload {
    public static final Type<UnlockSkillC2SPayload> TYPE = new Type<>(SinCrown.id("unlock_skill"));
    public static final StreamCodec<ByteBuf, UnlockSkillC2SPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(16), UnlockSkillC2SPayload::path,
            ByteBufCodecs.stringUtf8(64), UnlockSkillC2SPayload::node, UnlockSkillC2SPayload::new);

    @Override public Type<UnlockSkillC2SPayload> type() { return TYPE; }
}
