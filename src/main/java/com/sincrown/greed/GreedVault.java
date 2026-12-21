package com.sincrown.greed;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.sincrown.SinCrown;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.registry.GreedItems;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

/** Slot numbers are permanent, including rows that become withdrawal-only. */
public final class GreedVault extends SimpleContainer {
    public static final int BASE = 27, SIZE = 54;
    private static final TagKey<Item> BLACKLIST = TagKey.create(Registries.ITEM, SinCrown.id("greed/blacklist"));
    private static final int[] PRICES = {2340, 360, 260, 120, 108, 40, 36, 12, 9, 4, 1};
    private static final List<TagKey<Item>> TAGS = java.util.Arrays.stream(PRICES)
            .mapToObj(v -> TagKey.create(Registries.ITEM, SinCrown.id("greed/value_" + v))).toList();
    static final Codec<GreedVault> CODEC = RecordCodecBuilder.create(i -> i.group(
            ItemContainerContents.CODEC.fieldOf("items").forGetter(v -> ItemContainerContents.fromItems(v.getItems())),
            Codec.intRange(0, 12).listOf().fieldOf("allocation").forGetter(v -> v.allocation),
            Codec.BOOL.fieldOf("auto").forGetter(v -> v.auto),
            Codec.intRange(0, 100).fieldOf("fever").forGetter(v -> v.fever),
            Codec.LONG.fieldOf("rush_until").forGetter(v -> v.rushUntil),
            Codec.LONG.optionalFieldOf("authority", 0L).forGetter(v -> v.authority),
            Codec.intRange(0, 36).optionalFieldOf("peak_budget", 0).forGetter(v -> v.peakBudget)
    ).apply(i, GreedVault::new));

    final List<Integer> allocation = new ArrayList<>(Collections.nCopies(GreedStat.values().length, 0));
    boolean auto;
    int fever, peakBudget;
    long rushUntil, authority;

    GreedVault() { super(SIZE); }

    private GreedVault(ItemContainerContents items, List<Integer> points, boolean auto, int fever, long rush, long authority, int peakBudget) {
        this();
        items.copyInto(getItems());
        for (var stat : GreedStat.values()) {
            int i = stat.ordinal();
            if (i < points.size()) allocation.set(i, Math.min(stat.cap, points.get(i)));
        }
        this.auto = auto;
        this.fever = fever;
        this.rushUntil = rush;
        this.authority = authority;
        this.peakBudget = peakBudget;
    }

    public List<Integer> plan() { return List.copyOf(allocation); }
    public int fever() { return fever; }

    public static int capacity(ServerPlayer p) {
        return GreedItems.equipped(p, GreedItems.MONOCLE) ? SIZE : BASE;
    }

    public static int price(ItemStack stack) {
        if (stack.isEmpty() || stack.is(BLACKLIST)) return 0;
        for (int i = 0; i < PRICES.length; i++) {
            if (stack.is(TAGS.get(i))) return PRICES[i];
        }
        return 0;
    }

    public int total(ServerPlayer p) {
        long sum = value(p.getOffhandItem());
        for (var stack : p.getInventory().items) sum += value(stack);
        for (var stack : getItems()) sum += value(stack);
        return (int)Math.min(sum, Integer.MAX_VALUE);
    }

    static long value(ItemStack stack) { return (long)price(stack) * stack.getCount(); }

    public static int threshold(int point) {
        int base = switch (point) {
            case 0 -> 0;
            case 1 -> 12;
            case 2 -> 36;
            case 3 -> 85;
            case 4 -> 175;
            case 5 -> 310;
            case 6 -> 530;
            default -> 380 + (point - 5) * (190 + 30 * (point - 5));
        };
        if (base == 0) return 0;
        return (int)Math.ceil(base / SinCrownConfig.GREED_WEALTH.get());
    }

    public static int budget(int wealth, boolean monocle) {
        if (SinCrownConfig.GREED_WEALTH.get() == 0) return 0;
        int points = 0;
        while (points < (monocle ? 36 : 30) && wealth >= threshold(points + 1)) points++;
        return points;
    }

    public static int used(List<Integer> plan) { return plan.stream().mapToInt(Integer::intValue).sum(); }

    /** Truncate only the applied prefix; never rewrite the saved build on a price change. */
    public static int active(List<Integer> plan, int budget, int index) {
        for (int i = 0; i < index; i++) budget -= plan.get(i);
        return Math.clamp(budget, 0, plan.get(index));
    }
}
