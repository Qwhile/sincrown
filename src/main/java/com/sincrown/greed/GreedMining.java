package com.sincrown.greed;

import com.mojang.serialization.Codec;
import com.sincrown.data.SinData;
import com.sincrown.network.RadarPayload;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.ProcFeed;
import com.sincrown.sin.SinEngine;
import com.sincrown.sin.SinType;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import static com.sincrown.greed.GreedState.*;

final class GreedMining {
    private static final int ORE_WAVE_COOLDOWN = 10;
    private static final int STONE_WAVE_COOLDOWN = 40;

    // Persist player-placed ore with the chunk. A relog, tool swap or different miner cannot reset it.
    private static final Supplier<AttachmentType<Set<Long>>> PLACED = SinData.TYPES.register("placed_ores", () ->
            AttachmentType.<Set<Long>>builder(() -> new HashSet<>())
                    .serialize(Codec.LONG.listOf().xmap(HashSet::new, List::copyOf)).build());

    static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (BlockEvent.EntityPlaceEvent e) -> {
            if (e.getLevel() instanceof ServerLevel level && ore(e.getPlacedBlock())) {
                var chunk = level.getChunkAt(e.getPos());
                chunk.getData(PLACED).add(e.getPos().asLong());
                chunk.setUnsaved(true);
            }
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, GreedMining::mined);
    }

    private static boolean ore(BlockState state) {
        return state.is(Tags.Blocks.ORES) || state.is(com.sincrown.rift.MirrorRift.CRYSTAL)
                || state.is(com.sincrown.treasury.SunkenTreasury.CRYSTAL)
                || state.is(com.sincrown.fissure.CinderFissure.CRYSTAL) || state.is(com.sincrown.banquet.RotBanquet.CRYSTAL);
    }

    private static boolean stone(BlockState state) { return state.is(Blocks.STONE) || state.is(Blocks.DEEPSLATE); }

    private static boolean eligible(ServerPlayer p, BlockPos pos) {
        var level = p.serverLevel();
        if (!level.isLoaded(pos) || !level.getWorldBorder().isWithinBounds(pos) || !level.mayInteract(p, pos)) return false;
        var state = level.getBlockState(pos);
        return !state.hasBlockEntity() && state.getDestroySpeed(level, pos) >= 0 && (stone(state) || ore(state));
    }

    /** One Midas cast: its tool, this cast's real drops and the gold-nugget pool for the whole sweep. */
    static final class Wave {
        final ItemStack tool = new ItemStack(Items.NETHERITE_PICKAXE);
        private int nuggets, freshNuggets;

        Wave(ServerPlayer p) {
            tool.enchant(p.registryAccess().holderOrThrow(Enchantments.FORTUNE), Math.max(1, Math.round(4 * active(p, "midas_touch"))));
        }

        void addNuggets(int count, boolean fresh) {
            nuggets += count;
            if (fresh) freshNuggets += count;
        }

        /** A real drop: raw materials become the server's smelting result; gold nuggets wait in this cast's pool. */
        ItemStack convert(ServerPlayer p, ItemStack stack, boolean fresh) {
            if (stack.isEmpty()) return stack;
            if (stack.is(Items.GOLD_NUGGET)) {
                addNuggets(stack.getCount(), fresh);
                return ItemStack.EMPTY;
            }
            ItemStack result;
            if (stack.is(Items.RAW_GOLD)) {
                result = new ItemStack(Items.GOLD_INGOT);
            } else if (stack.is(Tags.Items.RAW_MATERIALS)) {
                var level = p.serverLevel();
                var input = new SingleRecipeInput(stack.copyWithCount(1));
                var recipe = level.getRecipeManager().getRecipeFor(RecipeType.SMELTING, input, level);
                if (recipe.isEmpty()) return stack;
                result = recipe.get().value().assemble(input, level.registryAccess());
                if (result.isEmpty()) return stack;
            } else return stack;
            int count = stack.getCount() * result.getCount();
            if (result.is(Items.GOLD_NUGGET)) {
                addNuggets(count, fresh);
                return ItemStack.EMPTY;
            }
            if (result.is(Items.RAW_GOLD)) result = new ItemStack(Items.GOLD_INGOT);
            return result.copyWithCount(count);
        }

        void fold(ServerPlayer p, List<ItemEntity> drops) {
            var level = p.serverLevel();
            var added = new ArrayList<ItemEntity>();
            for (var it = drops.iterator(); it.hasNext(); ) {
                var item = it.next();
                var stack = item.getItem();
                var out = convert(p, stack, GreedCombat.isFresh(item));
                if (out == stack) continue;
                if (out.isEmpty()) {
                    it.remove();
                    continue;
                }
                int max = Math.max(1, out.getMaxStackSize());
                item.setItem(out.copyWithCount(Math.min(out.getCount(), max)));
                for (int left = out.getCount() - max; left > 0; left -= max) {
                    var split = new ItemEntity(level, item.getX(), item.getY(), item.getZ(), out.copyWithCount(Math.min(left, max)));
                    split.setDefaultPickUpDelay();
                    if (GreedCombat.isFresh(item)) GreedCombat.fresh(split);
                    added.add(split);
                }
            }
            drops.addAll(added);
        }

        void flush(ServerPlayer p, BlockPos center) {
            if (nuggets <= 0) return;
            var level = p.serverLevel();
            if (!level.getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS)) return;
            // One rounding offset for both parts: a mixed natural/placed pool keeps only the fresh share fresh.
            double offset = p.getRandom().nextFloat();
            int ingots = (int) Math.floor(nuggets / 9.0 + offset);
            int fresh = (int) Math.floor(freshNuggets / 9.0 + offset);
            var gold = new ItemStack(Items.GOLD_INGOT);
            spawn(level, center, gold, fresh, true);
            spawn(level, center, gold, ingots - fresh, false);
        }

        private static void spawn(ServerLevel level, BlockPos center, ItemStack gold, int count, boolean fresh) {
            int max = gold.getMaxStackSize();
            while (count > 0) {
                int n = Math.min(count, max);
                var item = new ItemEntity(level, center.getX() + .5, center.getY() + .5, center.getZ() + .5, gold.copyWithCount(n));
                item.setDefaultPickUpDelay();
                if (fresh) GreedCombat.fresh(item);
                level.addFreshEntity(item);
                count -= n;
            }
        }
    }

    static Runnable wave(ServerPlayer p) {
        if (!p.mayBuild() || !(p.pick(8, 1, false) instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK
                || !eligible(p, hit.getBlockPos())) return null;
        var center = hit.getBlockPos();
        return () -> {
            var level = p.serverLevel();
            var wave = new Wave(p);
            int count = 0;
            boolean minedOre = false;
            boolean minedStone = false;
            for (var cursor : BlockPos.betweenClosed(center.offset(-1,-1,-1), center.offset(1,1,1))) {
                var pos = cursor.immutable();
                if (!eligible(p, pos)) continue;
                var state = level.getBlockState(pos);
                if (stone(state) && p.getRandom().nextFloat() >= (rich(p) ? .7f : .28f * active(p, "midas_touch")) && !pos.equals(center)) continue;
                if (CommonHooks.fireBlockBreak(level, p.gameMode.getGameModeForPlayer(), p, pos, state).isCanceled()
                        || level.getBlockState(pos) != state) continue;
                var block = state.getBlock();
                block.playerWillDestroy(level, pos, state, p);
                if (!state.onDestroyedByPlayer(level, pos, p, true, level.getFluidState(pos))) continue;
                block.destroy(level, pos, state);
                if (stone(state)) {
                    minedStone = true;
                    if (!level.getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS)) continue;
                    var gold = p.getRandom().nextFloat() < (rich(p) ? .6f : .16f * active(p, "midas_touch")) ? Items.RAW_GOLD : Items.GOLD_NUGGET;
                    var out = wave.convert(p, new ItemStack(gold), true);
                    if (!out.isEmpty()) {
                        var item = new ItemEntity(level, pos.getX()+.5, pos.getY()+.5, pos.getZ()+.5, out);
                        item.setDefaultPickUpDelay();
                        GreedCombat.fresh(item);
                        level.addFreshEntity(item);
                    }
                } else {
                    minedOre = true;
                    var s = of(p);
                    var previous = s.wave;
                    s.wave = wave;
                    try { block.playerDestroy(level, p, pos, state, null, wave.tool); }
                    finally { s.wave = previous; }
                }
                count++;
                level.sendParticles(GreedCombat.GOLD, pos.getX()+.5, pos.getY()+.5, pos.getZ()+.5, 6, .4, .4, .4, .02);
            }
            wave.flush(p, center);
            if (count > 0) heat(p, 16);
            ModSounds.greed(p, ModSounds.MIDAS);
            if (minedOre || minedStone) {
                int ticks = minedOre ? ORE_WAVE_COOLDOWN : STONE_WAVE_COOLDOWN;
                SinEngine.update(p, d -> d.update(SinType.GREED,
                        d.paths().get(SinType.GREED).withCooldown("midas_touch", now(p) + ticks)));
            }
        };
    }

    private static void extra(BlockDropsEvent e, ItemStack stack) {
        var pos = e.getPos().getCenter();
        var item = new ItemEntity(e.getLevel(), pos.x, pos.y, pos.z, stack);
        GreedCombat.fresh(item);
        e.getDrops().add(item);
    }

    private static void mined(BlockDropsEvent e) {
        var state = e.getState();
        boolean natural = ore(state);
        ServerPlayer breaker = e.getBreaker() instanceof ServerPlayer p ? p : null;
        var wave = breaker == null ? null : of(breaker).wave;
        boolean midas = wave != null && wave.tool == e.getTool();
        if (natural) {
            var chunk = e.getLevel().getChunkAt(e.getPos());
            if (chunk.hasData(PLACED) && chunk.getData(PLACED).remove(e.getPos().asLong())) {
                chunk.setUnsaved(true);
                if (midas) wave.fold(breaker, e.getDrops());
                return;
            }
            e.getDrops().forEach(GreedCombat::fresh);
        }
        if (breaker == null || breaker.isCreative() || e.getDrops().isEmpty()) {
            if (midas) wave.fold(breaker, e.getDrops());
            return;
        }
        rewards(e, breaker, state, natural, midas ? wave : null);
        if (midas) wave.fold(breaker, e.getDrops());
    }

    private static void rewards(BlockDropsEvent e, ServerPlayer p, BlockState state, boolean natural, Wave wave) {
        if (state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state)) {
            var loot = GreedEconomy.find(p);
            if (!loot.isEmpty()) extra(e, loot);
        }
        if (natural) {
            // Midas pays on collection. Appraise a manual break before any bonus copies.
            if (awake(p) && wave == null) {
                long value = e.getDrops().stream().mapToLong(item -> GreedVault.value(item.getItem())).sum();
                SinEngine.karma(p, SinType.GREED, Math.clamp(2 + value / 6, 2, 8), true);
            }
            GreedEconomy.dividends(p, false);
            var base = e.getDrops().getFirst().getItem();
            if (!knows(p, "greedy_excavation") || base.is(state.getBlock().asItem()) || base.getMaxStackSize() < 2
                    || of(p).nextOre > now(p) || p.getRandom().nextFloat() >= (rich(p) ? .8f : .32f * passive(p, "greedy_excavation"))) return;
            of(p).nextOre = now(p) + 12;
            int count = cross(p) ? 1 : 1 + p.getRandom().nextInt(2);
            extra(e, base.copyWithCount(count));
            ProcFeed.emit(p, "mine", count);
            GreedEconomy.dividends(p, true);
            heat(p, 10);
            ModSounds.greed(p, ModSounds.COIN);
        } else if ((stone(state) || state.is(Blocks.GRAVEL)) && knows(p, "greedy_excavation")
                && p.getRandom().nextFloat() < (rich(p) ? .2f : .045f * passive(p, "greedy_excavation"))) {
            ProcFeed.emit(p, "mine", 1);
            int roll = p.getRandom().nextInt(12);
            extra(e, new ItemStack(roll == 0 ? Items.EMERALD : roll < 7 ? Items.GOLD_NUGGET : Items.IRON_NUGGET));
            heat(p, 4);
        }
    }

    private static final TagKey<Block> RARE = TagKey.create(Registries.BLOCK, com.sincrown.SinCrown.id("greed/high_value_ores"));

    static List<RadarPayload.Hit> probe(ServerPlayer p) {
        var level = p.serverLevel();
        var here = p.blockPosition();
        var hits = new java.util.ArrayList<RadarPayload.Hit>();
        for (var pos : BlockPos.betweenClosed(here.offset(-14,-14,-14), here.offset(14,14,14))) {
            if (pos.distSqr(here) > 196 || !level.isLoaded(pos) || !level.getWorldBorder().isWithinBounds(pos)) continue;
            var state = level.getBlockState(pos);
            if (state.isAir()) continue;
            RadarPayload.Kind kind;
            if (state.hasBlockEntity() && level.getBlockEntity(pos) instanceof RandomizableContainer chest
                    && chest.getLootTable() != null) kind = RadarPayload.Kind.CHEST;
            else if (state.is(Blocks.ANCIENT_DEBRIS) || state.is(BlockTags.DIAMOND_ORES) || state.is(BlockTags.EMERALD_ORES)
                    || state.is(BlockTags.GOLD_ORES) || state.is(RARE)) kind = RadarPayload.Kind.RARE;
            else if (ore(state)) kind = RadarPayload.Kind.ORE;
            else continue;
            hits.add(new RadarPayload.Hit(pos.immutable(), kind));
        }
        hits.sort(java.util.Comparator.comparing(RadarPayload.Hit::kind).thenComparingDouble(h -> h.pos().distSqr(here)));
        var result = List.copyOf(hits.subList(0, Math.min(10, hits.size())));
        PacketDistributor.sendToPlayer(p, new RadarPayload(result));
        return result;
    }
}
