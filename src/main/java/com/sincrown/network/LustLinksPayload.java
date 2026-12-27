package com.sincrown.network;

import com.sincrown.SinCrown;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Full per-caster snapshot for tracking clients. An empty list removes this caster’s links. */
public record LustLinksPayload(int casterId, int range, float cap, int focusId, List<Mark> marks)
        implements CustomPacketPayload {
    public record Mark(int id, float pain, long expires, int duration, int pulseSerial, float amount) {
        private static final StreamCodec<ByteBuf, Mark> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Mark::id, ByteBufCodecs.FLOAT, Mark::pain,
                ByteBufCodecs.VAR_LONG, Mark::expires, ByteBufCodecs.VAR_INT, Mark::duration,
                ByteBufCodecs.VAR_INT, Mark::pulseSerial, ByteBufCodecs.FLOAT, Mark::amount, Mark::new);
    }

    public LustLinksPayload { marks = List.copyOf(marks); }

    public static final Type<LustLinksPayload> TYPE = new Type<>(SinCrown.id("lust_links"));
    public static final StreamCodec<ByteBuf, LustLinksPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, LustLinksPayload::casterId, ByteBufCodecs.VAR_INT, LustLinksPayload::range,
            ByteBufCodecs.FLOAT, LustLinksPayload::cap, ByteBufCodecs.VAR_INT, LustLinksPayload::focusId,
            Mark.CODEC.apply(ByteBufCodecs.list(32768)), LustLinksPayload::marks, LustLinksPayload::new);

    @Override public Type<LustLinksPayload> type() { return TYPE; }
}
