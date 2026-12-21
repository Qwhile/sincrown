package com.sincrown.network;

import com.sincrown.SinCrown;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import net.minecraft.network.Utf8String;
import net.minecraft.world.phys.Vec3;

public record SkillFeedbackS2CPayload(int caster, int target, String effect, int tint, float value,
                                       Vec3 origin, Vec3 end, float yaw) implements CustomPacketPayload {
    public static final Type<SkillFeedbackS2CPayload> TYPE = new Type<>(SinCrown.id("skill_feedback"));
    public static final StreamCodec<ByteBuf, SkillFeedbackS2CPayload> CODEC = StreamCodec.of((b, msg) -> {
        b.writeInt(msg.caster).writeInt(msg.target);
        Utf8String.write(b, msg.effect, 64);
        b.writeInt(msg.tint).writeFloat(msg.value);
        for (var v : new Vec3[]{msg.origin, msg.end}) b.writeDouble(v.x).writeDouble(v.y).writeDouble(v.z);
        b.writeFloat(msg.yaw);
    }, b -> new SkillFeedbackS2CPayload(b.readInt(), b.readInt(), Utf8String.read(b, 64), b.readInt(),
            b.readFloat(), point(b), point(b), b.readFloat()));
    private static Vec3 point(ByteBuf b) { return new Vec3(b.readDouble(), b.readDouble(), b.readDouble()); }
    @Override public Type<SkillFeedbackS2CPayload> type() { return TYPE; }
}
