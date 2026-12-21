package com.sincrown.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.sincrown.SinCrown;
import com.sincrown.sin.SinType;
import com.sincrown.skill.SkillNode;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

public record SinData(Optional<SinType> main, Map<SinType, PathProgress> paths,
                      List<SinType> marks, boolean guideIssued, boolean envyCleared, boolean greedCleared, boolean wrathCleared) {
    public static final Codec<SinData> CODEC = RecordCodecBuilder.create(i -> i.group(
            SinType.CODEC.optionalFieldOf("main").forGetter(SinData::main),
            Codec.unboundedMap(SinType.CODEC, PathProgress.CODEC).fieldOf("paths").forGetter(SinData::paths),
            SinType.CODEC.listOf().fieldOf("marks").forGetter(SinData::marks),
            Codec.BOOL.optionalFieldOf("guide_issued", false).forGetter(SinData::guideIssued),
            Codec.BOOL.optionalFieldOf("envy_cleared", false).forGetter(SinData::envyCleared),
            Codec.BOOL.optionalFieldOf("greed_cleared", false).forGetter(SinData::greedCleared),
            Codec.BOOL.optionalFieldOf("wrath_cleared", false).forGetter(SinData::wrathCleared)
    ).apply(i, SinData::new));
    public static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, SinCrown.MODID);
    public static final Supplier<AttachmentType<SinData>> PLAYER = TYPES.register("player", () ->
            AttachmentType.builder(SinData::empty).serialize(CODEC).copyOnDeath().build());

    public SinData {
        var complete = new EnumMap<SinType, PathProgress>(SinType.class);
        complete.putAll(paths);
        for (var sin : SinType.values()) complete.putIfAbsent(sin, PathProgress.NEW);
        complete.computeIfPresent(SinType.ENVY, (k, v) -> v.migrateEnvy());
        paths = Map.copyOf(complete);
        marks = List.copyOf(marks);
    }

    public static SinData empty() {
        return new SinData(Optional.empty(), Map.of(), List.of(), false, false, false, false);
    }

    public SinData select(SinType type) {
        return new SinData(Optional.of(type), paths, marks, guideIssued, envyCleared, greedCleared, wrathCleared);
    }

    public SinData update(SinType type, PathProgress progress) {
        var copy = new EnumMap<>(paths);
        copy.put(type, progress);
        return new SinData(main, copy, marks, guideIssued, envyCleared, greedCleared, wrathCleared);
    }

    public SinData grant(SinType type) {
        if (marks.contains(type)) return this;
        var copy = new ArrayList<>(marks);
        copy.add(type);
        return new SinData(main, paths, copy, guideIssued, envyCleared, greedCleared, wrathCleared);
    }

    public SinData withGuideIssued() {
        return new SinData(main, paths, marks, true, envyCleared, greedCleared, wrathCleared);
    }

    public SinData defeatEnvy() {
        return new SinData(main, paths, grant(SinType.ENVY).marks, guideIssued, true, greedCleared, wrathCleared);
    }

    public SinData defeatGreed() {
        return new SinData(main, paths, grant(SinType.GREED).marks, guideIssued, envyCleared, true, wrathCleared);
    }

    public SinData defeatWrath() {
        return new SinData(main, paths, grant(SinType.WRATH).marks, guideIssued, envyCleared, greedCleared, true);
    }

    public boolean cleared(SinType sin) {
        return switch (sin) {
            case ENVY -> envyCleared;
            case GREED -> greedCleared;
            case WRATH -> wrathCleared;
            default -> false;
        };
    }

    public int rank(SinType sin) {
        int rank = paths.get(sin).rank();
        return (sin == SinType.ENVY || sin == SinType.GREED || sin == SinType.WRATH) && !cleared(sin) ? Math.min(3, rank) : rank;
    }

    public boolean eligible(SinType sin, SkillNode node) {
        return node != null && node.rank() <= rank(sin)
                && (!PathProgress.INCARNATE.equals(node.id()) || paths.get(sin).hasGift(node.id()))
                && (!PathProgress.isCapstone(node.id()) || cleared(sin));
    }
}
