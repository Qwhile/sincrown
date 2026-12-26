package com.sincrown.network;

import com.sincrown.SinCrown;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record SlothHudPayload(long serverTick, float charge, float effectiveCharge, boolean stance, int slot,
                              int heldTicks, float guard, float shield, long ultimateUntil, float refund,
                              int refundSerial, boolean markReady, int radius, float budget, float echo, float bonus) implements CustomPacketPayload {
    public static final Type<SlothHudPayload> TYPE = new Type<>(SinCrown.id("sloth_hud"));
    public static final StreamCodec<ByteBuf, SlothHudPayload> CODEC = StreamCodec.of((b, v) ->
            b.writeLong(v.serverTick).writeFloat(v.charge).writeFloat(v.effectiveCharge).writeBoolean(v.stance)
                    .writeInt(v.slot).writeInt(v.heldTicks).writeFloat(v.guard).writeFloat(v.shield)
                    .writeLong(v.ultimateUntil).writeFloat(v.refund).writeInt(v.refundSerial).writeBoolean(v.markReady)
                    .writeByte(v.radius).writeFloat(v.budget).writeFloat(v.echo).writeFloat(v.bonus),
            b -> new SlothHudPayload(b.readLong(), b.readFloat(), b.readFloat(), b.readBoolean(), b.readInt(),
                    b.readInt(), b.readFloat(), b.readFloat(), b.readLong(), b.readFloat(), b.readInt(), b.readBoolean(),
                    b.readUnsignedByte(), b.readFloat(), b.readFloat(), b.readFloat()));
    @Override public Type<SlothHudPayload> type() { return TYPE; }
}
