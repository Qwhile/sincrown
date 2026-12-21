package com.sincrown.network;

import com.sincrown.SinCrown;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record GuidancePayload(int step, int count, int nextKarma, int reminders, String realm) implements CustomPacketPayload {
    public static final Type<GuidancePayload> TYPE = new Type<>(SinCrown.id("guidance"));
    public static final StreamCodec<ByteBuf, GuidancePayload> CODEC = StreamCodec.of((b, msg) -> {
        b.writeByte(msg.step).writeByte(msg.count).writeInt(msg.nextKarma).writeByte(msg.reminders);
        net.minecraft.network.Utf8String.write(b, msg.realm, 32);
    }, b -> new GuidancePayload(b.readByte(), b.readByte(), b.readInt(), b.readByte(),
            net.minecraft.network.Utf8String.read(b, 32)));
    @Override public Type<GuidancePayload> type() { return TYPE; }
}
