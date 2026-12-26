package com.sincrown.network;

import com.sincrown.SinCrown;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record SkillReleaseC2SPayload(int slot, int sequence, boolean cancel) implements CustomPacketPayload {
    public static final Type<SkillReleaseC2SPayload> TYPE = new Type<>(SinCrown.id("skill_release"));
    public static final StreamCodec<ByteBuf, SkillReleaseC2SPayload> CODEC = StreamCodec.of(
            (b, v) -> VarInt.write(b.writeByte(v.slot), v.sequence).writeBoolean(v.cancel),
            b -> new SkillReleaseC2SPayload(b.readUnsignedByte(), VarInt.read(b), b.readBoolean()));
    @Override public Type<SkillReleaseC2SPayload> type() { return TYPE; }
}
