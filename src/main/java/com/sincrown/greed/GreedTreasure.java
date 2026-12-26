package com.sincrown.greed;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.TagsUpdatedEvent;

/**
 * Random treasure paid by Merchant Tycoon. Every item with a positive
 * {@link GreedVault#price(ItemStack)} is eligible, and one roll costs the same expected
 * value as one emerald. Each strict-low price tier is paired with a strict-high tier;
 * the pair pays the low tier with probability (high - target) / (high - low) and the
 * high tier otherwise, using only integer draws. Items priced exactly at the target form
 * their own branch. All items in a chosen tier are equally likely.
 * <p>
 * The pool is built lazily from the live item tags and cached until a tag reload fires
 * {@link TagsUpdatedEvent}.
 */
final class GreedTreasure {
    record Tier(int price, Item[] items) {}
    record Pair(Tier low, Tier high) {}

    record Pool(int target, Tier equal, Pair[] pairs) {
        ItemStack roll(RandomSource random) {
            int branches = pairs.length + (equal != null ? 1 : 0);
            if (target <= 0 || branches == 0) return ItemStack.EMPTY;
            int branch = random.nextInt(branches);
            if (branch == pairs.length) return pick(random, equal);
            var pair = pairs[branch];
            int span = pair.high.price - pair.low.price;
            return pick(random, random.nextInt(span) < pair.high.price - target ? pair.low : pair.high);
        }

        private ItemStack pick(RandomSource random, Tier tier) {
            return new ItemStack(tier.items[random.nextInt(tier.items.length)]);
        }
    }

    private static volatile Pool cache;

    private GreedTreasure() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener((TagsUpdatedEvent event) -> invalidate());
    }

    /** Drop the cached pool; the next draw re-applies blacklist, price priority and reloaded tags. */
    static void invalidate() { cache = null; }

    static ItemStack roll(RandomSource random) {
        return pool().roll(random);
    }

    static Pool pool() {
        Pool pool = cache;
        if (pool == null) cache = pool = build();
        return pool;
    }

    static Pool build() {
        int target = GreedVault.price(new ItemStack(Items.EMERALD));
        var byPrice = new TreeMap<Integer, List<Item>>();
        for (Item item : BuiltInRegistries.ITEM) {
            int price = GreedVault.price(new ItemStack(item));
            if (price > 0) byPrice.computeIfAbsent(price, key -> new ArrayList<>()).add(item);
        }
        List<Tier> lows = new ArrayList<>(), highs = new ArrayList<>();
        Tier equal = null;
        for (var entry : byPrice.entrySet()) {
            Tier tier = new Tier(entry.getKey(), entry.getValue().toArray(Item[]::new));
            if (tier.price < target) lows.add(tier);
            else if (tier.price > target) highs.add(tier);
            else equal = tier;
        }
        List<Pair> pairs = new ArrayList<>();
        if (!lows.isEmpty() && !highs.isEmpty()) {
            // Cycling covers every tier on both sides even when their counts differ.
            int count = Math.max(lows.size(), highs.size());
            for (int i = 0; i < count; i++) {
                pairs.add(new Pair(lows.get(i % lows.size()), highs.get(i % highs.size())));
            }
        }
        return new Pool(target, equal, pairs.toArray(Pair[]::new));
    }
}