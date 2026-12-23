package com.sincrown.network;

import com.sincrown.SinCrown;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record RadarPayload(List<Hit> hits) implements CustomPacketPayload {
    public enum Kind { CHEST, RARE, ORE }
    public record Hit(BlockPos pos, Kind kind) {}
    public static final Type<RadarPayload> TYPE = new Type<>(SinCrown.id("treasure_radar"));
    private static final StreamCodec<ByteBuf, Hit> HIT = StreamCodec.of((buf, hit) -> {
        buf.writeLong(hit.pos.asLong());
        buf.writeByte(hit.kind.ordinal());
    }, buf -> new Hit(BlockPos.of(buf.readLong()), Kind.values()[buf.readUnsignedByte()]));
    public static final StreamCodec<ByteBuf, RadarPayload> CODEC = HIT.apply(ByteBufCodecs.list(10))
            .map(RadarPayload::new, RadarPayload::hits);
    @Override public Type<RadarPayload> type() { return TYPE; }
}
