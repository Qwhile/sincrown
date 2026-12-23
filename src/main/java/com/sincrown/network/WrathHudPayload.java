package com.sincrown.network;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.sincrown.SinCrown;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Deadlines use server game time so the client can count down without per-tick packets. */
public record WrathHudPayload(int attack, int guard, float shield, long boiling, int fury, long incarnate,
                              long undying, long counter, long surge, int target, int embers, boolean braced, long emberUntil)
        implements CustomPacketPayload {
    public static final Type<WrathHudPayload> TYPE = new Type<>(SinCrown.id("wrath_hud"));
    private static final Codec<WrathHudPayload> DATA = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("attack").forGetter(WrathHudPayload::attack),
            Codec.INT.fieldOf("guard").forGetter(WrathHudPayload::guard),
            Codec.FLOAT.fieldOf("shield").forGetter(WrathHudPayload::shield),
            Codec.LONG.fieldOf("boiling").forGetter(WrathHudPayload::boiling),
            Codec.INT.fieldOf("fury").forGetter(WrathHudPayload::fury),
            Codec.LONG.fieldOf("incarnate").forGetter(WrathHudPayload::incarnate),
            Codec.LONG.fieldOf("undying").forGetter(WrathHudPayload::undying),
            Codec.LONG.fieldOf("counter").forGetter(WrathHudPayload::counter),
            Codec.LONG.fieldOf("surge").forGetter(WrathHudPayload::surge),
            Codec.INT.fieldOf("target").forGetter(WrathHudPayload::target),
            Codec.INT.fieldOf("embers").forGetter(WrathHudPayload::embers),
            Codec.BOOL.fieldOf("braced").forGetter(WrathHudPayload::braced),
            Codec.LONG.fieldOf("ember_until").forGetter(WrathHudPayload::emberUntil)
    ).apply(i, WrathHudPayload::new));
    public static final StreamCodec<ByteBuf, WrathHudPayload> CODEC = ByteBufCodecs.fromCodec(DATA);
    @Override public Type<WrathHudPayload> type() { return TYPE; }
}
