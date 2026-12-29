package com.sincrown.network;

import com.sincrown.SinCrown;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record SlothBowHudPayload(long serverTick, int drawTicks, int arrows, int cooldownTicks,
                                 int targetA, int targetB, int targetC) implements CustomPacketPayload {
    public static final Type<SlothBowHudPayload> TYPE = new Type<>(SinCrown.id("sloth_bow"));
    public static final StreamCodec<ByteBuf, SlothBowHudPayload> CODEC = StreamCodec.of((b, v) ->
            b.writeLong(v.serverTick).writeInt(v.drawTicks).writeInt(v.arrows).writeInt(v.cooldownTicks)
                    .writeInt(v.targetA).writeInt(v.targetB).writeInt(v.targetC),
            b -> new SlothBowHudPayload(b.readLong(), b.readInt(), b.readInt(), b.readInt(),
                    b.readInt(), b.readInt(), b.readInt()));
    @Override public Type<SlothBowHudPayload> type() { return TYPE; }
}
