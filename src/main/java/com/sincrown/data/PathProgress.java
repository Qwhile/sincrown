package com.sincrown.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.sincrown.skill.SkillNode;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Unlocks retain their purchase price, even if a data pack later changes the cost. */
public record PathProgress(int karma, int points, int earned, Map<String, Integer> unlocked,
                           Map<String, Long> cooldowns, Map<String, String> activeSlots) {
    public static final PathProgress NEW = new PathProgress(0, 1, 1, Map.of(), Map.of(), Map.of());
    private static final Codec<Integer> NON_NEGATIVE = Codec.intRange(0, Integer.MAX_VALUE);
    public static final Codec<PathProgress> CODEC = RecordCodecBuilder.create(i -> i.group(
            NON_NEGATIVE.fieldOf("karma").forGetter(PathProgress::karma),
            NON_NEGATIVE.fieldOf("points").forGetter(PathProgress::points),
            NON_NEGATIVE.fieldOf("earned").forGetter(PathProgress::earned),
            Codec.unboundedMap(Codec.STRING, NON_NEGATIVE).fieldOf("unlocked").forGetter(PathProgress::unlocked),
            Codec.unboundedMap(Codec.STRING, Codec.LONG).fieldOf("cooldowns").forGetter(PathProgress::cooldowns),
            Codec.unboundedMap(Codec.STRING, Codec.STRING).fieldOf("active_slots").forGetter(PathProgress::activeSlots)
    ).apply(i, PathProgress::new));

    public PathProgress {
        unlocked = Map.copyOf(unlocked);
        cooldowns = Map.copyOf(cooldowns);
        activeSlots = Map.copyOf(activeSlots);
    }

    public int rank() {
        if (hasMimicryGift()) return 4;
        return Math.min(4, 1 + karma / 100);
    }

    private static final String MIMICRY = "omniscient_mimicry";

    /** The sanctum grants the capstone directly. Its zero purchase price survives respecs. */
    public PathProgress grantMimicry(int slot) {
        var skills = new HashMap<>(unlocked);
        var slots = new HashMap<>(activeSlots);
        int refund = skills.getOrDefault(MIMICRY, 0);
        skills.put(MIMICRY, 0);
        slots.put(Integer.toString(slot), MIMICRY);
        return new PathProgress(karma, Math.min(points + refund, earned), earned, skills, cooldowns, slots);
    }

    public boolean hasMimicryGift() {
        return unlocked.getOrDefault(MIMICRY, -1) == 0;
    }

    /** Retire the four opening-demo skills once. Preserve purchases added by data packs. */
    public PathProgress migrateEnvy() {
        var retired = Set.of("mirror_ward", "borrowed_stride", "silver_echo", "eclipse");
        if (unlocked.keySet().stream().noneMatch(retired::contains)
                && activeSlots.values().stream().noneMatch(retired::contains)) return this;
        var skills = new HashMap<>(unlocked);
        var slots = new HashMap<>(activeSlots);
        slots.values().removeIf(retired::contains);
        int refund = 0;
        for (String key : retired) if (skills.containsKey(key)) refund += skills.remove(key);
        return new PathProgress(karma, Math.min(earned, points + refund), earned, skills, cooldowns, slots);
    }

    public PathProgress refund(long now, int ticks, String only) {
        var timers = new HashMap<>(cooldowns);
        timers.replaceAll((key, deadline) -> (only == null || only.equals(key)) && unlocked.containsKey(key)
                ? Math.max(now, deadline - ticks) : deadline);
        timers.values().removeIf(deadline -> deadline <= now);
        return new PathProgress(karma, points, earned, unlocked, timers, activeSlots);
    }

    public PathProgress withKarma(long amount) {
        int value = (int) Math.clamp(amount, 0L, Integer.MAX_VALUE);
        // Award each milestone only once, including after an OP lowers karma.
        int highWater = Math.max(earned, 1 + value / 100);
        return new PathProgress(value, points + (highWater - earned), highWater, unlocked, cooldowns, activeSlots);
    }

    public boolean canUnlock(SkillNode node) {
        return node != null && !unlocked.containsKey(node.id()) && karma >= node.karma() && rank() >= node.rank()
                && points >= node.cost() && unlocked.keySet().containsAll(node.prerequisites());
    }

    public PathProgress unlock(SkillNode node) {
        if (!canUnlock(node)) return this;
        var purchases = new HashMap<>(unlocked);
        purchases.put(node.id(), node.cost());
        var slots = new HashMap<>(activeSlots);
        if (node.slot() != 0) slots.put(Integer.toString(node.slot()), node.id());
        return new PathProgress(karma, points - node.cost(), earned, purchases, cooldowns, slots);
    }

    public boolean canCast(SkillNode node, int slot, long now) {
        return node != null && slot >= 1 && node.slot() == slot && unlocked.containsKey(node.id())
                && node.id().equals(activeSlots.get(Integer.toString(slot)))
                && ((MIMICRY.equals(node.id()) && hasMimicryGift()) ||
                    (karma >= node.karma() && rank() >= node.rank() && unlocked.keySet().containsAll(node.prerequisites())))
                && cooldowns.getOrDefault(node.id(), 0L) <= now;
    }

    public PathProgress startCooldown(SkillNode node, long now) {
        var timers = new HashMap<>(cooldowns);
        timers.values().removeIf(deadline -> deadline <= now);
        timers.put(node.id(), now + node.cooldown());
        return new PathProgress(karma, points, earned, unlocked, timers, activeSlots);
    }

    public PathProgress reset() {
        var reset = new PathProgress(karma, earned, earned, Map.of(), cooldowns, Map.of());
        if (hasMimicryGift()) for (var slot : activeSlots.entrySet())
            if (MIMICRY.equals(slot.getValue())) return reset.grantMimicry(Integer.parseInt(slot.getKey()));
        return reset;
    }
}
