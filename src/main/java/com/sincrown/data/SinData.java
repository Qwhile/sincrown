package com.sincrown.data;

import com.sincrown.sin.SinPath;
import com.sincrown.seed.SinSeed;
import com.sincrown.config.SinCrownConfig;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.sincrown.SinCrown;
import com.sincrown.sin.SinType;
import com.sincrown.skill.SkillNode;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Set;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

public record SinData(Optional<SinType> main, Map<SinType, PathProgress> paths,
                      List<SinType> marks, boolean guideIssued, boolean envyCleared, boolean greedCleared, boolean wrathCleared,
                      boolean gluttonyCleared, boolean slothCleared, boolean lustCleared,
                      int chaoticPoints, int chaoticEarned, Set<String> chaoticUnlocked,
                      Map<SinType, Map<String, String>> loadouts) {
    private static final Codec<Integer> COUNT = Codec.intRange(0, Integer.MAX_VALUE);
    public static final Codec<SinData> CODEC = RecordCodecBuilder.create(i -> i.group(
            SinType.CODEC.optionalFieldOf("main").forGetter(SinData::main),
            Codec.unboundedMap(SinType.CODEC, PathProgress.CODEC).fieldOf("paths").forGetter(SinData::paths),
            SinType.CODEC.listOf().fieldOf("marks").forGetter(SinData::marks),
            Codec.BOOL.optionalFieldOf("guide_issued", false).forGetter(SinData::guideIssued),
            Codec.BOOL.optionalFieldOf("envy_cleared", false).forGetter(SinData::envyCleared),
            Codec.BOOL.optionalFieldOf("greed_cleared", false).forGetter(SinData::greedCleared),
            Codec.BOOL.optionalFieldOf("wrath_cleared", false).forGetter(SinData::wrathCleared),
            Codec.BOOL.optionalFieldOf("gluttony_cleared", false).forGetter(SinData::gluttonyCleared),
            Codec.BOOL.optionalFieldOf("sloth_cleared", false).forGetter(SinData::slothCleared),
            Codec.BOOL.optionalFieldOf("lust_cleared", false).forGetter(SinData::lustCleared),
            COUNT.optionalFieldOf("chaotic_points", 0).forGetter(SinData::chaoticPoints),
            COUNT.optionalFieldOf("chaotic_earned", 0).forGetter(SinData::chaoticEarned),
            Codec.STRING.listOf().xmap(Set::copyOf, List::copyOf).optionalFieldOf("chaotic_unlocked", Set.of())
                    .forGetter(SinData::chaoticUnlocked),
            Codec.unboundedMap(SinType.CODEC, Codec.unboundedMap(Codec.STRING, Codec.STRING))
                    .optionalFieldOf("loadouts", Map.of()).forGetter(SinData::loadouts)
    ).apply(i, SinData::new));
    public static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, SinCrown.MODID);
    public static final Supplier<AttachmentType<SinData>> PLAYER = TYPES.register("player", () ->
            AttachmentType.builder(SinData::empty).serialize(CODEC).copyOnDeath().build());
    public static final Supplier<AttachmentType<SinSeed>> SEED = TYPES.register("sin_seed", () ->
            AttachmentType.builder(() -> SinSeed.UNROLLED).serialize(SinSeed.CODEC).build());
    public static final Supplier<AttachmentType<Long>> SEED_READY = TYPES.register("sin_seed_ready", () ->
            AttachmentType.builder(() -> 0L).serialize(Codec.LONG).copyOnDeath().build());

    public SinData {
        var complete = new EnumMap<SinType, PathProgress>(SinType.class);
        complete.putAll(paths);
        for (var sin : SinType.values()) complete.putIfAbsent(sin, PathProgress.NEW);
        complete.computeIfPresent(SinType.ENVY, (k, v) -> v.migrateEnvy());
        paths = Map.copyOf(complete);
        marks = List.copyOf(marks);
        chaoticUnlocked = Set.copyOf(chaoticUnlocked);
        var plans = new EnumMap<SinType, Map<String, String>>(SinType.class);
        loadouts.forEach((sin, slots) -> plans.put(sin, Map.copyOf(slots)));
        loadouts = Map.copyOf(plans);
    }

    public SinData(Optional<SinType> main, Map<SinType, PathProgress> paths, List<SinType> marks,
                   boolean guideIssued, boolean envyCleared, boolean greedCleared, boolean wrathCleared) {
        this(main, paths, marks, guideIssued, envyCleared, greedCleared, wrathCleared, false, 0, 0, Set.of(), Map.of());
    }

    public SinData(Optional<SinType> main, Map<SinType, PathProgress> paths, List<SinType> marks,
                   boolean guideIssued, boolean envyCleared, boolean greedCleared, boolean wrathCleared,
                   boolean gluttonyCleared, int chaoticPoints, int chaoticEarned, Set<String> chaoticUnlocked,
                   Map<SinType, Map<String, String>> loadouts) {
        this(main, paths, marks, guideIssued, envyCleared, greedCleared, wrathCleared, gluttonyCleared,
                false, chaoticPoints, chaoticEarned, chaoticUnlocked, loadouts);
    }

    public SinData(Optional<SinType> main, Map<SinType, PathProgress> paths, List<SinType> marks,
                   boolean guideIssued, boolean envyCleared, boolean greedCleared, boolean wrathCleared,
                   boolean gluttonyCleared, boolean slothCleared, int chaoticPoints, int chaoticEarned,
                   Set<String> chaoticUnlocked, Map<SinType, Map<String, String>> loadouts) {
        this(main, paths, marks, guideIssued, envyCleared, greedCleared, wrathCleared, gluttonyCleared,
                slothCleared, false, chaoticPoints, chaoticEarned, chaoticUnlocked, loadouts);
    }

    public static SinData empty() {
        return new SinData(Optional.empty(), Map.of(), List.of(), false, false, false, false);
    }

    public SinData select(SinType type) {
        return new SinData(Optional.of(type), paths, marks, guideIssued, envyCleared, greedCleared, wrathCleared, gluttonyCleared,
                slothCleared, lustCleared, chaoticPoints, chaoticEarned, chaoticUnlocked, loadouts);
    }

    public SinData update(SinType type, PathProgress progress) {
        var copy = new EnumMap<>(paths);
        copy.put(type, progress);
        return new SinData(main, copy, marks, guideIssued, envyCleared, greedCleared, wrathCleared, gluttonyCleared,
                slothCleared, lustCleared, chaoticPoints, chaoticEarned, chaoticUnlocked, loadouts);
    }

    public SinData grant(SinType type) {
        if (marks.contains(type)) return this;
        var copy = new ArrayList<>(marks);
        copy.add(type);
        return new SinData(main, paths, copy, guideIssued, envyCleared, greedCleared, wrathCleared, gluttonyCleared,
                slothCleared, lustCleared, chaoticPoints, chaoticEarned, chaoticUnlocked, loadouts);
    }

    public SinData withGuideIssued() {
        return new SinData(main, paths, marks, true, envyCleared, greedCleared, wrathCleared, gluttonyCleared,
                slothCleared, lustCleared, chaoticPoints, chaoticEarned, chaoticUnlocked, loadouts);
    }

    public SinData defeatEnvy() {
        return new SinData(main, paths, grant(SinType.ENVY).marks, guideIssued, true, greedCleared, wrathCleared, gluttonyCleared,
                slothCleared, lustCleared, chaoticPoints, chaoticEarned, chaoticUnlocked, loadouts);
    }

    public SinData defeatGreed() {
        return new SinData(main, paths, grant(SinType.GREED).marks, guideIssued, envyCleared, true, wrathCleared, gluttonyCleared,
                slothCleared, lustCleared, chaoticPoints, chaoticEarned, chaoticUnlocked, loadouts);
    }

    public SinData defeatWrath() {
        return new SinData(main, paths, grant(SinType.WRATH).marks, guideIssued, envyCleared, greedCleared, true, gluttonyCleared,
                slothCleared, lustCleared, chaoticPoints, chaoticEarned, chaoticUnlocked, loadouts);
    }

    public SinData defeatGluttony() {
        return new SinData(main, paths, grant(SinType.GLUTTONY).marks, guideIssued, envyCleared, greedCleared,
                wrathCleared, true, slothCleared, lustCleared, chaoticPoints, chaoticEarned, chaoticUnlocked, loadouts);
    }

    public SinData defeatSloth() {
        return new SinData(main, paths, grant(SinType.SLOTH).marks, guideIssued, envyCleared, greedCleared,
                wrathCleared, gluttonyCleared, true, lustCleared, chaoticPoints, chaoticEarned, chaoticUnlocked, loadouts);
    }

    public SinData defeatLust() {
        return new SinData(main, paths, grant(SinType.LUST).marks, guideIssued, envyCleared, greedCleared,
                wrathCleared, gluttonyCleared, slothCleared, true, chaoticPoints, chaoticEarned, chaoticUnlocked, loadouts);
    }

    public boolean cleared(SinType sin) {
        return switch (sin) {
            case ENVY -> envyCleared;
            case GREED -> greedCleared;
            case WRATH -> wrathCleared;
            case GLUTTONY -> gluttonyCleared;
            case SLOTH -> slothCleared;
            case LUST -> lustCleared;
            default -> false;
        };
    }

    public boolean hasSlumber() {
        return slothCleared && paths.get(SinType.SLOTH).hasGift(PathProgress.ETERNAL_SLUMBER);
    }

    public boolean hasTheater() {
        return lustCleared && paths.get(SinType.LUST).hasGift(PathProgress.THEATER);
    }

    public int rank(SinType sin) {
        int rank = paths.get(sin).rank();
        if (sin == SinType.SLOTH) return hasSlumber() ? 4 : Math.min(3, rank);
        if (sin == SinType.LUST) return hasTheater() ? 4 : Math.min(3, rank);
        return (sin == SinType.ENVY || sin == SinType.GREED || sin == SinType.WRATH || sin == SinType.GLUTTONY) && !cleared(sin) ? Math.min(3, rank) : rank;
    }

    public boolean eligible(SinType sin, SkillNode node) {
        if (node == null) return false;
        if (node.id().equals("eclipse_throne")) return sin == SinType.PRIDE && node.slot() == 4
                && paths.get(sin).karma() >= node.karma() && paths.get(sin).hasGift(node.id());
        if (PathProgress.ETERNAL_SLUMBER.equals(node.id())) return sin == SinType.SLOTH && node.slot() == 4 && hasSlumber();
        if (PathProgress.THEATER.equals(node.id())) return sin == SinType.LUST && node.slot() == 4 && hasTheater();
        return node.rank() <= rank(sin)
                && (!PathProgress.INCARNATE.equals(node.id()) || paths.get(sin).hasGift(node.id()))
                && (!PathProgress.isCapstone(node.id()) || cleared(sin));
    }

    public enum SkillMode { NONE, MAIN, CROSS }
    public record Binding(SinType source, String id) {}
    private static final Set<String> CORE = Set.of("envy_awakening", "peering_eye", "greed_awakening",
            "wrath_awakening", "blood_furnace", "gluttony_awakening", "feast_cycle", "sloth_awakening", "inert_poise",
            "lust_awakening", "crimson_bond", "pride_awakening");

    public static String capstoneId(SinType sin) {
        return switch (sin) {
            case ENVY -> PathProgress.MIMICRY;
            case GREED -> PathProgress.SOVEREIGNTY;
            case WRATH -> PathProgress.INCARNATE;
            case GLUTTONY -> PathProgress.ECLIPSE_MAW;
            case SLOTH -> PathProgress.ETERNAL_SLUMBER;
            case LUST -> PathProgress.THEATER;
            case PRIDE -> "eclipse_throne";
            default -> "";
        };
    }

    public boolean isMastered(SinType sin) {
        return sin != null && SinPath.get(sin).implemented() && cleared(sin) && paths.get(sin).karma() >= 1100
                && switch (sin) {
                    case SLOTH -> hasSlumber();
                    case LUST -> hasTheater();
                    default -> paths.get(sin).unlocked().containsKey(capstoneId(sin));
                };
    }

    public boolean mastered() { return isMastered(main.orElse(null)); }
    public long chaoticKarma() {
        return mastered() ? paths.values().stream().mapToLong(PathProgress::karma).sum() - 1100 : 0;
    }

    private static String key(SinType type, String id) { return type.getSerializedName() + ":" + id; }
    public static boolean branch(String id) { return !CORE.contains(id) && !PathProgress.isCapstone(id); }
    public SkillMode skillMode(SinType owner, String id) {
        if (PathProgress.ETERNAL_SLUMBER.equals(id) && (owner != SinType.SLOTH || !hasSlumber())) return SkillMode.NONE;
        if (PathProgress.THEATER.equals(id) && (owner != SinType.LUST || !hasTheater())) return SkillMode.NONE;
        boolean nativeSkill = paths.get(owner).unlocked().containsKey(id);
        if (main.orElse(null) == owner) return nativeSkill ? SkillMode.MAIN : SkillMode.NONE;
        return owner != SinType.PRIDE && mastered() && SinPath.get(owner).implemented() && branch(id)
                && (nativeSkill || chaoticUnlocked.contains(key(owner, id))) ? SkillMode.CROSS : SkillMode.NONE;
    }
    public boolean hasSkill(SinType owner, String id) { return skillMode(owner, id) != SkillMode.NONE; }
    public float passive(SinType owner, String id) {
        return switch (skillMode(owner, id)) {
            case MAIN -> 1;
            case CROSS -> SinCrownConfig.CROSS_PASSIVE.get().floatValue();
            case NONE -> 0;
        };
    }
    public float active(SinType owner, String id) {
        return skillMode(owner, id) == SkillMode.CROSS ? SinCrownConfig.CROSS_ACTIVE.get().floatValue() : 1;
    }

    private SinData chaos(long balance, int earned, Set<String> bought) {
        return new SinData(main, paths, marks, guideIssued, envyCleared, greedCleared, wrathCleared, gluttonyCleared,
                slothCleared, lustCleared, Math.clamp(balance, 0, Integer.MAX_VALUE), earned, bought, loadouts);
    }
    public SinData grantChaotic(int count) {
        return count <= 0 ? this : chaos((long)chaoticPoints + count, chaoticEarned, chaoticUnlocked);
    }
    // Native purchases take precedence, even while the pool is sealed. Never lower the paid watermark.
    public SinData reconcile(int price) {
        int earned = Math.max(chaoticEarned, Math.toIntExact(chaoticKarma() / price));
        Set<String> keep = chaoticUnlocked;
        if (!keep.isEmpty() && main.isPresent()) {
            var owner = main.get();
            keep = new HashSet<>(chaoticUnlocked);
            for (String id : paths.get(owner).unlocked().keySet()) keep.remove(key(owner, id));
        }
        long gain = (long)earned - chaoticEarned + chaoticUnlocked.size() - keep.size();
        return gain == 0 ? this : chaos(chaoticPoints + gain, earned, keep);
    }

    public static int threshold(SkillNode node, Map<String, SkillNode> tree) {
        int depth = 0;
        for (var id : node.prerequisites()) {
            var prior = tree.get(id);
            if (prior != null && node.branch().equals(prior.branch())) depth = Math.max(depth, 150 + threshold(prior, tree));
        }
        return depth;
    }
    public boolean canBuy(SinType owner, SkillNode node, Map<String, SkillNode> tree) {
        if (node == null || !mastered() || owner == main.orElse(null) || !SinPath.get(owner).implemented()
                || owner == SinType.PRIDE || chaoticPoints < 1 || !branch(node.id()) || node.branch().equals("trunk") || node.slot() == 4
                || hasSkill(owner, node.id()) || chaoticKarma() < threshold(node, tree)) return false;
        for (var id : node.prerequisites()) {
            var prior = tree.get(id);
            if (prior == null || node.branch().equals(prior.branch()) && !hasSkill(owner, id)) return false;
        }
        return true;
    }
    public SinData unlockChaotic(SinType owner, String id, Map<String, SkillNode> tree) {
        if (!canBuy(owner, tree.get(id), tree)) return this;
        var bought = new HashSet<>(chaoticUnlocked);
        bought.add(key(owner, id));
        return chaos(chaoticPoints - 1, chaoticEarned, bought);
    }

    public SinData equip(int slot, SinType source, SkillNode node) {
        if (main.isEmpty() || slot < 1 || slot > 3 || node == null || node.slot() < 1 || node.slot() > 3
                || !branch(node.id()) || !hasSkill(source, node.id())) return this;
        var plans = new EnumMap<SinType, Map<String, String>>(SinType.class);
        plans.putAll(loadouts);
        var slots = new HashMap<>(plans.getOrDefault(main.get(), Map.of()));
        slots.put(Integer.toString(slot), key(source, node.id()));
        plans.put(main.get(), slots);
        return new SinData(main, paths, marks, guideIssued, envyCleared, greedCleared, wrathCleared, gluttonyCleared,
                slothCleared, lustCleared, chaoticPoints, chaoticEarned, chaoticUnlocked, plans);
    }
    public boolean carries(SinType source) {
        for (int slot = 1; slot <= 3; slot++) {
            var bound = binding(slot);
            if (bound != null && bound.source() == source) return true;
        }
        return false;
    }
    public Binding binding(int slot) {
        if (main.isEmpty() || slot < 1 || slot > 4) return null;
        var owner = main.get();
        var index = Integer.toString(slot);
        if (slot < 4) {
            String entry = loadouts.getOrDefault(owner, Map.of()).get(index);
            if (entry != null && entry.contains(":")) {
                var parts = entry.split(":", 2);
                var source = SinType.parse(parts[0]).orElse(null);
                if (source != null && branch(parts[1]) && hasSkill(source, parts[1])) return new Binding(source, parts[1]);
            }
        }
        var id = slot == 4 ? capstoneId(owner) : paths.get(owner).activeSlots().get(index);
        return id != null && hasSkill(owner, id) && (slot == 4 || branch(id)) ? new Binding(owner, id) : null;
    }
}
