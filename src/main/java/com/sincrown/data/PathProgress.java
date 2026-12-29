package com.sincrown.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.sincrown.skill.SkillNode;
import com.sincrown.sin.KarmaScaling;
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
        if (hasMimicryGift() || hasGift(SOVEREIGNTY) || hasGift(INCARNATE) || hasGift(ECLIPSE_MAW)
                || hasGift(ETERNAL_SLUMBER) || hasGift(THEATER) || hasGift("eclipse_throne")) return 4;
        return Math.min(4, 1 + karma / 100);
    }

    public static final String MIMICRY = "omniscient_mimicry";

    public static final String SOVEREIGNTY = "golden_sovereignty";

    public static final String ECLIPSE_MAW = "eclipse_maw";
    public static final String INCARNATE = "cataclysm_incarnate";
    public static final String ETERNAL_SLUMBER = "eternal_slumber";
    public static final String THEATER = "crimson_theater";

    public static boolean giftOnly(String id) {
        return "eclipse_throne".equals(id) || ETERNAL_SLUMBER.equals(id) || THEATER.equals(id);
    }

    public static boolean isCapstone(String id) {
        return MIMICRY.equals(id) || SOVEREIGNTY.equals(id) || INCARNATE.equals(id) || ECLIPSE_MAW.equals(id)
                || giftOnly(id);
    }

    public boolean hasGift(String id) {
        return isCapstone(id) && unlocked.getOrDefault(id, -1) == 0
                && (!giftOnly(id) || id.equals(activeSlots.get("4")));
    }

    /** The sanctum grants the capstone directly. Its zero purchase price survives respecs. */
    public PathProgress grantMimicry(int slot) {
        return grantCapstone(MIMICRY, slot);
    }

    public PathProgress grantCapstone(String id, int slot) {
        if (!isCapstone(id) || slot < 1 || slot > SkillNode.MAX_SLOTS || giftOnly(id) && slot != 4)
            throw new IllegalArgumentException(id);
        var skills = new HashMap<>(unlocked);
        var slots = new HashMap<>(activeSlots);
        int refund = skills.getOrDefault(id, 0);
        skills.put(id, 0);
        slots.put(Integer.toString(slot), id);
        return new PathProgress(karma, Math.min(points + refund, earned), earned, skills, cooldowns, slots);
    }

    public boolean hasMimicryGift() {
        return hasGift(MIMICRY);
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
        timers.replaceAll((key, deadline) -> (only == null || only.equals(key))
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

    public PathProgress shorten(long now, double fraction) {
        if (cooldowns.isEmpty()) return this;
        var timers = new HashMap<>(cooldowns);
        timers.values().removeIf(until -> until <= now);
        timers.replaceAll((id, until) -> until - Math.round((until - now) * fraction));
        return new PathProgress(karma, points, earned, unlocked, timers, activeSlots);
    }

    public boolean canUnlock(SkillNode node) {
        return node != null && !giftOnly(node.id()) && !unlocked.containsKey(node.id())
                && karma >= node.karma() && rank() >= node.rank()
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
                && (!giftOnly(node.id()) || slot == 4 && hasGift(node.id()))
                && (hasGift(node.id()) ||
                    (karma >= node.karma() && rank() >= node.rank() && unlocked.keySet().containsAll(node.prerequisites())))
                && cooldowns.getOrDefault(node.id(), 0L) <= now;
    }

    public PathProgress startCooldown(SkillNode node, long now) {
        return startCooldown(node, now, false);
    }

    public int cooldown(SkillNode node, boolean mainSloth) {
        if (!mainSloth || !node.id().equals("sloth_blink")) return node.cooldown();
        double reduction = Math.min(.45, .6 * (KarmaScaling.primary(karma) - 1));
        return Math.max(55, (int)Math.round(node.cooldown() * (1 - reduction)));
    }

    public PathProgress startCooldown(SkillNode node, long now, boolean mainSloth) {
        var timers = new HashMap<>(cooldowns);
        timers.values().removeIf(deadline -> deadline <= now);
        timers.put(node.id(), now + cooldown(node, mainSloth));
        return new PathProgress(karma, points, earned, unlocked, timers, activeSlots);
    }

    public PathProgress delay(String skill, long until) {
        if (!unlocked.containsKey(skill) || cooldowns.getOrDefault(skill, 0L) >= until) return this;
        var timers = new HashMap<>(cooldowns);
        timers.put(skill, until);
        return new PathProgress(karma, points, earned, unlocked, timers, activeSlots);
    }

    /** Rewrite an active skill's cooldown once its outcome is known (e.g. a mining-only Midas wave). */
    public PathProgress withCooldown(String skill, long until) {
        if (!unlocked.containsKey(skill) || cooldowns.getOrDefault(skill, 0L) == until) return this;
        var timers = new HashMap<>(cooldowns);
        timers.put(skill, until);
        return new PathProgress(karma, points, earned, unlocked, timers, activeSlots);
    }

    public PathProgress reset() {
        var reset = new PathProgress(karma, earned, earned, Map.of(), cooldowns, Map.of());
        for (var slot : activeSlots.entrySet()) {
            if (giftOnly(slot.getValue()) && !slot.getKey().equals("4")) continue;
            if (hasGift(slot.getValue())) reset = reset.grantCapstone(slot.getValue(), Integer.parseInt(slot.getKey()));
        }
        return reset;
    }
}
