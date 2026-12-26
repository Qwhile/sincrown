package com.sincrown.network;

import com.sincrown.SinCrown;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Public visual state only; charge and damage stay in the owner's private HUD. */
public record SlothFieldPayload(int entity, int radius, int remaining) implements CustomPacketPayload {
    public static final Type<SlothFieldPayload> TYPE = new Type<>(SinCrown.id("sloth_field"));
    public static final StreamCodec<ByteBuf, SlothFieldPayload> CODEC = StreamCodec.of(
            (b, v) -> b.writeInt(v.entity).writeByte(v.radius).writeInt(v.remaining),
            b -> new SlothFieldPayload(b.readInt(), b.readUnsignedByte(), b.readInt()));
    @Override public Type<SlothFieldPayload> type() { return TYPE; }
}
