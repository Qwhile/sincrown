package com.sincrown.network;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.sincrown.SinCrown;
import com.sincrown.data.SinWorldData;
import com.sincrown.sin.SinType;
import com.sincrown.skill.SkillNode;
import com.sincrown.skill.SkillTrees;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Map;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record SyncSinWorldS2CPayload(int tier, List<SinType> cleared, int prideStage,
                                     Map<SinType, List<SkillNode>> trees) implements CustomPacketPayload {
    public static final Type<SyncSinWorldS2CPayload> TYPE = new Type<>(SinCrown.id("world"));
    private static final Codec<SyncSinWorldS2CPayload> DATA = RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(1, SinWorldData.MAX_TIER).fieldOf("tier").forGetter(SyncSinWorldS2CPayload::tier),
            SinType.CODEC.listOf().fieldOf("cleared").forGetter(SyncSinWorldS2CPayload::cleared),
            Codec.intRange(0, 3).fieldOf("pride").forGetter(SyncSinWorldS2CPayload::prideStage),
            Codec.unboundedMap(SinType.CODEC, SkillNode.CODEC.listOf()).fieldOf("trees")
                    .forGetter(SyncSinWorldS2CPayload::trees)
    ).apply(i, SyncSinWorldS2CPayload::new));
    public static final StreamCodec<ByteBuf, SyncSinWorldS2CPayload> CODEC = ByteBufCodecs.fromCodec(DATA);

    public static SyncSinWorldS2CPayload forPlayer(net.minecraft.server.level.ServerPlayer player) {
        var data = SinWorldData.get(player.server);
        return new SyncSinWorldS2CPayload(data.tier(player), data.cleared(), data.prideStage(), SkillTrees.snapshot());
    }

    public static SyncSinWorldS2CPayload from(SinWorldData data) {
        return new SyncSinWorldS2CPayload(data.tier(), data.cleared(), data.prideStage(), SkillTrees.snapshot());
    }

    @Override public Type<SyncSinWorldS2CPayload> type() { return TYPE; }
}
