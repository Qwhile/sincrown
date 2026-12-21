package com.sincrown.network;

import com.sincrown.SinCrown;
import com.sincrown.sin.SinType;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record EquipSkillC2SPayload(int slot, SinType sourcePath, String skillId) implements CustomPacketPayload {
    public static final Type<EquipSkillC2SPayload> TYPE = new Type<>(SinCrown.id("equip_skill"));
    public static final StreamCodec<ByteBuf, EquipSkillC2SPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, EquipSkillC2SPayload::slot,
            ByteBufCodecs.fromCodec(SinType.CODEC), EquipSkillC2SPayload::sourcePath,
            ByteBufCodecs.stringUtf8(64), EquipSkillC2SPayload::skillId, EquipSkillC2SPayload::new);

    @Override public Type<EquipSkillC2SPayload> type() { return TYPE; }
}
