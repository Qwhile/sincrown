package com.sincrown.greed;

import com.sincrown.sin.ProcFeed;
import com.mojang.serialization.Codec;
import com.sincrown.data.SinData;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.SinEngine;
import com.sincrown.sin.SinType;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import com.sincrown.network.RadarPayload;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import static com.sincrown.greed.GreedState.*;

final class GreedMining {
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

    static Runnable wave(ServerPlayer p) {
        if (!p.mayBuild() || !(p.pick(8, 1, false) instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK
                || !eligible(p, hit.getBlockPos())) return null;
        var center = hit.getBlockPos();
        return () -> {
            var level = p.serverLevel();
            var tool = new ItemStack(Items.NETHERITE_PICKAXE);
            tool.enchant(p.registryAccess().holderOrThrow(Enchantments.FORTUNE), Math.max(1, Math.round(4 * active(p, "midas_touch"))));
            int count = 0;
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
                    if (!level.getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS)) continue;
                    var gold = p.getRandom().nextFloat() < (rich(p) ? .6f : .16f * active(p, "midas_touch")) ? Items.RAW_GOLD : Items.GOLD_NUGGET;
                    var item = new ItemEntity(level, pos.getX()+.5, pos.getY()+.5, pos.getZ()+.5, new ItemStack(gold));
                    item.setDefaultPickUpDelay();
                    GreedCombat.fresh(item);
                    level.addFreshEntity(item);
                } else {
                    var s = of(p);
                    s.waveTool = tool;
                    try { block.playerDestroy(level, p, pos, state, null, tool); }
                    finally { s.waveTool = null; }
                }
                count++;
                level.sendParticles(GreedCombat.GOLD, pos.getX()+.5, pos.getY()+.5, pos.getZ()+.5, 6, .4, .4, .4, .02);
            }
            if (count > 0) heat(p, 16);
            ModSounds.greed(p, ModSounds.MIDAS);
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
        if (natural) {
            var chunk = e.getLevel().getChunkAt(e.getPos());
            if (chunk.hasData(PLACED) && chunk.getData(PLACED).remove(e.getPos().asLong())) {
                chunk.setUnsaved(true);
                return;
            }
            e.getDrops().forEach(GreedCombat::fresh);
        }
        if (!(e.getBreaker() instanceof ServerPlayer p) || p.isCreative() || e.getDrops().isEmpty()) return;
        if (state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state)) {
            var loot = GreedEconomy.find(p);
            if (!loot.isEmpty()) extra(e, loot);
        }
        if (natural) {
            // Midas pays on collection. Appraise a manual break before any bonus copies.
            if (awake(p) && of(p).waveTool != e.getTool()) {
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
