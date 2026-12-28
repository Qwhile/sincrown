package com.sincrown.greed;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import com.sincrown.data.PathProgress;
import com.sincrown.data.SinData;
import com.sincrown.network.GreedHudPayload;
import com.sincrown.rift.MirrorRift;
import com.sincrown.sin.SinEngine;
import com.sincrown.skill.SkillTrees;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.ItemFishedEvent;
import net.neoforged.neoforge.event.entity.player.TradeWithVillagerEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;

import static com.sincrown.greed.GreedState.*;
import static com.sincrown.registry.GreedItems.*;
import static com.sincrown.sin.SinType.*;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class GreedTests {
    private static final String[] TREE = ("greed_awakening treasure_sense plunder_hand bountiful_reap walking_vault "
            + "midas_touch greedy_excavation secret_stash hoard_vortex scrap_alchemy merchant_tycoon golden_sovereignty").split(" ");

    private static final class Trader extends FakePlayer {
        float pressure;
        RandomSource scripted;
        Trader(GameTestHelper t) {
            super(t.getLevel(), new GameProfile(UUID.randomUUID(), "SinTrader"));
            setPos(t.absolutePos(new BlockPos(1, 8, 1)).getBottomCenter());
            setYRot(0);
            setXRot(0);
        }
        @Override public RandomSource getRandom() { return scripted != null ? scripted : super.getRandom(); }
        @Override public boolean hurt(DamageSource source, float amount) {
            if (source.is(DamageTypes.MAGIC)) pressure += amount;
            return super.hurt(source, amount);
        }
    }

    private static Trader player(GameTestHelper t, boolean full) {
        var p = new Trader(t);
        t.assertTrue(SinEngine.select(p, GREED) && SinEngine.unlock(p, GREED, TREE[0]), "awakening");
        if (full) {
            SinEngine.karma(p, GREED, 1100, false);
            SinEngine.update(p, SinData::defeatGreed);
            for (int i = 1; i < TREE.length; i++) t.assertTrue(SinEngine.unlock(p, GREED, TREE[i]), TREE[i]);
        }
        return p;
    }

    /** Greed skips the passives so the wave only tests Midas' own mining and furnace rules. */
    private static Trader midasMiner(GameTestHelper t) {
        var p = player(t, false);
        SinEngine.karma(p, GREED, 1100, false);
        t.assertTrue(SinEngine.unlock(p, GREED, "treasure_sense") && SinEngine.unlock(p, GREED, "midas_touch"), "Midas unlock");
        return p;
    }

    private static int count(List<ItemEntity> drops, Item item) {
        return drops.stream().filter(drop -> drop.getItem().is(item)).mapToInt(drop -> drop.getItem().getCount()).sum();
    }

    /** Cast Midas and collect the items this cast actually added around its centre, ignoring neighbouring test plots. */
    private static List<ItemEntity> midasCast(GameTestHelper t, Trader p, BlockPos center) {
        return midasCast(t, p, center, 3);
    }

    /** Long chains run in their own batch and collect every drop the cast adds around its centre. */
    private static List<ItemEntity> midasCast(GameTestHelper t, Trader p, BlockPos center, double radius) {
        var items = new ArrayList<ItemEntity>();
        Consumer<EntityJoinLevelEvent> collect = e -> {
            if (e.getEntity() instanceof ItemEntity item && item.level() == p.serverLevel()
                    && item.distanceToSqr(center.getX() + .5, center.getY() + .5, center.getZ() + .5) < radius * radius) items.add(item);
        };
        NeoForge.EVENT_BUS.addListener(collect);
        try {
            t.assertTrue(SinEngine.cast(p, 2), "Midas cast");
        } finally {
            NeoForge.EVENT_BUS.unregister(collect);
        }
        return items;
    }

    /** Mining tests restore every touched block, including ores the chain leaves behind. */
    private static final class Plot {
        private final ServerLevel level;
        private final Map<BlockPos, BlockState> original = new HashMap<>();
        Plot(GameTestHelper t) { this.level = t.getLevel(); }
        void set(BlockPos pos, Block block) {
            original.putIfAbsent(pos, level.getBlockState(pos));
            level.setBlockAndUpdate(pos, block.defaultBlockState());
        }
        void restore() { original.forEach(level::setBlockAndUpdate); }
    }

    /** Manual breaks collect only the drops beside the block that was broken. */
    private static List<ItemEntity> manualBreak(GameTestHelper t, Trader p, BlockPos pos) {
        var items = new ArrayList<ItemEntity>();
        Consumer<EntityJoinLevelEvent> collect = e -> {
            if (e.getEntity() instanceof ItemEntity item && item.level() == p.serverLevel()
                    && item.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) < 4) items.add(item);
        };
        NeoForge.EVENT_BUS.addListener(collect);
        try {
            t.assertTrue(p.gameMode.destroyBlock(pos), "manual break");
        } finally {
            NeoForge.EVENT_BUS.unregister(collect);
        }
        return items;
    }

    private static void wear(Trader p, String slot, ItemStack stack) {
        CuriosApi.getCuriosInventory(p).orElseThrow().getStacksHandler(slot).orElseThrow().getStacks().setStackInSlot(0, stack);
    }

    private static GreedVaultMenu menu(Trader p) {
        var menu = new GreedVaultMenu(7, p.getInventory());
        p.containerMenu = menu;
        return menu;
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed")
    public static void privateVault(GameTestHelper t) {
        var p = player(t, false);
        var copy = new Trader(t);
        try {
            var menu = menu(p);
            var item = new ItemStack(Items.DIAMOND, 12);
            t.assertTrue(menu.limit() == 27 && !menu.getSlot(53).mayPlace(item), "unearned slots");
            wear(p, "sin_relic", new ItemStack(MONOCLE.get()));
            t.assertTrue(menu.limit() == 54 && menu.getSlot(53).mayPlace(item), "monocle expansion");
            menu.setCarried(item);
            menu.clicked(53, 0, ClickType.PICKUP, p);
            wear(p, "sin_relic", ItemStack.EMPTY);
            p.getInventory().setItem(9, new ItemStack(Items.DIAMOND, 2));
            menu.quickMoveStack(p, 54);
            t.assertTrue(menu.limit() == 27 && vault(p).getItem(53).getCount() == 12 && vault(p).getItem(0).getCount() == 2,
                    "shift-merge bypassed withdrawal-only slots");
            t.assertTrue(menu.clickMenuButton(p, 1), "server rejected +5");
            copy.restoreFrom(p, false);
            var restored = vault(copy);
            t.assertTrue(restored != vault(p) && restored.getItem(53).getCount() == 12 && restored.getItem(0).getCount() == 2
                    && restored.allocation.getFirst() == 5, "death lost vault, slot order or stat plan");
            var after = menu(copy);
            after.quickMoveStack(copy, 53);
            t.assertTrue(restored.getItem(53).isEmpty() && copy.getInventory().countItem(Items.DIAMOND) == 12
                    && vault(p).getItem(53).getCount() == 12, "withdrawal lost items or aliased old player");
            SinEngine.select(copy, ENVY);
            t.assertTrue(!after.stillValid(copy) && !after.clickMenuButton(copy, 10), "stale menu accepted");
        } finally { p.discard(); copy.discard(); }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed")
    public static void appraisal(GameTestHelper t) {
        var p = player(t, false);
        try {
            var menu = menu(p);
            var v = vault(p);
            var inv = p.getInventory();
            inv.setItem(0, new ItemStack(Items.GOLD_INGOT, 2));
            inv.offhand.set(0, new ItemStack(Items.EMERALD, 2));
            var box = new ItemStack(Items.SHULKER_BOX);
            box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.NETHERITE_BLOCK, 64))));
            inv.setItem(10, box);
            v.setItem(2, new ItemStack(COIN.get(), 9));
            t.assertTrue(v.total(p) == 408 && budget(p) == 5 && inv.getItem(0).getCount() == 2 && v.getItem(2).getCount() == 9,
                    "valuation recursed or consumed items");
            t.assertTrue(!menu.clickMenuButton(p, -1) && !menu.clickMenuButton(p, 255) && !menu.clickMenuButton(p, 12), "invalid button");
            t.assertTrue(menu.clickMenuButton(p, 1) && !menu.clickMenuButton(p, 0) && Math.abs(p.getAttributeValue(Attributes.ATTACK_DAMAGE) - 1 - 7 * com.sincrown.sin.KarmaScaling.primary(karma(p))) < .001,
                    "+5, budget or damage wrong");
            var savings = v.removeItem(2, 9);
            refresh(p);
            t.assertTrue(v.allocation.get(0) == 5 && budget(p) == 2 && Math.abs(p.getAttributeValue(Attributes.ATTACK_DAMAGE) - 1 - 2.8 * com.sincrown.sin.KarmaScaling.primary(karma(p))) < .001, "temporary truncation");
            v.setItem(2, savings);
            refresh(p);
            t.assertTrue(Math.abs(p.getAttributeValue(Attributes.ATTACK_DAMAGE) - 1 - 7 * com.sincrown.sin.KarmaScaling.primary(karma(p))) < .001, "deposit did not restore stats");
            setSeizedWealth(p, 400);
            t.assertTrue(v.total(p) == 408 && p.getAttributeValue(Attributes.ATTACK_DAMAGE) == 1, "seizure touched principal");
            setSeizedWealth(p, 0);
            t.assertTrue(menu.clickMenuButton(p, 10) && menu.clickMenuButton(p, 2) && Math.abs(p.getMaxHealth() - 20 - 3 * com.sincrown.sin.KarmaScaling.primary(karma(p))) < .001, "free reset");
            v.setItem(6, new ItemStack(Items.NETHERITE_BLOCK, 64));
            t.assertTrue(budget(p) == 30, "base cap");
            wear(p, "sin_relic", new ItemStack(MONOCLE.get()));
            t.assertTrue(budget(p) == 36 && menu.clickMenuButton(p, 7) && menu.clickMenuButton(p, 7)
                    && !menu.clickMenuButton(p, 6), "monocle cap or stat cap");
            var buf = Unpooled.buffer();
            try {
                GreedHudPayload.CODEC.encode(buf, of(p).last);
                t.assertTrue(GreedHudPayload.CODEC.decode(buf).equals(of(p).last), "HUD codec");
            } finally { buf.release(); }
            SinEngine.select(p, ENVY);
            t.assertTrue(p.getMaxHealth() == 20 && p.getAttributeValue(Attributes.ATTACK_SPEED) == 4, "lingering bonuses");
        } finally { p.discard(); }
        t.succeed();
    }
    @GameTest(template = "bastion/mobs/empty", batch = "greed")
    public static void progression(GameTestHelper t) {
        var p = player(t, false);
        try {
            t.assertTrue(SkillTrees.get(GREED).size() == 12 && !SinEngine.unlock(p, GREED, TREE[1]), "rank gate");
            SinEngine.karma(p, GREED, 1100, false);
            t.assertTrue(!SinEngine.unlock(p, GREED, TREE[2]) && !SinEngine.unlock(p, GREED, TREE[10]), "missing prerequisites");
            for (int i = 1; i < 11; i++) t.assertTrue(SinEngine.unlock(p, GREED, TREE[i]), "missing " + TREE[i]);
            SinEngine.update(p, d -> d.grant(GREED).defeatEnvy());
            var old = SinData.CODEC.encodeStart(JsonOps.INSTANCE, p.getData(SinData.PLAYER)).getOrThrow().getAsJsonObject();
            old.remove("greed_cleared");
            var legacy = SinData.CODEC.parse(JsonOps.INSTANCE, old).getOrThrow();
            t.assertTrue(legacy.envyCleared() && !legacy.greedCleared() && legacy.rank(GREED) == 3 && !SinEngine.unlock(p, GREED, TREE[11]),
                    "mark or Envy victory bypassed Greed");
            SinEngine.update(p, SinData::defeatGreed);
            t.assertTrue(SinEngine.unlock(p, GREED, TREE[11]), "clear did not release rank four");
            var purchased = p.getData(SinData.PLAYER).paths().get(GREED);
            var gift = purchased.grantCapstone(PathProgress.SOVEREIGNTY, 4);
            t.assertTrue(gift.points() == 1 && gift.reset().points() == 12 && gift.reset().hasGift(TREE[11]), "sanctum refund");
            SinEngine.update(p, d -> d.update(GREED, gift.reset().withKarma(0)));
            t.assertTrue(SinEngine.cast(p, 4) && !SinEngine.cast(p, 4), "gift cast or cooldown");
        } finally { p.discard(); }
        t.succeed();
    }

    private static void refund(Trader p) {
        SinEngine.update(p, d -> d.update(GREED, d.paths().get(GREED).refund(now(p), 2000, null)));
    }

    private static int karma(ServerPlayer p) { return p.getData(SinData.PLAYER).paths().get(GREED).karma(); }

    @GameTest(template = "bastion/mobs/empty", batch = "greed")
    public static void peakBudget(GameTestHelper t) {
        var p = player(t, false);
        try {
            var v = vault(p);
            setSeizedWealth(p, 12);
            v.setItem(0, new ItemStack(Items.GOLD_INGOT));
            t.assertTrue(budget(p) == 0 && karma(p) == 0, "seized funds counted");
            setSeizedWealth(p, 0);
            t.assertTrue(karma(p) == 12 && v.peakBudget == 1, "first funded point");
            var gold = v.removeItem(0, 1);
            refresh(p);
            p.getInventory().add(gold);
            t.assertTrue(budget(p) == 1 && karma(p) == 12, "withdrawing paid twice");
            v.setItem(1, new ItemStack(Items.GOLD_BLOCK));
            t.assertTrue(budget(p) == 3 && karma(p) == 36, "multi-point jump");
            var ops = p.registryAccess().createSerializationContext(JsonOps.INSTANCE);
            var encoded = GreedVault.CODEC.encodeStart(ops, v).getOrThrow().getAsJsonObject();
            t.assertTrue(GreedVault.CODEC.parse(ops, encoded).getOrThrow().peakBudget == 3, "lost peak");
            encoded.remove("peak_budget");
            t.assertTrue(GreedVault.CODEC.parse(ops, encoded).getOrThrow().peakBudget == 0, "legacy peak");
        } finally { p.discard(); }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed")
    public static void provenance(GameTestHelper t) {
        var p = player(t, false);
        var level = t.getLevel();
        var enemy = EntityType.HUSK.create(level);
        var drop = new ItemEntity(level, 0, 0, 0, new ItemStack(Items.GOLD_NUGGET, 4));
        try {
            NeoForge.EVENT_BUS.post(new LivingDropsEvent(enemy, p.damageSources().playerAttack(p), List.of(drop), true));
            t.assertTrue(GreedCombat.isFresh(drop), "hostile drops not marked");
            var inv = p.getInventory();
            for (int i = 0; i < inv.items.size(); i++) inv.setItem(i, new ItemStack(Items.DIRT, 64));
            inv.setItem(0, new ItemStack(Items.GOLD_NUGGET, 63));
            drop.playerTouch(p);
            t.assertTrue(karma(p) == 1 && drop.getItem().getCount() == 3 && GreedCombat.isFresh(drop), "partial pickup");
            inv.clearContent();
            drop.playerTouch(p);
            t.assertTrue(karma(p) == 3 && !GreedCombat.isFresh(drop), "remainder not paid once");
            var tossed = p.drop(inv.removeItem(0, 3), false, true);
            tossed.setNoPickUpDelay();
            tossed.playerTouch(p);
            var unmarked = new ItemEntity(level, 0, 0, 0, new ItemStack(Items.GOLD_NUGGET));
            unmarked.playerTouch(p);
            var owned = new ItemEntity(level, 0, 0, 0, new ItemStack(Items.GOLD_NUGGET));
            GreedCombat.fresh(owned);
            owned.setThrower(p);
            owned.playerTouch(p);
            t.assertTrue(karma(p) == 3 && tossed.isRemoved() && unmarked.isRemoved() && owned.isRemoved(), "recycled loot");
        } finally { enemy.discard(); drop.discard(); p.discard(); }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed")
    public static void lootWindow(GameTestHelper t) {
        var p = player(t, false);
        try {
            for (int i = 0; i < 35; i++) loot(p, 1, 12);
            t.assertTrue(karma(p) == 35, "early reduction");
            loot(p, 1, 12);
            loot(p, 1, 12);
            t.assertTrue(karma(p) == 36, "half points rounded per pickup");
            for (int i = 0; i < 8; i++) {
                var drop = new ItemEntity(t.getLevel(), 0, 0, 0, new ItemStack(Items.GOLD_BLOCK));
                GreedCombat.fresh(drop);
                drop.playerTouch(p);
            }
            t.assertTrue(karma(p) == 50, "pickup flood exceeded cap");
            SinEngine.select(p, ENVY);
            SinEngine.select(p, GREED);
            int after = karma(p);
            loot(p, 108, 12);
            t.assertTrue(after == 50 + 12 * budget(p) && karma(p) == after, "path switch or milestone exemption");
            var window = p.getData(LOOT);
            t.assertTrue(window.claim(now(p)+1199, 12) == 0 && window.claim(now(p)+1200, 12) == 12, "window expiry");
        } finally { p.discard(); }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_fishing")
    public static void fishingAndTrade(GameTestHelper t) {
        var p = player(t, false);
        var level = t.getLevel();
        var hook = new net.minecraft.world.entity.projectile.FishingHook(p, level, 0, 0);
        var villager = EntityType.VILLAGER.create(level);
        try {
            var fish = new ItemStack(Items.EMERALD);
            NeoForge.EVENT_BUS.post(new ItemFishedEvent(List.of(fish), 1, hook));
            for (var stack : List.of(fish.copy(), fish)) {
                var item = new ItemEntity(level, p.getX(), p.getY(), p.getZ(), stack);
                level.addFreshEntity(item);
                t.assertTrue(GreedCombat.isFresh(item) == (stack == fish), "unrelated item marked as fish");
                item.playerTouch(p);
            }
            t.assertTrue(karma(p) == 5, "valuable catch");
            var invalid = new MerchantOffer(new ItemCost(Items.DIRT), new ItemStack(Items.STONE), 1, 1, 0);
            NeoForge.EVENT_BUS.post(new TradeWithVillagerEvent(p, invalid, villager));
            t.assertTrue(karma(p) == 5, "barter without valuables");
            var buy = new MerchantOffer(new ItemCost(Items.EMERALD), new ItemStack(Items.STONE), 1, 1, 0);
            var sell = new MerchantOffer(new ItemCost(Items.DIRT), new ItemStack(Items.DIAMOND), 1, 1, 0);
            NeoForge.EVENT_BUS.post(new TradeWithVillagerEvent(p, buy, villager));
            NeoForge.EVENT_BUS.post(new TradeWithVillagerEvent(p, sell, villager));
            t.assertTrue(karma(p) == 9 && p.getData(NEXT_TRADE) == now(p)+80, "trade cooldown");
            p.setData(NEXT_TRADE, now(p));
            NeoForge.EVENT_BUS.post(new TradeWithVillagerEvent(p, sell, villager));
            t.assertTrue(karma(p) == 13, "valuable sale");
        } finally { hook.discard(); villager.discard(); p.discard(); }
        t.succeed();
    }

    private static List<ItemStack> carried(ServerPlayer p) {
        var stacks = new ArrayList<ItemStack>();
        for (var stack : p.getInventory().items) if (!stack.isEmpty()) stacks.add(stack);
        return stacks;
    }

    private static int lootKarma(int value) {
        return Math.clamp(Math.round(Math.sqrt(value) * 1.35), 1, 12);
    }

    /** Fixed nextFloat for trade-roll boundaries; all other draws use a seeded vanilla source. */
    private static final class ScriptedRandom implements RandomSource {
        private final RandomSource delegate = RandomSource.create(0x5EEDL);
        private final float value;
        ScriptedRandom(float value) { this.value = value; }
        @Override public RandomSource fork() { return new ScriptedRandom(value); }
        @Override public PositionalRandomFactory forkPositional() { return delegate.forkPositional(); }
        @Override public void setSeed(long seed) { delegate.setSeed(seed); }
        @Override public int nextInt() { return delegate.nextInt(); }
        @Override public int nextInt(int bound) { return delegate.nextInt(bound); }
        @Override public long nextLong() { return delegate.nextLong(); }
        @Override public boolean nextBoolean() { return delegate.nextBoolean(); }
        @Override public float nextFloat() { return value; }
        @Override public double nextDouble() { return delegate.nextDouble(); }
        @Override public double nextGaussian() { return delegate.nextGaussian(); }
    }

    /** Scripted nextFloat sequence for the stone-branch gold roll and the per-cast remainder roll. */
    private static final class SequenceRandom implements RandomSource {
        private final RandomSource delegate = RandomSource.create(0x5EEDL);
        private final float[] values;
        private int next;
        SequenceRandom(float... values) { this.values = values; }
        @Override public RandomSource fork() { return new SequenceRandom(values); }
        @Override public PositionalRandomFactory forkPositional() { return delegate.forkPositional(); }
        @Override public void setSeed(long seed) { delegate.setSeed(seed); }
        @Override public int nextInt() { return delegate.nextInt(); }
        @Override public int nextInt(int bound) { return delegate.nextInt(bound); }
        @Override public long nextLong() { return delegate.nextLong(); }
        @Override public boolean nextBoolean() { return delegate.nextBoolean(); }
        @Override public float nextFloat() { return values[Math.min(next++, values.length - 1)]; }
        @Override public double nextDouble() { return delegate.nextDouble(); }
        @Override public double nextGaussian() { return delegate.nextGaussian(); }
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_trade")
    public static void treasureDistribution(GameTestHelper t) {
        var pool = GreedTreasure.pool();
        int target = GreedVault.price(new ItemStack(Items.EMERALD));
        t.assertTrue(target > 0 && pool.target() == target, "treasure target is not one emerald");
        Map<Item, Integer> priced = new HashMap<>();
        for (Item item : BuiltInRegistries.ITEM) {
            int price = GreedVault.price(new ItemStack(item));
            if (price > 0) priced.put(item, price);
        }
        Set<Item> seen = new HashSet<>();
        Set<GreedTreasure.Tier> tiers = new HashSet<>();
        Set<GreedTreasure.Tier> paired = new HashSet<>();
        int branches = pool.pairs().length + (pool.equal() != null ? 1 : 0);
        t.assertTrue(branches > 0 && pool.equal() != null, "treasure branches missing");
        var equal = pool.equal();
        if (equal != null && tiers.add(equal)) {
            t.assertTrue(equal.price() == target, "equal tier off target");
            for (Item item : equal.items()) {
                t.assertTrue(seen.add(item) && priced.getOrDefault(item, 0) == target, "equal item mispriced or repeated");
            }
        }
        for (var pair : pool.pairs()) {
            int low = pair.low().price(), high = pair.high().price();
            t.assertTrue(low < target && target < high, "pair does not bracket target");
            t.assertTrue((long)low * (high - target) + (long)high * (target - low) == (long)target * (high - low),
                    "pair expectation drifted");
            for (var tier : List.of(pair.low(), pair.high())) {
                paired.add(tier);
                if (!tiers.add(tier)) continue;
                for (Item item : tier.items()) {
                    t.assertTrue(seen.add(item) && priced.getOrDefault(item, 0) == tier.price(), "tier item mispriced or repeated");
                }
            }
        }
        for (var tier : tiers) t.assertTrue(tier.price() == target || paired.contains(tier), "unpaired tier");
        t.assertTrue(seen.equals(priced.keySet()), "not every vault-priced item is eligible");
        var random = RandomSource.create(0x51C0A1L);
        long total = 0;
        int draws = 200_000;
        for (int i = 0; i < draws; i++) {
            var stack = pool.roll(random);
            int price = GreedVault.price(stack);
            t.assertTrue(stack.getCount() == 1 && price > 0, "roll returned an invalid treasure");
            total += price;
        }
        double mean = total / (double)draws;
        t.assertTrue(Math.abs(mean - target) < 1.0, "treasure mean " + mean + " vs " + target);
        GreedTreasure.invalidate();
        var reloaded = GreedTreasure.pool();
        t.assertTrue(reloaded != pool && GreedTreasure.pool() == reloaded && reloaded.target() == target
                && !reloaded.roll(RandomSource.create(1)).isEmpty(), "cache did not rebuild on invalidation");
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_trade")
    public static void merchantTycoonTrade(GameTestHelper t) {
        var villager = EntityType.VILLAGER.create(t.getLevel());
        var players = new ArrayList<ServerPlayer>();
        try {
            var p = player(t, true); players.add(p);
            p.scripted = new ScriptedRandom(.2999f);
            long at = now(p);
            NeoForge.EVENT_BUS.post(new TradeWithVillagerEvent(p, new MerchantOffer(new ItemCost(Items.EMERALD, 9), new ItemStack(Items.STONE), 1, 1, 0), villager));
            var gained = carried(p);
            t.assertTrue(gained.size() == 1 && gained.getFirst().getCount() == 1 && GreedVault.price(gained.getFirst()) > 0,
                    "buy did not grant exactly one treasure instead of a refund");
            int value = GreedVault.price(gained.getFirst());
            t.assertTrue(karma(p) == 1100 + 4 + lootKarma(value), "buy trade karma changed");
            t.assertTrue(vault(p).fever == 6 && p.getData(NEXT_TRADE) == at + 80, "buy heat or cooldown changed");

            var miss = player(t, true); players.add(miss);
            miss.scripted = new ScriptedRandom(.3f);
            long missAt = now(miss);
            NeoForge.EVENT_BUS.post(new TradeWithVillagerEvent(miss, new MerchantOffer(new ItemCost(Items.EMERALD), new ItemStack(Items.STONE), 1, 1, 0), villager));
            t.assertTrue(carried(miss).isEmpty() && vault(miss).fever == 0 && karma(miss) == 1104 && miss.getData(NEXT_TRADE) == missAt + 80,
                    "30 percent boundary or trade karma changed");

            var seller = player(t, true); players.add(seller);
            seller.scripted = new ScriptedRandom(.2999f);
            long sellAt = now(seller);
            NeoForge.EVENT_BUS.post(new TradeWithVillagerEvent(seller, new MerchantOffer(new ItemCost(Items.DIRT), new ItemStack(Items.EMERALD), 1, 1, 0), villager));
            gained = carried(seller);
            t.assertTrue(gained.size() == 1 && gained.getFirst().getCount() == 1 && GreedVault.price(gained.getFirst()) > 0,
                    "selling goods for emeralds gave no treasure");
            value = GreedVault.price(gained.getFirst());
            t.assertTrue(karma(seller) == 1100 + 4 + lootKarma(value) && vault(seller).fever == 6 && seller.getData(NEXT_TRADE) == sellAt + 80,
                    "sell reward state changed");

            var barter = player(t, true); players.add(barter);
            barter.scripted = new ScriptedRandom(.2999f);
            NeoForge.EVENT_BUS.post(new TradeWithVillagerEvent(barter, new MerchantOffer(new ItemCost(Items.DIRT), new ItemStack(Items.STONE), 1, 1, 0), villager));
            gained = carried(barter);
            t.assertTrue(gained.size() == 1 && gained.getFirst().getCount() == 1 && GreedVault.price(gained.getFirst()) > 0,
                    "emerald-free trade gave no treasure");
            value = GreedVault.price(gained.getFirst());
            t.assertTrue(karma(barter) == 1100 + lootKarma(value) && barter.getData(NEXT_TRADE) == 0L && vault(barter).fever == 6,
                    "barter unexpectedly paid trade karma or lost heat");

            var rusher = player(t, true); players.add(rusher);
            vault(rusher).rushUntil = now(rusher) + 100;
            rusher.scripted = new ScriptedRandom(.6999f);
            NeoForge.EVENT_BUS.post(new TradeWithVillagerEvent(rusher, new MerchantOffer(new ItemCost(Items.EMERALD), new ItemStack(Items.STONE), 1, 1, 0), villager));
            t.assertTrue(carried(rusher).size() == 1 && vault(rusher).fever == 0, "Rush 70 percent roll failed or heated overflow");
            var rushMiss = player(t, true); players.add(rushMiss);
            vault(rushMiss).rushUntil = now(rushMiss) + 100;
            rushMiss.scripted = new ScriptedRandom(.7f);
            NeoForge.EVENT_BUS.post(new TradeWithVillagerEvent(rushMiss, new MerchantOffer(new ItemCost(Items.EMERALD), new ItemStack(Items.STONE), 1, 1, 0), villager));
            t.assertTrue(carried(rushMiss).isEmpty() && vault(rushMiss).fever == 0, "Rush 70 percent boundary");

            var crosser = player(t, true); players.add(crosser);
            masterEnvy(crosser);
            t.assertTrue(cross(crosser) && knows(crosser, "merchant_tycoon") && !awake(crosser), "cross-path setup");
            int greedKarma = karma(crosser);
            crosser.scripted = new ScriptedRandom(.1499f);
            NeoForge.EVENT_BUS.post(new TradeWithVillagerEvent(crosser, new MerchantOffer(new ItemCost(Items.DIRT), new ItemStack(Items.EMERALD), 1, 1, 0), villager));
            t.assertTrue(carried(crosser).size() == 1 && karma(crosser) == greedKarma && vault(crosser).fever == 0,
                    "15 percent off-path roll failed or changed karma or heat");
            var crossMiss = player(t, true); players.add(crossMiss);
            masterEnvy(crossMiss);
            crossMiss.scripted = new ScriptedRandom(.15f);
            NeoForge.EVENT_BUS.post(new TradeWithVillagerEvent(crossMiss, new MerchantOffer(new ItemCost(Items.DIRT), new ItemStack(Items.EMERALD), 1, 1, 0), villager));
            t.assertTrue(carried(crossMiss).isEmpty() && karma(crossMiss) == greedKarma, "off-path 15 percent boundary or karma changed");
        } finally {
            villager.discard();
            players.forEach(ServerPlayer::discard);
        }
        t.succeed();
    }

    private static void masterEnvy(Trader p) {
        SinEngine.select(p, ENVY);
        SinEngine.karma(p, ENVY, 1100, false);
        SinEngine.update(p, d -> d.defeatEnvy().update(ENVY, d.paths().get(ENVY).grantMimicry(4)));
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_trade")
    public static void merchantVillagerDrops(GameTestHelper t) {
        var level = t.getLevel();
        var skilled = player(t, true);
        var plain = player(t, false);
        var first = EntityType.VILLAGER.create(level);
        var second = EntityType.VILLAGER.create(level);
        try {
            plain.setPos(skilled.position().add(6, 0, 0));
            first.setPos(skilled.position().add(2, 0, 2));
            level.addFreshEntity(first);
            t.assertTrue(first.hurt(skilled.damageSources().playerAttack(skilled), 1000), "skilled kill failed");
            var drops = level.getEntitiesOfClass(ItemEntity.class, first.getBoundingBox().inflate(3),
                    it -> GreedCombat.isFresh(it) && skilled.getUUID().equals(it.getTarget()));
            t.assertTrue(drops.size() == 2, "villager did not drop exactly two treasures");
            t.assertTrue(drops.stream().allMatch(it -> it.getItem().getCount() == 1 && GreedVault.price(it.getItem()) > 0 && it.distanceToSqr(first) < 4),
                    "villager treasure stack or position");
            second.setPos(plain.position().add(2, 0, 2));
            level.addFreshEntity(second);
            t.assertTrue(second.hurt(plain.damageSources().playerAttack(plain), 1000), "plain kill failed");
            t.assertTrue(level.getEntitiesOfClass(ItemEntity.class, second.getBoundingBox().inflate(3),
                    it -> plain.getUUID().equals(it.getTarget())).isEmpty(), "treasure without Merchant Tycoon");
        } finally {
            first.discard(); second.discard(); skilled.discard(); plain.discard();
        }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_slash")
    public static void gildedSlash(GameTestHelper t) {
        var level = t.getLevel();
        var p = new Trader(t);
        var targets = new java.util.ArrayList<net.minecraft.world.entity.monster.Husk>();
        var wall = p.blockPosition().offset(-1, 1, 3);
        var old = level.getBlockState(wall);
        try {
            for (double[] offset : new double[][]{{0, 3.2}, {2.1, 1.5}, {2.1, 6}, {-1.6, 6}, {0, 8.6}, {0, -1}}) {
                var mob = EntityType.HUSK.create(level);
                mob.setPos(p.position().add(offset[0], 0, offset[1]));
                level.addFreshEntity(mob);
                targets.add(mob);
            }
            level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
            var weapon = new ItemStack(REAPER.get());
            t.assertTrue(GreedCombat.reap(p, weapon), "wave cast");
            var wave = level.getEntitiesOfClass(GildedSlash.class, p.getBoundingBox()).getFirst();
            p.setYRot(180); // The in-flight blade must not turn with its caster.
            var middle = targets.getFirst();
            float afterHit = 0;
            for (int tick = 1; tick <= GildedSlash.TICKS + 1; tick++) {
                wave.tickCount = tick;
                wave.tick();
                middle.invulnerableTime = 0; // Do not let vanilla immunity mask duplicate hits.
                if (tick == 2) t.assertTrue(middle.getHealth() == 20, "instant sweep instead of travelling blade");
                if (tick == 4) afterHit = middle.getHealth();
            }
            t.assertTrue(afterHit < 20 && middle.getHealth() == afterHit, "missed or hit a target twice");
            t.assertTrue(targets.get(1).getHealth() == 20 && targets.get(2).getHealth() < 20, "wave did not widen");
            t.assertTrue(targets.get(3).getHealth() == 20, "blade wing passed through cover");
            t.assertTrue(targets.get(4).getHealth() == 20 && targets.get(5).getHealth() == 20 && wave.isRemoved(),
                    "wave exceeded range, struck behind caster or failed to expire");
        } finally {
            level.setBlockAndUpdate(wall, old);
            targets.forEach(Entity::discard);
            p.discard();
        }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_slash")
    public static void gildedSlashWall(GameTestHelper t) {
        var p = new Trader(t);
        var level = t.getLevel();
        var wall = p.blockPosition().offset(0, 1, 2);
        var old = level.getBlockState(wall);
        try {
            level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
            var wave = new GildedSlash(p, 10, false);
            for (int i = 1; i <= 2; i++) {
                wave.tickCount = i;
                wave.tick();
            }
            t.assertTrue(wave.isRemoved() && wave.getZ() <= wall.getZ() + .001, "wave crossed a solid wall");
        } finally {
            level.setBlockAndUpdate(wall, old);
            p.discard();
        }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_plunder")
    public static void plunder(GameTestHelper t) {
        var p = player(t, true);
        var level = t.getLevel();
        var mob = EntityType.HUSK.create(level);
        var elite = EntityType.WARDEN.create(level);
        try {
            mob.setPos(p.position().add(0,0,3));
            level.addFreshEntity(mob);
            t.assertTrue(SinEngine.cast(p, 1) && mob.getHealth() < 20 && !SinEngine.cast(p, 1), "plunder hit or cooldown");
            refund(p);
            t.assertTrue(!SinEngine.cast(p, 1), "regular enemy farm");
            mob.discard();
            elite.setPos(p.position().add(0,0,3));
            level.addFreshEntity(elite);
            t.assertTrue(SinEngine.cast(p, 1) && of(p).shield == 4, "elite first band");
            refund(p);
            t.assertTrue(!SinEngine.cast(p, 1), "repeat within 15% band");
            elite.setHealth(elite.getMaxHealth() * .84f);
            elite.invulnerableTime = 0;
            t.assertTrue(SinEngine.cast(p, 1) && of(p).shield == 8, "next band did not pay");
            refund(p);
            elite.setHealth(elite.getMaxHealth());
            t.assertTrue(!SinEngine.cast(p, 1), "healing replayed band");
            t.assertTrue(SinEngine.cast(p, 2) && !SinEngine.cast(p, 2), "Midas target");
            elite.invulnerableTime = 0;
            float before = elite.getHealth();
            GreedCombat.strike(p, elite, 10);
            t.assertTrue(before-elite.getHealth() >= 11.9f && level.getEntitiesOfClass(ItemEntity.class,
                    elite.getBoundingBox().inflate(2), e -> e.getItem().is(Items.GOLD_INGOT)).size() >= 1, "gold shell did not shatter");
            t.assertTrue(karma(p) == 1100 && vault(p).fever == 82, "R/V or shell paid karma or lost fever");
        } finally { mob.discard(); elite.discard(); p.discard(); }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_mining")
    public static void naturalOnly(GameTestHelper t) {
        var p = player(t, false);
        var level = t.getLevel();
        var pos = p.blockPosition().east(2);
        try {
            p.getInventory().setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
            for (boolean placed : new boolean[]{false, true}) {
                var previous = BlockSnapshot.create(level.dimension(), level, pos);
                level.setBlockAndUpdate(pos, Blocks.GOLD_ORE.defaultBlockState());
                if (placed) NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(previous, Blocks.STONE.defaultBlockState(), p));
                t.assertTrue(p.gameMode.destroyBlock(pos), "gold mining");
                var drops = level.getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(pos).inflate(.5),
                        item -> item.getItem().is(Items.RAW_GOLD));
                t.assertTrue(drops.size() == 1 && GreedCombat.isFresh(drops.getFirst()) != placed, "ore provenance");
                t.assertTrue(karma(p) == (placed ? 9 : 4), "natural gold valuation or placed break");
                var item = drops.getFirst();
                item.setNoPickUpDelay();
                item.playerTouch(p);
                t.assertTrue(karma(p) == 9, "placed pickup paid or natural loot missing");
            }
        } finally { level.removeBlock(pos,false); p.discard(); }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_combat")
    public static void combatNeedsCollection(GameTestHelper t) {
        var p = player(t, true);
        var enemy = EntityType.RAVAGER.create(t.getLevel());
        try {
            enemy.setPos(p.position().add(0,0,2));
            p.getInventory().setItem(0, new ItemStack(REAPER.get()));
            enemy.hurt(p.damageSources().playerAttack(p), 2);
            t.assertTrue(karma(p) == 1100 && vault(p).fever == 17, "reaper or passive rewarded on hit");
            t.assertTrue(SinEngine.cast(p, 3) && karma(p) == 1100 && vault(p).fever == 33, "vortex paid on cast");
            of(p).bounty = enemy.getUUID();
            of(p).bountyUntil = now(p)+100;
            enemy.invulnerableTime = 0;
            enemy.hurt(p.damageSources().playerAttack(p), 1000);
            var loot = t.getLevel().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(5),
                    it -> p.getUUID().equals(it.getTarget()));
            t.assertTrue(karma(p) == 1100 && loot.size() >= 5 && loot.stream().allMatch(GreedCombat::isFresh),
                    "kill, bounty or extra loot settled before collection");
            loot.forEach(item -> item.playerTouch(p));
            t.assertTrue(karma(p) > 1100, "no karma on collection");
        } finally { enemy.discard(); p.discard(); }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_mining")
    public static void midasMining(GameTestHelper t) {
        var p = player(t, true);
        var level = t.getLevel();
        var pos = p.blockPosition().offset(0,1,3);
        java.util.function.Consumer<BlockEvent.BreakEvent> protect = event -> {
            if (event.getPlayer() == p && event.getPos().equals(pos.above())) event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(protect);
        try {
            level.setBlockAndUpdate(pos, Blocks.DIAMOND_ORE.defaultBlockState());
            level.setBlockAndUpdate(pos.above(), Blocks.GOLD_ORE.defaultBlockState());
            level.setBlockAndUpdate(pos.east(), Blocks.BEDROCK.defaultBlockState());
            level.setBlockAndUpdate(pos.west(), Blocks.CHEST.defaultBlockState());
            t.assertTrue(SinEngine.cast(p, 2) && level.getBlockState(pos).isAir() && level.getBlockState(pos.east()).is(Blocks.BEDROCK)
                    && level.getBlockState(pos.west()).is(Blocks.CHEST) && level.getBlockState(pos.above()).is(Blocks.GOLD_ORE),
                    "wave geometry or protected block");
            t.assertTrue(p.getInventory().countItem(Items.GOLD_NUGGET) == 0, "solo dividend still took an inventory slot");
            int before = karma(p);
            t.assertTrue(before == 1100 || before == 1101, "Midas paid beyond a direct dividend");
            var drops = level.getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(6),
                    it -> it.getItem().is(Items.DIAMOND) && GreedCombat.isFresh(it));
            t.assertTrue(!drops.isEmpty(), "Midas lost loot");
            drops.getFirst().setNoPickUpDelay();
            drops.getFirst().playerTouch(p);
            t.assertTrue(karma(p) >= before + 9 && karma(p) <= before + 12, "Midas collection value");
        } finally {
            NeoForge.EVENT_BUS.unregister(protect);
            level.removeBlock(pos.above(), false);
            for (int i = -1; i <= 1; i++) level.removeBlock(pos.offset(i,0,0), false);
            p.discard();
        }
        t.succeed();
    }

    private static long midasCooldown(ServerPlayer p) {
        return p.getData(SinData.PLAYER).paths().get(GREED).cooldowns().getOrDefault("midas_touch", 0L);
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_mining")
    public static void midasWaveCooldown(GameTestHelper t) {
        var p = player(t, true);
        var level = t.getLevel();
        var pos = p.blockPosition().offset(0, 1, 3);
        var saved = new HashMap<BlockPos, net.minecraft.world.level.block.state.BlockState>();
        var mob = EntityType.HUSK.create(level);
        try {
            // Clear the whole 3x3x3 around the center so each wave only mines that one block.
            for (var cursor : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
                var at = cursor.immutable();
                saved.put(at, level.getBlockState(at));
                level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
            }
            level.setBlockAndUpdate(pos, Blocks.DIAMOND_ORE.defaultBlockState());
            long castOre = now(p);
            t.assertTrue(SinEngine.cast(p, 2) && level.getBlockState(pos).isAir(), "ore wave");
            t.assertTrue(midasCooldown(p) == castOre + 10, "ore wave cooldown");
            t.assertTrue(!SinEngine.cast(p, 2), "ore wave did not cool down");
            refund(p);
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            long castStone = now(p);
            t.assertTrue(SinEngine.cast(p, 2) && level.getBlockState(pos).isAir(), "stone wave");
            t.assertTrue(midasCooldown(p) == castStone + 40, "stone wave cooldown");
            refund(p);
            mob.setPos(p.position().add(0, 0, 3));
            t.assertTrue(level.addFreshEntity(mob), "husk spawn");
            long castHit = now(p);
            t.assertTrue(SinEngine.cast(p, 2) && mob.getHealth() < mob.getMaxHealth(), "combat wave");
            t.assertTrue(midasCooldown(p) == castHit + SkillTrees.get(GREED).get("midas_touch").cooldown(), "combat cooldown");
        } finally {
            mob.discard();
            saved.forEach(level::setBlockAndUpdate);
            p.discard();
        }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_mining")
    public static void midasSmeltsOreDrops(GameTestHelper t) {
        var p = midasMiner(t);
        var level = t.getLevel();
        var center = p.blockPosition().offset(0, 1, 3);
        // The pick ray runs straight +Z into centre: keep every other ore in that same XY plane so it cannot intercept.
        var spots = List.of(center, center.above(), center.below(), center.west(), center.east(), center.offset(1, 1, 0));
        var ores = List.of(Blocks.COPPER_ORE, Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE, Blocks.COPPER_ORE,
                Blocks.GOLD_ORE, Blocks.COAL_ORE);
        int[] raw = new int[4]; // Copper, iron, gold and coal as the loot tables (Fortune included) really rolled them.
        int[] fortune = new int[1];
        Consumer<BlockDropsEvent> record = e -> {
            if (e.getBreaker() != p) return;
            fortune[0] = e.getTool().getEnchantments().getLevel(p.registryAccess().holderOrThrow(Enchantments.FORTUNE));
            for (var drop : e.getDrops()) {
                var stack = drop.getItem();
                if (stack.is(Items.RAW_COPPER)) raw[0] += stack.getCount();
                else if (stack.is(Items.RAW_IRON)) raw[1] += stack.getCount();
                else if (stack.is(Items.RAW_GOLD)) raw[2] += stack.getCount();
                else if (stack.is(Items.COAL)) raw[3] += stack.getCount();
            }
        };
        NeoForge.EVENT_BUS.addListener(record);
        try {
            for (int i = 0; i < spots.size(); i++) level.setBlockAndUpdate(spots.get(i), ores.get(i).defaultBlockState());
            var drops = midasCast(t, p, center);
            t.assertTrue(spots.stream().allMatch(pos -> level.getBlockState(pos).isAir()), "wave missed ore");
            t.assertTrue(raw[0] > 0 && raw[1] > 0 && raw[2] > 0 && fortune[0] == 4, "loot tables did not roll fortune raw ore");
            t.assertTrue(count(drops, Items.COPPER_INGOT) == raw[0] && count(drops, Items.IRON_INGOT) == raw[1]
                    && count(drops, Items.GOLD_INGOT) == raw[2], "ingot counts must match actual raw drops 1:1");
            t.assertTrue(count(drops, Items.RAW_COPPER) == 0 && count(drops, Items.RAW_IRON) == 0
                    && count(drops, Items.RAW_GOLD) == 0 && count(drops, Items.GOLD_NUGGET) == 0, "raw or nugget gold leaked");
            t.assertTrue(raw[3] > 0 && count(drops, Items.COAL) == raw[3], "unmatched coal must keep its actual count");
            long until = p.getData(SinData.PLAYER).paths().get(GREED).cooldowns().getOrDefault("midas_touch", 0L);
            t.assertTrue(until == now(p) + 10,
                    "Mining-only Midas wave must cool down in 10 ticks (until=" + until + ", now=" + now(p) + ")");
            t.assertTrue(!SinEngine.cast(p, 2), "cooldown not enforced");
        } finally {
            NeoForge.EVENT_BUS.unregister(record);
            spots.forEach(pos -> level.removeBlock(pos, false));
            p.discard();
        }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_mining")
    public static void midasPoolsGoldNuggets(GameTestHelper t) {
        var p = midasMiner(t);
        var level = t.getLevel();
        p.scripted = new ScriptedRandom(.999f); // Rounding offset high enough for any remainder to round up.
        var center = p.blockPosition().offset(0, 1, 3);
        var ores = new ArrayList<BlockPos>();
        // Fixed-Z XY face: a block north of centre would intercept the +Z pick ray.
        for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) ores.add(center.offset(x, y, 0));
        int[] nuggets = new int[1];
        Consumer<BlockDropsEvent> record = e -> {
            if (e.getBreaker() != p) return;
            for (var drop : e.getDrops()) if (drop.getItem().is(Items.GOLD_NUGGET)) nuggets[0] += drop.getItem().getCount();
        };
        NeoForge.EVENT_BUS.addListener(record);
        try {
            for (var pos : ores) level.setBlockAndUpdate(pos, Blocks.NETHER_GOLD_ORE.defaultBlockState());
            var drops = midasCast(t, p, center);
            t.assertTrue(ores.stream().allMatch(pos -> level.getBlockState(pos).isAir()), "wave missed nether gold");
            int total = nuggets[0];
            t.assertTrue(total >= 2 * ores.size(), "nether gold did not roll nuggets: " + total);
            int expected = total / 9 + (total % 9 > 0 ? 1 : 0);
            t.assertTrue(count(drops, Items.GOLD_INGOT) == expected,
                    "pooled nuggets gave " + count(drops, Items.GOLD_INGOT) + " ingots, expected " + expected);
            t.assertTrue(count(drops, Items.GOLD_NUGGET) == 0 && count(drops, Items.RAW_GOLD) == 0, "nuggets or raw gold returned");
            t.assertTrue(drops.stream().filter(d -> d.getItem().is(Items.GOLD_INGOT)).allMatch(GreedCombat::isFresh),
                    "folded gold is not fresh");
        } finally {
            NeoForge.EVENT_BUS.unregister(record);
            ores.forEach(pos -> level.removeBlock(pos, false));
            p.discard();
        }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_mining")
    public static void midasPlacedGoldStaysUncredited(GameTestHelper t) {
        var p = midasMiner(t);
        var level = t.getLevel();
        p.scripted = new ScriptedRandom(.999f);
        var center = p.blockPosition().offset(0, 1, 3);
        try {
            var previous = BlockSnapshot.create(level.dimension(), level, center);
            level.setBlockAndUpdate(center, Blocks.NETHER_GOLD_ORE.defaultBlockState());
            NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(previous, Blocks.STONE.defaultBlockState(), p));
            var drops = midasCast(t, p, center);
            var ingots = drops.stream().filter(d -> d.getItem().is(Items.GOLD_INGOT)).toList();
            t.assertTrue(!ingots.isEmpty() && ingots.stream().noneMatch(GreedCombat::isFresh), "placed gold became fresh");
            t.assertTrue(drops.stream().noneMatch(d -> d.getItem().is(Items.GOLD_NUGGET) || d.getItem().is(Items.RAW_GOLD)), "placed gold stayed raw");
            t.assertTrue(karma(p) == 1100, "cast already paid for placed gold");
            var ingot = ingots.getFirst();
            ingot.setNoPickUpDelay();
            ingot.playerTouch(p);
            t.assertTrue(p.getInventory().countItem(Items.GOLD_INGOT) > 0 && karma(p) == 1100, "placed gold paid karma on pickup");
        } finally {
            level.removeBlock(center, false);
            p.discard();
        }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_mining")
    public static void midasMixedGoldKeepsFreshShare(GameTestHelper t) {
        var p = midasMiner(t);
        var level = t.getLevel();
        p.scripted = new ScriptedRandom(0f); // Same rounding offset floors both the fresh share and the total.
        var center = p.blockPosition().offset(0, 1, 3);
        var placed = center.above();
        int[] fresh = new int[1];
        int[] stale = new int[1];
        Consumer<BlockDropsEvent> record = e -> {
            if (e.getBreaker() != p) return;
            boolean isPlaced = e.getPos().equals(placed);
            for (var drop : e.getDrops()) if (drop.getItem().is(Items.GOLD_NUGGET)) {
                if (isPlaced) stale[0] += drop.getItem().getCount();
                else fresh[0] += drop.getItem().getCount();
            }
            for (int i = 0; i < 9; i++)
                e.getDrops().add(new ItemEntity(level, e.getPos().getX() + .5, e.getPos().getY() + .5, e.getPos().getZ() + .5,
                        new ItemStack(Items.GOLD_NUGGET)));
            if (isPlaced) stale[0] += 9;
            else fresh[0] += 9;
        };
        NeoForge.EVENT_BUS.addListener(record);
        try {
            var previous = BlockSnapshot.create(level.dimension(), level, placed);
            level.setBlockAndUpdate(center, Blocks.NETHER_GOLD_ORE.defaultBlockState());
            level.setBlockAndUpdate(placed, Blocks.NETHER_GOLD_ORE.defaultBlockState());
            NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(previous, Blocks.STONE.defaultBlockState(), p));
            var drops = midasCast(t, p, center);
            int total = fresh[0] + stale[0];
            int gotTotal = count(drops, Items.GOLD_INGOT);
            int gotFresh = drops.stream().filter(GreedCombat::isFresh).filter(d -> d.getItem().is(Items.GOLD_INGOT))
                    .mapToInt(d -> d.getItem().getCount()).sum();
            t.assertTrue(gotTotal == total / 9 && gotFresh == fresh[0] / 9,
                    "mixed pool fresh " + gotFresh + "/" + fresh[0] / 9 + ", total " + gotTotal + "/" + total / 9);
            t.assertTrue(gotFresh > 0 && gotTotal > gotFresh, "mixed test did not get fresh and stale ingots");
            t.assertTrue(count(drops, Items.GOLD_NUGGET) == 0, "mixed pool returned nuggets");
        } finally {
            NeoForge.EVENT_BUS.unregister(record);
            level.removeBlock(center, false);
            level.removeBlock(placed, false);
            p.discard();
        }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_mining")
    public static void midasSplitsFoldedGoldStacks(GameTestHelper t) {
        var p = midasMiner(t);
        var level = t.getLevel();
        p.scripted = new ScriptedRandom(.999f);
        var center = p.blockPosition().offset(0, 1, 3);
        int[] nuggets = new int[1];
        int[] added = new int[1];
        Consumer<BlockDropsEvent> record = e -> {
            if (e.getBreaker() != p) return;
            for (var drop : e.getDrops()) if (drop.getItem().is(Items.GOLD_NUGGET)) nuggets[0] += drop.getItem().getCount();
            if (added[0] == 0) {
                added[0] = 1;
                var pos = e.getPos();
                e.getDrops().add(new ItemEntity(level, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, new ItemStack(Items.GOLD_NUGGET, 600)));
                nuggets[0] += 600;
            }
        };
        NeoForge.EVENT_BUS.addListener(record);
        try {
            level.setBlockAndUpdate(center, Blocks.NETHER_GOLD_ORE.defaultBlockState());
            var drops = midasCast(t, p, center);
            int expected = nuggets[0] / 9 + (nuggets[0] % 9 > 0 ? 1 : 0);
            var ingots = drops.stream().filter(d -> d.getItem().is(Items.GOLD_INGOT)).toList();
            t.assertTrue(expected > 64 && count(drops, Items.GOLD_INGOT) == expected, "large nugget pool total");
            t.assertTrue(ingots.size() > 1 && ingots.stream().allMatch(d -> d.getItem().getCount() <= d.getItem().getMaxStackSize()),
                    "folded gold stack exceeds its max stack size");
            t.assertTrue(count(drops, Items.GOLD_NUGGET) == 0, "large nugget stack was returned");
        } finally {
            NeoForge.EVENT_BUS.unregister(record);
            level.removeBlock(center, false);
            p.discard();
        }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_mining")
    public static void midasFoldsStoneNugget(GameTestHelper t) {
        var p = midasMiner(t);
        var level = t.getLevel();
        var center = p.blockPosition().offset(0, 1, 3);
        // Centre stone: .9 skips its 28% roll, .5 takes the nugget branch, .999 rounds the 1/9 remainder up.
        p.scripted = new SequenceRandom(.9f, .5f, .999f);
        try {
            level.setBlockAndUpdate(center, Blocks.STONE.defaultBlockState());
            var drops = midasCast(t, p, center);
            t.assertTrue(level.getBlockState(center).isAir(), "Midas did not mine stone");
            t.assertTrue(count(drops, Items.GOLD_INGOT) == 1, "stone nugget did not fold to an ingot");
            t.assertTrue(count(drops, Items.GOLD_NUGGET) == 0 && count(drops, Items.RAW_GOLD) == 0, "stone gold returned raw");
        } finally {
            level.removeBlock(center, false);
            p.discard();
        }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_mining")
    public static void midasRemainderMisses(GameTestHelper t) {
        var p = midasMiner(t);
        var level = t.getLevel();
        var center = p.blockPosition().offset(0, 1, 3);
        p.scripted = new SequenceRandom(.9f, .5f, 0f); // One nugget; rounding offset 0 misses the 1/9 chance.
        try {
            level.setBlockAndUpdate(center, Blocks.STONE.defaultBlockState());
            var drops = midasCast(t, p, center);
            t.assertTrue(level.getBlockState(center).isAir(), "Midas did not mine stone");
            t.assertTrue(count(drops, Items.GOLD_INGOT) == 0 && count(drops, Items.GOLD_NUGGET) == 0
                    && count(drops, Items.RAW_GOLD) == 0, "missed remainder returned gold");
        } finally {
            level.removeBlock(center, false);
            p.discard();
        }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_mining")
    public static void midasConvertsStoneRawGold(GameTestHelper t) {
        var p = midasMiner(t);
        var level = t.getLevel();
        var center = p.blockPosition().offset(0, 1, 3);
        p.scripted = new SequenceRandom(.9f, 0f); // Centre stone, then the raw-gold branch.
        try {
            level.setBlockAndUpdate(center, Blocks.STONE.defaultBlockState());
            var drops = midasCast(t, p, center);
            t.assertTrue(level.getBlockState(center).isAir(), "Midas did not mine stone");
            t.assertTrue(count(drops, Items.GOLD_INGOT) == 1 && count(drops, Items.RAW_GOLD) == 0 && count(drops, Items.GOLD_NUGGET) == 0,
                    "stone raw gold must become one gold ingot");
        } finally {
            level.removeBlock(center, false);
            p.discard();
        }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_mining")
    public static void midasSmeltsPassiveExtraDrop(GameTestHelper t) {
        var p = player(t, true);
        var level = t.getLevel();
        var center = p.blockPosition().offset(0, 1, 3);
        p.scripted = new SequenceRandom(0f, .999f); // Greedy Excavation procs, then the folded nugget rounds up.
        int[] raw = new int[1];
        Consumer<BlockDropsEvent> record = e -> {
            if (e.getBreaker() != p) return;
            for (var drop : e.getDrops()) if (drop.getItem().is(Items.RAW_COPPER)) raw[0] += drop.getItem().getCount();
        };
        NeoForge.EVENT_BUS.addListener(record);
        try {
            level.setBlockAndUpdate(center, Blocks.COPPER_ORE.defaultBlockState());
            var drops = midasCast(t, p, center);
            int ingots = count(drops, Items.COPPER_INGOT);
            t.assertTrue(ingots > raw[0] && ingots <= raw[0] + 2, "passive extra raw copper was not smelted: " + ingots + " vs " + raw[0]);
            t.assertTrue(count(drops, Items.RAW_COPPER) == 0, "raw copper leaked");
            t.assertTrue(of(p).nextOre > 0, "Greedy Excavation did not proc");
            t.assertTrue(p.getInventory().countItem(Items.GOLD_NUGGET) == 0, "solo dividend still took an inventory slot");
            t.assertTrue(karma(p) == 1101 && of(p).nextDividend == now(p) + 40, "dividend karma or cooldown changed");
            t.assertTrue(vault(p).fever == 28, "dividend heat changed");
            var gold = drops.stream().filter(d -> d.getItem().is(Items.GOLD_INGOT)).toList();
            t.assertTrue(gold.size() == 1 && !GreedCombat.isFresh(gold.getFirst()), "solo dividend was not pooled as non-fresh gold");
            t.assertTrue(count(drops, Items.GOLD_NUGGET) == 0, "solo dividend nugget reached the world");
        } finally {
            NeoForge.EVENT_BUS.unregister(record);
            level.removeBlock(center, false);
            p.discard();
        }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_chain_mixed")
    public static void midasChainsMixedOresBeyondShell(GameTestHelper t) {
        var p = midasMiner(t);
        var level = t.getLevel();
        var center = p.blockPosition().offset(0, 1, 3);
        var plot = new Plot(t);
        int[][] offsets = {{0,0,0},{1,0,0},{1,1,0},{2,1,0},{3,1,0},{4,1,0},{4,2,1},{5,2,1},{6,2,1},{7,3,2},{8,3,2}};
        Block[] blocks = {MirrorRift.CRYSTAL.get(), Blocks.IRON_ORE, Blocks.DEEPSLATE_DIAMOND_ORE, Blocks.GOLD_ORE,
                Blocks.COAL_ORE, Blocks.COPPER_ORE, Blocks.LAPIS_ORE, Blocks.DIAMOND_ORE,
                Blocks.NETHER_GOLD_ORE, Blocks.DEEPSLATE_REDSTONE_ORE, Blocks.EMERALD_ORE};
        var chain = new ArrayList<BlockPos>();
        for (int i = 0; i < blocks.length; i++) {
            var pos = center.offset(offsets[i][0], offsets[i][1], offsets[i][2]);
            plot.set(pos, blocks[i]);
            chain.add(pos);
        }
        List<ItemEntity> drops = List.of();
        try {
            drops = midasCast(t, p, center, 24);
            t.assertTrue(chain.stream().allMatch(pos -> level.getBlockState(pos).isAir()),
                    "mixed ores did not chain beyond the old one-block shell");
            t.assertTrue(count(drops, MirrorRift.CRYSTAL.get().asItem()) == 1, "crystal cluster did not drop normally");
            t.assertTrue(count(drops, Items.COAL) > 0 && count(drops, Items.DIAMOND) > 0 && count(drops, Items.EMERALD) > 0
                    && count(drops, Items.LAPIS_LAZULI) > 0 && count(drops, Items.REDSTONE) > 0, "ore drops missing");
            t.assertTrue(count(drops, Items.IRON_INGOT) > 0 && count(drops, Items.GOLD_INGOT) > 0
                    && count(drops, Items.COPPER_INGOT) > 0, "raw ore drops were not smelted");
            t.assertTrue(count(drops, Items.RAW_IRON) == 0 && count(drops, Items.RAW_GOLD) == 0
                    && count(drops, Items.RAW_COPPER) == 0 && count(drops, Items.GOLD_NUGGET) == 0, "raw drops leaked");
        } finally {
            drops.forEach(Entity::discard);
            plot.restore();
            p.discard();
        }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_chain_corner")
    public static void midasChainsTrueDiagonal(GameTestHelper t) {
        var p = midasMiner(t);
        var level = t.getLevel();
        var center = p.blockPosition().offset(0, 1, 3);
        var plot = new Plot(t);
        int[][] offsets = {{0,0,0},{1,1,1},{2,2,2},{3,3,3}};
        Block[] blocks = {Blocks.IRON_ORE, Blocks.GOLD_ORE, Blocks.COPPER_ORE, Blocks.DIAMOND_ORE};
        var chain = new ArrayList<BlockPos>();
        for (int i = 0; i < blocks.length; i++) {
            var pos = center.offset(offsets[i][0], offsets[i][1], offsets[i][2]);
            plot.set(pos, blocks[i]);
            chain.add(pos);
        }
        // Face neighbours are plain stone: only three-axis corner-to-corner steps connect this chain.
        var stone = List.of(center.offset(1,0,0), center.offset(0,1,0), center.offset(0,0,1));
        stone.forEach(pos -> plot.set(pos, Blocks.STONE));
        List<ItemEntity> drops = List.of();
        try {
            drops = midasCast(t, p, center, 24);
            t.assertTrue(chain.stream().allMatch(pos -> level.getBlockState(pos).isAir()),
                    "three-axis diagonal chain did not connect");
            t.assertTrue(stone.stream().allMatch(pos -> level.getBlockState(pos).is(Blocks.STONE)),
                    "stone was mined or used as a bridge on an ore cast");
            t.assertTrue(count(drops, Items.IRON_INGOT) > 0 && count(drops, Items.GOLD_INGOT) > 0
                    && count(drops, Items.COPPER_INGOT) > 0 && count(drops, Items.DIAMOND) > 0, "diagonal chain drops missing");
        } finally {
            drops.forEach(Entity::discard);
            plot.restore();
            p.discard();
        }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_chain_raw")
    public static void midasChainsRawBlocksOneToOne(GameTestHelper t) {
        var p = midasMiner(t);
        var level = t.getLevel();
        var center = p.blockPosition().offset(0, 1, 3);
        var plot = new Plot(t);
        int[][] offsets = {{0,0,0},{1,0,0},{1,1,0},{2,1,0},{3,1,0}};
        Block[] blocks = {Blocks.RAW_IRON_BLOCK, Blocks.RAW_COPPER_BLOCK, Blocks.RAW_GOLD_BLOCK, Blocks.RAW_IRON_BLOCK, Blocks.COAL_ORE};
        var chain = new ArrayList<BlockPos>();
        for (int i = 0; i < blocks.length; i++) {
            var pos = center.offset(offsets[i][0], offsets[i][1], offsets[i][2]);
            plot.set(pos, blocks[i]);
            chain.add(pos);
        }
        List<ItemEntity> drops = List.of();
        try {
            drops = midasCast(t, p, center, 16);
            t.assertTrue(chain.stream().allMatch(pos -> level.getBlockState(pos).isAir()), "raw block chain stopped");
            t.assertTrue(count(drops, Items.COAL) > 0, "raw block chain did not continue into an ordinary ore");
            t.assertTrue(count(drops, Items.IRON_BLOCK) == 2 && count(drops, Items.GOLD_BLOCK) == 1
                    && count(drops, Items.COPPER_BLOCK) == 1, "raw blocks did not convert 1:1 to metal blocks");
            t.assertTrue(count(drops, Items.RAW_IRON_BLOCK) == 0 && count(drops, Items.RAW_GOLD_BLOCK) == 0
                    && count(drops, Items.RAW_COPPER_BLOCK) == 0, "raw block drops leaked");
            t.assertTrue(count(drops, Items.IRON_INGOT) == 0 && count(drops, Items.GOLD_INGOT) == 0
                    && count(drops, Items.COPPER_INGOT) == 0 && count(drops, Items.GOLD_NUGGET) == 0,
                    "raw blocks were smelted instead of converted to metal blocks");
            t.assertTrue(drops.stream().filter(d -> d.getItem().is(Items.IRON_BLOCK) || d.getItem().is(Items.GOLD_BLOCK)
                    || d.getItem().is(Items.COPPER_BLOCK)).noneMatch(GreedCombat::isFresh),
                    "converted metal block drops must not be fresh");
        } finally {
            drops.forEach(Entity::discard);
            plot.restore();
            p.discard();
        }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_chain_finished")
    public static void midasChainsFinishedMineralBlocks(GameTestHelper t) {
        var p = midasMiner(t);
        var level = t.getLevel();
        var center = p.blockPosition().offset(0, 1, 3);
        var plot = new Plot(t);
        int[] xs = {0, 1, 1, 2, 3, 4, 5, 6, 7};
        int[] ys = {0, 0, 1, 1, 1, 1, 1, 1, 1};
        Block[] blocks = {Blocks.IRON_BLOCK, Blocks.GOLD_BLOCK, Blocks.COPPER_BLOCK, Blocks.COAL_BLOCK,
                Blocks.DIAMOND_BLOCK, Blocks.EMERALD_BLOCK, Blocks.LAPIS_BLOCK, Blocks.REDSTONE_BLOCK, Blocks.NETHERITE_BLOCK};
        Item[] expected = {Items.IRON_BLOCK, Items.GOLD_BLOCK, Items.COPPER_BLOCK, Items.COAL_BLOCK,
                Items.DIAMOND_BLOCK, Items.EMERALD_BLOCK, Items.LAPIS_BLOCK, Items.REDSTONE_BLOCK, Items.NETHERITE_BLOCK};
        var chain = new ArrayList<BlockPos>();
        for (int i = 0; i < blocks.length; i++) {
            var pos = center.offset(xs[i], ys[i], 0);
            plot.set(pos, blocks[i]);
            chain.add(pos);
        }
        // Organic storage must neither join the cast nor bridge through to the ores hidden behind it.
        var hay = center.offset(1, 1, 1);
        var behindHay = center.offset(1, 1, 2);
        var bone = center.offset(4, 1, 1);
        var behindBone = center.offset(4, 1, 2);
        plot.set(hay, Blocks.HAY_BLOCK);
        plot.set(behindHay, Blocks.IRON_ORE);
        plot.set(bone, Blocks.BONE_BLOCK);
        plot.set(behindBone, Blocks.GOLD_ORE);
        List<ItemEntity> drops = List.of();
        try {
            drops = midasCast(t, p, center, 24);
            t.assertTrue(chain.stream().allMatch(pos -> level.getBlockState(pos).isAir()),
                    "finished mineral block chain stopped at a non-mineral or missing mineral type");
            for (Item item : expected) t.assertTrue(count(drops, item) == 1, "finished block drop changed: " + item);
            t.assertTrue(drops.stream().noneMatch(GreedCombat::isFresh), "finished mineral block drops must not be fresh");
            t.assertTrue(drops.stream().mapToInt(d -> d.getItem().getCount()).sum() == blocks.length,
                    "finished blocks produced extra or missing drops");
            t.assertTrue(level.getBlockState(hay).is(Blocks.HAY_BLOCK) && level.getBlockState(bone).is(Blocks.BONE_BLOCK),
                    "non-mineral storage block was mined");
            t.assertTrue(level.getBlockState(behindHay).is(Blocks.IRON_ORE) && level.getBlockState(behindBone).is(Blocks.GOLD_ORE),
                    "chain passed through hay or bone storage");
        } finally {
            drops.forEach(Entity::discard);
            plot.restore();
            p.discard();
        }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_chain_cut")
    public static void midasChainStopsAtBarriersAndCancellation(GameTestHelper t) {
        var p = midasMiner(t);
        var level = t.getLevel();
        var center = p.blockPosition().offset(0, 1, 3);
        var plot = new Plot(t);
        var gate = center.offset(1, 0, 0);
        var blockedGold = center.offset(2, 0, 0);
        var blockedCopper = center.offset(3, 0, 0);
        var branch = center.offset(0, 1, 0);
        var stone = center.offset(0, 0, 1);
        var behindStone = center.offset(0, 0, 2);
        plot.set(center, Blocks.IRON_ORE);
        plot.set(gate, Blocks.DIAMOND_ORE);
        plot.set(blockedGold, Blocks.GOLD_ORE);
        plot.set(blockedCopper, Blocks.COPPER_ORE);
        plot.set(branch, Blocks.COAL_ORE);
        plot.set(stone, Blocks.DEEPSLATE);
        plot.set(behindStone, Blocks.COAL_ORE);
        Consumer<BlockEvent.BreakEvent> protect = e -> {
            if (e.getPlayer() == p && e.getPos().equals(gate)) e.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(protect);
        List<ItemEntity> drops = List.of();
        try {
            drops = midasCast(t, p, center, 16);
            t.assertTrue(level.getBlockState(center).isAir() && level.getBlockState(branch).isAir(),
                    "unprotected part of the chain was skipped");
            t.assertTrue(level.getBlockState(gate).is(Blocks.DIAMOND_ORE), "cancelled block was broken");
            t.assertTrue(level.getBlockState(blockedGold).is(Blocks.GOLD_ORE) && level.getBlockState(blockedCopper).is(Blocks.COPPER_ORE),
                    "chain crossed a cancelled block");
            t.assertTrue(level.getBlockState(stone).is(Blocks.DEEPSLATE) && level.getBlockState(behindStone).is(Blocks.COAL_ORE),
                    "stone was mined or used as a bridge on an ore cast");
            t.assertTrue(count(drops, Items.DIAMOND) == 0 && count(drops, Items.GOLD_INGOT) == 0
                    && count(drops, Items.COPPER_INGOT) == 0, "blocked ores still dropped");
            t.assertTrue(count(drops, Items.IRON_INGOT) > 0 && count(drops, Items.COAL) > 0, "reachable ores did not drop");
        } finally {
            NeoForge.EVENT_BUS.unregister(protect);
            drops.forEach(Entity::discard);
            plot.restore();
            p.discard();
        }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_chain_cap")
    public static void midasChainStopsAt64(GameTestHelper t) {
        var p = midasMiner(t);
        var level = t.getLevel();
        var center = p.blockPosition().offset(0, 1, 3);
        var plot = new Plot(t);
        var cluster = new ArrayList<BlockPos>();
        for (int x = -1; x <= 2; x++) for (int y = -1; y <= 2; y++) for (int z = 0; z <= 4; z++) {
            var pos = center.offset(x, y, z);
            plot.set(pos, Blocks.IRON_ORE);
            cluster.add(pos);
        }
        List<ItemEntity> drops = List.of();
        try {
            drops = midasCast(t, p, center, 24);
            long mined = cluster.stream().filter(pos -> level.getBlockState(pos).isAir()).count();
            long left = cluster.stream().filter(pos -> level.getBlockState(pos).is(Blocks.IRON_ORE)).count();
            t.assertTrue(cluster.size() == 80 && mined == 64 && left == 16,
                    "Midas should break exactly 64 of 80 connected ores, broke " + mined);
            t.assertTrue(count(drops, Items.IRON_INGOT) > 0 && count(drops, Items.RAW_IRON) == 0,
                    "capped chain did not smelt its actual drops");
        } finally {
            drops.forEach(Entity::discard);
            plot.restore();
            p.discard();
        }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_chain_stone")
    public static void midasStoneKeepsOldShellWithoutChaining(GameTestHelper t) {
        var p = midasMiner(t);
        var level = t.getLevel();
        var center = p.blockPosition().offset(0, 1, 3);
        var plot = new Plot(t);
        p.scripted = new SequenceRandom(.9f, .5f, .999f); // Centre stone breaks for a nugget; the remainder rounds up.
        plot.set(center, Blocks.STONE);
        var inner = center.offset(0, 0, 1);
        var beyond = center.offset(0, 0, 2);
        var innerCorner = center.offset(1, 1, 1);
        var beyondCorner = center.offset(2, 2, 2);
        plot.set(inner, Blocks.IRON_ORE);
        plot.set(beyond, Blocks.DIAMOND_ORE);
        plot.set(innerCorner, Blocks.GOLD_ORE);
        plot.set(beyondCorner, Blocks.EMERALD_ORE);
        List<ItemEntity> drops = List.of();
        try {
            drops = midasCast(t, p, center, 16);
            t.assertTrue(level.getBlockState(center).isAir() && level.getBlockState(inner).isAir()
                    && level.getBlockState(innerCorner).isAir(), "stone start did not keep the old 3x3x3 shell");
            t.assertTrue(level.getBlockState(beyond).is(Blocks.DIAMOND_ORE) && level.getBlockState(beyondCorner).is(Blocks.EMERALD_ORE),
                    "stone start chained beyond its old shell");
            t.assertTrue(count(drops, Items.IRON_INGOT) > 0 && count(drops, Items.GOLD_INGOT) > 0
                    && count(drops, Items.RAW_IRON) == 0 && count(drops, Items.RAW_GOLD) == 0, "old shell drops changed");
            t.assertTrue(count(drops, Items.DIAMOND) == 0 && count(drops, Items.EMERALD) == 0, "ore outside the old shell dropped");
        } finally {
            drops.forEach(Entity::discard);
            plot.restore();
            p.discard();
        }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_chain_misc")
    public static void midasRejectsMiscStorageStart(GameTestHelper t) {
        var hayUser = midasMiner(t);
        var boneUser = midasMiner(t);
        var level = t.getLevel();
        var center = hayUser.blockPosition().offset(0, 1, 3);
        var plot = new Plot(t);
        plot.set(center, Blocks.HAY_BLOCK);
        var ore = center.offset(0, 1, 0);
        plot.set(ore, Blocks.IRON_ORE);
        try {
            t.assertTrue(!SinEngine.cast(hayUser, 2), "Midas accepted a hay bale as a mining target");
            t.assertTrue(level.getBlockState(center).is(Blocks.HAY_BLOCK) && level.getBlockState(ore).is(Blocks.IRON_ORE),
                    "rejected hay bale cast changed blocks");
            plot.set(center, Blocks.BONE_BLOCK);
            t.assertTrue(!SinEngine.cast(boneUser, 2), "Midas accepted a bone block as a mining target");
            t.assertTrue(level.getBlockState(center).is(Blocks.BONE_BLOCK) && level.getBlockState(ore).is(Blocks.IRON_ORE),
                    "rejected bone block cast changed blocks");
        } finally {
            plot.restore();
            hayUser.discard();
            boneUser.discard();
        }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_chain_manual")
    public static void midasManualMiningLeavesRawBlocksAlone(GameTestHelper t) {
        var p = midasMiner(t);
        var level = t.getLevel();
        var base = p.blockPosition().offset(0, 1, 3);
        var plot = new Plot(t);
        p.getInventory().setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        var spots = List.of(base.offset(0, 0, 0), base.offset(2, 0, 0), base.offset(0, 0, 2), base.offset(2, 0, 2));
        Block[] blocks = {Blocks.RAW_IRON_BLOCK, Blocks.RAW_GOLD_BLOCK, Blocks.RAW_COPPER_BLOCK, Blocks.DIAMOND_BLOCK};
        Item[] expected = {Items.RAW_IRON_BLOCK, Items.RAW_GOLD_BLOCK, Items.RAW_COPPER_BLOCK, Items.DIAMOND_BLOCK};
        for (int i = 0; i < blocks.length; i++) plot.set(spots.get(i), blocks[i]);
        try {
            for (int i = 0; i < blocks.length; i++) {
                var item = expected[i];
                var drops = manualBreak(t, p, spots.get(i));
                try {
                    t.assertTrue(count(drops, item) == 1, "manual break changed " + item + " drops");
                    t.assertTrue(drops.stream().allMatch(d -> d.getItem().is(item)), "manual break converted or added drops");
                } finally {
                    drops.forEach(Entity::discard);
                }
            }
            t.assertTrue(karma(p) == 1100, "manual mining a raw or finished mineral block paid natural-ore karma");
        } finally {
            plot.restore();
            p.discard();
        }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_storm")
    public static void vortexAndCrown(GameTestHelper t) {
        var p = player(t, true);
        var loot = new ItemEntity(t.getLevel(), p.getX()+6, p.getY(), p.getZ(), new ItemStack(Items.DIAMOND));
        var held = new ItemEntity(t.getLevel(), p.getX()+14, p.getY(), p.getZ(), new ItemStack(Items.EMERALD));
        var privateLoot = new ItemEntity(t.getLevel(), p.getX()+5, p.getY(), p.getZ(), new ItemStack(Items.GOLD_INGOT));
        var display = new ItemEntity(t.getLevel(), p.getX()+4, p.getY(), p.getZ(), new ItemStack(Items.GOLD_BLOCK));
        try {
            privateLoot.setTarget(UUID.randomUUID());
            display.setNeverPickUp();
            t.getLevel().addFreshEntity(privateLoot);
            t.getLevel().addFreshEntity(display);
            t.getLevel().addFreshEntity(loot);
            t.getLevel().addFreshEntity(held);
            vault(p).setItem(0, new ItemStack(Items.DIAMOND_BLOCK, 2));
            allocate(p, 0, 5);
            heat(p, 100);
            t.assertTrue(rich(p) && Math.abs(p.getAttributeValue(Attributes.ATTACK_DAMAGE)-1-9.1*com.sincrown.sin.KarmaScaling.primary(karma(p)))<.001, "rush multiplier");
            t.assertTrue(SinEngine.cast(p, 3) && !SinEngine.cast(p, 3) && !rich(p) && of(p).shield == 6, "vent or cooldown");
            var s = of(p);
            t.assertTrue(s.vortex == now(p)+80, "storm duration");
            GreedEconomy.magnet(p, s, s.vortex);
            t.assertTrue(loot.isRemoved() && !held.isRemoved() && p.getInventory().countItem(Items.DIAMOND) >= 1, "storm range/pickup");
            t.assertTrue(SinEngine.cast(p, 4) && !SinEngine.cast(p, 4) && s.crown == now(p)+240
                    && Math.abs(p.getAttributeValue(Attributes.ATTACK_DAMAGE) - 1 - 11.55 * com.sincrown.sin.KarmaScaling.primary(karma(p))) < .001, "crown scaling");
            GreedEconomy.magnet(p, s, s.crown);
            t.assertTrue(held.isRemoved() && Math.abs(p.getAttributeValue(Attributes.ATTACK_DAMAGE) - 1 - 7 * com.sincrown.sin.KarmaScaling.primary(karma(p))) < .001 && s.crown == 0, "crown cleanup or pull");
            t.assertTrue(privateLoot.distanceToSqr(p) == 25 && display.distanceToSqr(p) == 16
                    && !privateLoot.isRemoved() && !display.isRemoved(), "pulled reserved loot or fake items");
        } finally { loot.discard(); held.discard(); privateLoot.discard(); display.discard(); p.discard(); }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_stash")
    public static void firstOpening(GameTestHelper t) {
        openChest(t, true);
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_stash_base")
    public static void awakeningChest(GameTestHelper t) {
        openChest(t, false);
        t.succeed();
    }

    private static void openChest(GameTestHelper t, boolean stash) {
        var level = t.getLevel();
        // FakePlayer.openMenu always returns empty. Only stub the network, so the real server
        // opening path must create the menu, roll the loot table and post PlayerContainerEvent.
        var p = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "SinReader"),
                ClientInformation.createDefault());
        var wire = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(wire);
        p.connection = new ServerGamePacketListenerImpl(level.getServer(), wire, p,
                CommonListenerCookie.createInitial(p.getGameProfile(), false)) {
            @Override public void send(Packet<?> packet) {}
        };
        p.setPos(t.absolutePos(new BlockPos(1,8,1)).getBottomCenter());
        var pos = p.blockPosition().south(2);
        try {
            SinEngine.select(p, GREED);
            GreedVaultMenu.open(p);
            t.assertTrue(p.containerMenu == p.inventoryMenu, "unawakened vault opened");
            SinEngine.karma(p, GREED, 1100, false);
            for (int i : stash ? new int[]{0, 1, 5, 6, 7} : new int[]{0}) t.assertTrue(SinEngine.unlock(p, GREED, TREE[i]), TREE[i]);
            GreedVaultMenu.open(p);
            t.assertTrue(p.containerMenu instanceof GreedVaultMenu, "server did not open the vault");
            p.closeContainer();
            level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
            var chest = (RandomizableContainer)level.getBlockEntity(pos);
            chest.setLootTable(BuiltInLootTables.SIMPLE_DUNGEON, 12L);
            var hit = new BlockHitResult(pos.getCenter(), Direction.NORTH, pos, false);
            int expected = 0;
            for (int i = 0; i < 2; i++) {
                p.gameMode.useItemOn(p, level, p.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
                if (i == 0) {
                    long value = 0;
                    for (int slot = 0; slot < chest.getContainerSize(); slot++) value += GreedVault.value(chest.getItem(slot));
                    int gift = vault(p).total(p);
                    t.assertTrue(stash == (gift > 0), "stash gift gate");
                    expected = 1100 + Math.clamp(10 + value / 25, 10, 30) + (stash ? 5 + (int)Math.round(Math.sqrt(gift)*1.35) : 0);
                }
                t.assertTrue(chest.getLootTable() == null && karma(p) == expected,
                        "stash should pay exactly once for a successful opening");
                p.closeContainer();
            }
        } finally { level.removeBlock(pos, false); p.discard(); channel.finishAndReleaseAll(); }
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_team")
    public static void dividends(GameTestHelper t) {
        var p = player(t, true);
        var level = t.getLevel();
        var ally = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "SinMiner"));
        var team = level.getScoreboard().addPlayerTeam("goldTeam");
        var ore = p.blockPosition().east(3);
        try {
            ally.setPos(p.position().add(2,0,0));
            level.addNewPlayer(p);
            level.addNewPlayer(ally);
            level.getScoreboard().addPlayerToTeam(ally.getScoreboardName(), team);
            level.getScoreboard().addPlayerToTeam(p.getScoreboardName(), team);
            GreedEconomy.updateAura(ally);
            t.assertTrue(ally.getAttributeValue(Attributes.BLOCK_BREAK_SPEED) > 1.14, "missing mining aura");
            ally.getInventory().setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
            level.setBlockAndUpdate(ore, Blocks.IRON_ORE.defaultBlockState());
            ally.gameMode.destroyBlock(ore);
            t.assertTrue(p.getInventory().countItem(Items.GOLD_NUGGET) == 1
                    && !level.getEntitiesOfClass(ItemEntity.class, ally.getBoundingBox().inflate(3),
                    item -> item.getItem().is(Items.RAW_IRON)).isEmpty(), "dividend replaced original drop");
            ally.setPos(p.position().add(20,0,0));
            GreedEconomy.updateAura(ally);
            t.assertTrue(ally.getAttributeValue(Attributes.BLOCK_BREAK_SPEED) == 1, "stale aura");
        } finally {
            level.removeBlock(ore, false);
            level.getScoreboard().removePlayerTeam(team);
            level.removePlayerImmediately(p, Entity.RemovalReason.DISCARDED);
            level.removePlayerImmediately(ally, Entity.RemovalReason.DISCARDED);
        }
        t.succeed();
    }
    @GameTest(template = "bastion/mobs/empty", batch = "greed")
    public static void alchemyAndPressure(GameTestHelper t) {
        var p = player(t, true);
        try {
            var menu = menu(p);
            var inv = p.getInventory();
            var favorite = new ItemStack(Items.WOODEN_AXE);
            favorite.setDamageValue(favorite.getMaxDamage()-1);
            favorite.enchant(p.registryAccess().holderOrThrow(Enchantments.UNBREAKING), 1);
            var named = new ItemStack(Items.BONE);
            named.set(DataComponents.CUSTOM_NAME, Component.literal("Keep"));
            inv.setItem(1, favorite);
            inv.setItem(2, named);
            inv.setItem(3, new ItemStack(Items.DIRT, 64));
            inv.setItem(4, new ItemStack(Items.DIRT, 8));
            inv.setItem(5, new ItemStack(Items.ROTTEN_FLESH, 64));
            inv.setItem(6, new ItemStack(Items.DIAMOND));
            t.assertTrue(menu.clickMenuButton(p, 11) && !menu.clickMenuButton(p, 11) && menu.clickMenuButton(p, 12)
                    && vault(p).auto && inv.countItem(Items.DIRT) == 64 && inv.countItem(Items.DIAMOND) == 1
                    && !favorite.isEmpty() && !named.isEmpty() && inv.countItem(COIN.get()) == 1 && inv.countItem(Items.GOLD_NUGGET) == 1,
                    "refining whitelist, reserve or toggle");
            t.assertTrue(karma(p) == 1100 + 24 + 9, "alchemy output and two wealth milestones");
            heat(p, 100);
            t.assertTrue(vault(p).rushUntil == now(p)+120, "rush deadline");
            vault(p).rushUntil = now(p);
            checkPressure(p);
            t.assertTrue(p.pressure == 3 && vault(p).fever == 0 && p.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
                    && of(p).shield == 0, "pressure damage, shield or debuff");
            wear(p, "sin_relic", new ItemStack(MONOCLE.get()));
            heat(p, 100);
            var reaper = new ItemStack(REAPER.get());
            t.assertTrue(vault(p).rushUntil == now(p)+160 && GreedCombat.reap(p, reaper) && !rich(p)
                    && reaper.get(ENERGY.get()) == 20 && !GreedCombat.reap(p, reaper), "monocle or arc discharge");
        } finally { p.discard(); }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed")
    public static void authority(GameTestHelper t) {
        var p = new Trader(t);
        var target = EntityType.RAVAGER.create(t.getLevel());
        try {
            SinEngine.select(p, ENVY);
            wear(p, "sin_mark", new ItemStack(MARK.get()));
            target.setPos(p.position().add(0,0,2));
            float hp = target.getHealth();
            GreedCombat.strike(p, target, 10);
            t.assertTrue(Math.abs(hp-target.getHealth()-11.2) < .01 && of(p).shield == 4 && of(p).edge > now(p)
                    && vault(p).authority == now(p)+360, "cross-path authority");
            target.invulnerableTime = 0;
            GreedCombat.strike(p, target, 10);
            t.assertTrue(of(p).shield == 4 && hp-target.getHealth() > 24, "authority cooldown or extra damage");
        } finally { p.discard(); target.discard(); }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed")
    public static void forge(GameTestHelper t) {
        var level = t.getLevel();
        for (String pattern : List.of("GGDACG S ", " g gAg DC")) {
            var input = CraftingInput.of(3,3,pattern.chars().mapToObj(c -> switch(c) {
                case 'G' -> new ItemStack(Items.GOLD_BLOCK);
                case 'g' -> new ItemStack(Items.GOLD_INGOT);
                case 'A' -> new ItemStack(Items.AMETHYST_SHARD);
                case 'C' -> new ItemStack(COIN.get());
                case 'S' -> new ItemStack(Items.IRON_SWORD);
                case 'D' -> new ItemStack(Items.DIAMOND);
                default -> ItemStack.EMPTY;
            }).toList());
            var result = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow().value()
                    .assemble(input, level.registryAccess());
            t.assertTrue(result.is(pattern.startsWith("G") ? REAPER.get() : MONOCLE.get()), "workbench result");
        }
        var weapon = new ItemStack(REAPER.get());
        weapon.set(ENERGY.get(), 5);
        var input = new SmithingRecipeInput(new ItemStack(CORE.get()), weapon, new ItemStack(COIN.get()));
        var result = level.getRecipeManager().getRecipeFor(RecipeType.SMITHING, input, level).orElseThrow().value()
                .assemble(input, level.registryAccess());
        t.assertTrue(result.is(REAPER.get()) && result.get(ENERGY.get()) == 100, "smithing did not recharge");
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty", batch="radar")
    public static void treasurePriorityAndCrossPath(GameTestHelper t) {
        var p = player(t, true);
        var level = p.serverLevel();
        var target = EntityType.RAVAGER.create(level);
        var here = p.blockPosition();
        var saved = new java.util.HashMap<BlockPos, net.minecraft.world.level.block.state.BlockState>();
        try {
            for (int i=1; i<=14; i++) {
                var pos = here.east(i);
                saved.put(pos, level.getBlockState(pos));
                level.setBlockAndUpdate(pos, (i==14 ? Blocks.CHEST : i==13 ? Blocks.DIAMOND_ORE : Blocks.COAL_ORE).defaultBlockState());
            }
            var chest = (RandomizableContainer)level.getBlockEntity(here.east(14));
            chest.setLootTable(BuiltInLootTables.SIMPLE_DUNGEON);
            var hits = GreedMining.probe(p);
            t.assertTrue(hits.size()==10 && hits.getFirst().pos().equals(here.east(14)) && hits.get(1).pos().equals(here.east(13))
                    && hits.get(2).pos().equals(here.east(1)) && chest.getLootTable()!=null, "radar priority or generated loot");
            chest.setLootTable(null);
            t.assertTrue(GreedMining.probe(p).getFirst().pos().equals(here.east(13)), "opened chest still highlighted");
            SinEngine.select(p, ENVY);
            SinEngine.karma(p, ENVY, 1100, false);
            SinEngine.update(p, d -> d.defeatEnvy().update(ENVY,d.paths().get(ENVY).grantMimicry(4)));
            var loot = new ItemEntity(level, p.getX()-3, p.getY(), p.getZ(), new ItemStack(Items.GOLD_INGOT));
            loot.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            level.addFreshEntity(loot);
            try {
                p.tickCount = 4;
                NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.tick.EntityTickEvent.Post(p));
                t.assertTrue(loot.getDeltaMovement().x > .3, "off-path magnet");
            } finally { loot.discard(); }
            target.setPos(p.position().add(0,0,4));
            level.addFreshEntity(target);
            p.tickCount = 3;
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.tick.EntityTickEvent.Post(p));
            t.assertTrue(!awake(p) && knows(p,"treasure_sense") && panel(p)!=null && panel(p).plan().isEmpty()
                    && panel(p).target()==target.getId() && panel(p).rating()==3, "cross-path appraisal on tick three");
        } finally {
            saved.forEach(level::setBlockAndUpdate);
            target.discard(); p.discard();
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty", batch="vault_affinity")
    public static void projectileAndMagic(GameTestHelper t) {
        var p = player(t, true);
        var mob = EntityType.RAVAGER.create(p.serverLevel());
        var arrow = EntityType.ARROW.create(p.serverLevel());
        try {
            vault(p).setItem(0, new ItemStack(Items.NETHERITE_BLOCK, 64));
            vault(p).allocation.set(0, 12);
            vault(p).allocation.set(1, 12);
            refresh(p);
            double points = 12 * com.sincrown.sin.KarmaScaling.primary(p, GREED);
            double affinity = 1 + points * .02;
            t.assertTrue(Math.abs(p.getMaxHealth() - (20 + points * 3)) < .001
                    && Math.abs(p.getAttributeValue(Attributes.ATTACK_DAMAGE) - (1 + points * 1.4)) < .001, "full funding");
            var magic = p.damageSources().indirectMagic(arrow, p);
            var shot = p.damageSources().arrow(arrow, p);
            mob.setPos(p.position().add(0,0,3));
            mob.hurt(shot, 10);
            mob.invulnerableTime=0;
            mob.hurt(magic, 10);
            float afterFirst = mob.getHealth();
            t.assertTrue(Math.abs(afterFirst - (100 - 20 * affinity)) < .001 && goldShield(p)==2, "arrow or spell affinity / proc cooldown");
            of(p).crown = now(p)+240;
            heat(p,100);
            shield(p,100);
            double crownPoints = 2 * points;
            double crownAffinity = 1 + crownPoints * .02;
            t.assertTrue(goldShield(p)==64 && p.getAttributeValue(Attributes.MAX_ABSORPTION)>=64
                    && Math.abs(p.getMaxHealth() - (20 + crownPoints * 3)) < .001
                    && Math.abs(p.getAttributeValue(Attributes.ATTACK_DAMAGE) - (1 + crownPoints * 1.4)) < .001, "peak stats");
            mob.invulnerableTime=0;
            mob.hurt(magic, 10);
            t.assertTrue(Math.abs(afterFirst - mob.getHealth() - (10 + 10) * crownAffinity) < .001, "crown pierce must proc once");
        } finally { mob.discard(); arrow.discard(); p.discard(); }
        t.succeed();
    }
}
