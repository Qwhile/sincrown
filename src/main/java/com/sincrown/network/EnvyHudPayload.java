package com.sincrown.network;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.sincrown.SinCrown;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Visible effects on arbitrary mobs are not included in vanilla client effect synchronization. */
public record EnvyHudPayload(int heat, long danger, long ultimate, long swap, long bounty, long edge,
                             int target, int stacks, boolean masked, List<String> effects) implements CustomPacketPayload {
    public static final Type<EnvyHudPayload> TYPE = new Type<>(SinCrown.id("envy_hud"));
    private static final Codec<EnvyHudPayload> DATA = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("heat").forGetter(EnvyHudPayload::heat),
            Codec.LONG.fieldOf("danger").forGetter(EnvyHudPayload::danger),
            Codec.LONG.fieldOf("ultimate").forGetter(EnvyHudPayload::ultimate),
            Codec.LONG.fieldOf("swap").forGetter(EnvyHudPayload::swap),
            Codec.LONG.fieldOf("bounty").forGetter(EnvyHudPayload::bounty),
            Codec.LONG.fieldOf("edge").forGetter(EnvyHudPayload::edge),
            Codec.INT.fieldOf("target").forGetter(EnvyHudPayload::target),
            Codec.INT.fieldOf("stacks").forGetter(EnvyHudPayload::stacks),
            Codec.BOOL.fieldOf("masked").forGetter(EnvyHudPayload::masked),
            Codec.STRING.listOf().fieldOf("effects").forGetter(EnvyHudPayload::effects)
    ).apply(i, EnvyHudPayload::new));
    public static final StreamCodec<ByteBuf, EnvyHudPayload> CODEC = ByteBufCodecs.fromCodec(DATA);
    @Override public Type<EnvyHudPayload> type() { return TYPE; }
}
