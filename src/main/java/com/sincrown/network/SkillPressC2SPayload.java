package com.sincrown.network;

import com.sincrown.SinCrown;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record SkillPressC2SPayload(int slot, int sequence) implements CustomPacketPayload {
    public static final Type<SkillPressC2SPayload> TYPE = new Type<>(SinCrown.id("skill_press"));
    public static final StreamCodec<ByteBuf, SkillPressC2SPayload> CODEC = StreamCodec.of(
            (b, v) -> VarInt.write(b.writeByte(v.slot), v.sequence),
            b -> new SkillPressC2SPayload(b.readUnsignedByte(), VarInt.read(b)));
    @Override public Type<SkillPressC2SPayload> type() { return TYPE; }
}
