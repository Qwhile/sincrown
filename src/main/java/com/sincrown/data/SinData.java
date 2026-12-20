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
                      List<SinType> marks, boolean guideIssued, boolean envyCleared) {
    public static final Codec<SinData> CODEC = RecordCodecBuilder.create(i -> i.group(
            SinType.CODEC.optionalFieldOf("main").forGetter(SinData::main),
            Codec.unboundedMap(SinType.CODEC, PathProgress.CODEC).fieldOf("paths").forGetter(SinData::paths),
            SinType.CODEC.listOf().fieldOf("marks").forGetter(SinData::marks),
            Codec.BOOL.optionalFieldOf("guide_issued", false).forGetter(SinData::guideIssued),
            Codec.BOOL.optionalFieldOf("envy_cleared", false).forGetter(SinData::envyCleared)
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
        return new SinData(Optional.empty(), Map.of(), List.of(), false, false);
    }

    public SinData select(SinType type) {
        return new SinData(Optional.of(type), paths, marks, guideIssued, envyCleared);
    }

    public SinData update(SinType type, PathProgress progress) {
        var copy = new EnumMap<>(paths);
        copy.put(type, progress);
        return new SinData(main, copy, marks, guideIssued, envyCleared);
    }

    public SinData grant(SinType type) {
        if (marks.contains(type)) return this;
        var copy = new ArrayList<>(marks);
        copy.add(type);
        return new SinData(main, paths, copy, guideIssued, envyCleared);
    }

    public SinData withGuideIssued() {
        return new SinData(main, paths, marks, true, envyCleared);
    }

    public SinData defeatEnvy() {
        return new SinData(main, paths, grant(SinType.ENVY).marks, guideIssued, true);
    }

    public int rank(SinType sin) {
        int rank = paths.get(sin).rank();
        return sin == SinType.ENVY && !envyCleared ? Math.min(3, rank) : rank;
    }

    public boolean eligible(SinType sin, SkillNode node) {
        return node != null && node.rank() <= rank(sin)
                && (!"omniscient_mimicry".equals(node.id()) || envyCleared);
    }
}
