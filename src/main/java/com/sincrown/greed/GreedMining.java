package com.sincrown.greed;

import com.mojang.serialization.Codec;
import com.sincrown.data.SinData;
import com.sincrown.registry.ModSounds;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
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
                || state.is(com.sincrown.fissure.CinderFissure.CRYSTAL);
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
            tool.enchant(p.registryAccess().holderOrThrow(Enchantments.FORTUNE), 4);
            int count = 0;
            for (var cursor : BlockPos.betweenClosed(center.offset(-1,-1,-1), center.offset(1,1,1))) {
                var pos = cursor.immutable();
                if (!eligible(p, pos)) continue;
                var state = level.getBlockState(pos);
                if (stone(state) && p.getRandom().nextFloat() >= (rich(p) ? .7f : .28f) && !pos.equals(center)) continue;
                if (CommonHooks.fireBlockBreak(level, p.gameMode.getGameModeForPlayer(), p, pos, state).isCanceled()
                        || level.getBlockState(pos) != state) continue;
                var block = state.getBlock();
                block.playerWillDestroy(level, pos, state, p);
                if (!state.onDestroyedByPlayer(level, pos, p, true, level.getFluidState(pos))) continue;
                block.destroy(level, pos, state);
                if (stone(state)) {
                    var gold = p.getRandom().nextFloat() < (rich(p) ? .6f : .16f) ? Items.RAW_GOLD : Items.GOLD_NUGGET;
                    net.minecraft.world.level.block.Block.popResource(level, pos, new ItemStack(gold));
                } else block.playerDestroy(level, p, pos, state, null, tool);
                count++;
                level.sendParticles(GreedCombat.GOLD, pos.getX()+.5, pos.getY()+.5, pos.getZ()+.5, 6, .4, .4, .4, .02);
            }
            if (count > 0) reward(p, Math.min(count * 2, 24), 16);
            ModSounds.greed(p, ModSounds.MIDAS);
        };
    }

    private static void extra(BlockDropsEvent e, ItemStack stack) {
        var pos = e.getPos().getCenter();
        e.getDrops().add(new ItemEntity(e.getLevel(), pos.x, pos.y, pos.z, stack));
    }

    private static void mined(BlockDropsEvent e) {
        var state = e.getState();
        if (ore(state)) {
            var chunk = e.getLevel().getChunkAt(e.getPos());
            if (chunk.hasData(PLACED) && chunk.getData(PLACED).remove(e.getPos().asLong())) {
                chunk.setUnsaved(true);
                return;
            }
        }
        if (!(e.getBreaker() instanceof ServerPlayer p) || p.isCreative() || e.getDrops().isEmpty()) return;
        if (state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state)) {
            var loot = GreedEconomy.find(p);
            if (!loot.isEmpty()) extra(e, loot);
        }
        if (ore(state)) {
            GreedEconomy.dividends(p, false);
            var base = e.getDrops().getFirst().getItem();
            if (!knows(p, "greedy_excavation") || base.is(state.getBlock().asItem()) || base.getMaxStackSize() < 2
                    || of(p).nextOre > now(p) || p.getRandom().nextFloat() >= (rich(p) ? .8f : .32f)) return;
            of(p).nextOre = now(p) + 12;
            extra(e, base.copyWithCount(1 + p.getRandom().nextInt(2)));
            GreedEconomy.dividends(p, true);
            reward(p, 14, 10);
            ModSounds.greed(p, ModSounds.COIN);
        } else if ((stone(state) || state.is(Blocks.GRAVEL)) && knows(p, "greedy_excavation")
                && p.getRandom().nextFloat() < (rich(p) ? .2f : .045f)) {
            int roll = p.getRandom().nextInt(12);
            extra(e, new ItemStack(roll == 0 ? Items.EMERALD : roll < 7 ? Items.GOLD_NUGGET : Items.IRON_NUGGET));
            reward(p, 3, 4);
        }
    }

    // Stagger the sphere over several updates; never request a chunk load for a hint.
    static void probe(ServerPlayer p) {
        int radius = monocle(p) ? 20 : 12, side = radius * 2 + 1;
        var level = p.serverLevel();
        var s = of(p);
        var here = p.blockPosition();
        var pos = new BlockPos.MutableBlockPos();
        int hints = 0;
        for (int i = 0; i < side * side * 3; i++) {
            int index = s.probe++ % (side * side * side);
            int dx = index % side - radius, dy = index / side % side - radius, dz = index / (side * side) - radius;
            if (dx*dx + dy*dy + dz*dz > radius*radius) continue;
            pos.setWithOffset(here, dx, dy, dz);
            if (!level.isLoaded(pos)) continue;
            var state = level.getBlockState(pos);
            boolean chest = state.hasBlockEntity() && level.getBlockEntity(pos) instanceof RandomizableContainer c && c.getLootTable() != null;
            if (!chest && !ore(state)) continue;
            Vec3 hint = p.getEyePosition().add(pos.getCenter().subtract(p.getEyePosition()).normalize().scale(1.6));
            level.sendParticles(p, chest ? ParticleTypes.END_ROD : GreedCombat.GOLD, false, hint.x, hint.y, hint.z, 3, .03,.03,.03,.005);
            if (++hints == 3) break;
        }
    }
}
