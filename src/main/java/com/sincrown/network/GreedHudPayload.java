package com.sincrown.network;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.sincrown.SinCrown;
import com.sincrown.greed.GreedVault;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record GreedHudPayload(int total, int seized, boolean monocle, List<Integer> plan, boolean auto,
                              int fever, long rush, long crown, long bounty, int target, int rating,
                              float shield, long shieldUntil) implements CustomPacketPayload {
    public static final Type<GreedHudPayload> TYPE = new Type<>(SinCrown.id("greed_hud"));
    private static final Codec<GreedHudPayload> DATA = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("total").forGetter(GreedHudPayload::total),
            Codec.INT.fieldOf("seized").forGetter(GreedHudPayload::seized),
            Codec.BOOL.fieldOf("monocle").forGetter(GreedHudPayload::monocle),
            Codec.INT.listOf().fieldOf("plan").forGetter(GreedHudPayload::plan),
            Codec.BOOL.fieldOf("auto").forGetter(GreedHudPayload::auto),
            Codec.INT.fieldOf("fever").forGetter(GreedHudPayload::fever),
            Codec.LONG.fieldOf("rush").forGetter(GreedHudPayload::rush),
            Codec.LONG.fieldOf("crown").forGetter(GreedHudPayload::crown),
            Codec.LONG.fieldOf("bounty").forGetter(GreedHudPayload::bounty),
            Codec.INT.fieldOf("target").forGetter(GreedHudPayload::target),
            Codec.INT.fieldOf("rating").forGetter(GreedHudPayload::rating),
            Codec.FLOAT.fieldOf("shield").forGetter(GreedHudPayload::shield),
            Codec.LONG.fieldOf("shield_until").forGetter(GreedHudPayload::shieldUntil)
    ).apply(i, GreedHudPayload::new));
    public static final StreamCodec<ByteBuf, GreedHudPayload> CODEC = ByteBufCodecs.fromCodec(DATA);
    @Override public Type<GreedHudPayload> type() { return TYPE; }
    public int effective() { return Math.max(0, total - seized); }
    public int budget() { return GreedVault.budget(effective(), monocle); }
    public int used() { return GreedVault.used(plan); }
    public double multiplier(long now, com.sincrown.data.SinData data, com.sincrown.greed.GreedStat stat) {
        return multiplier(now) * com.sincrown.greed.GreedState.affinity(data, stat);
    }
    public double boostedPoints(int index, long now, com.sincrown.data.SinData data, com.sincrown.greed.GreedStat stat) {
        return plan.isEmpty() ? 0 : GreedVault.active(plan, budget(), index) * multiplier(now, data, stat);
    }
    public double boostedPoints(int index, long now) {
        return plan.isEmpty() ? 0 : GreedVault.active(plan, budget(), index) * multiplier(now);
    }
    public double multiplier(long now) { return multiplier(rush, crown, now); }
    public static double multiplier(long rush, long crown, long now) {
        return Math.min(2, (rush > now ? 1.3 : 1) * (crown > now ? 1.65 : 1));
    }
}
