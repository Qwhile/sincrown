package com.sincrown.sin;

import com.mojang.serialization.Codec;
import com.sincrown.SinCrown;
import com.sincrown.data.SinData;
import com.sincrown.network.SkillFeedbackS2CPayload;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.Guidance.Realm;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;
import java.util.function.Supplier;

public final class Wayfinding {
    private static final Supplier<AttachmentType<Long>> NEXT = SinData.TYPES.register("wayfinding_cooldown",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).copyOnDeath().build());

    static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock e) -> {
            if (e.getEntity() instanceof ServerPlayer p && pulse(p, e.getHand())) {
                e.setCanceled(true);
                e.setCancellationResult(InteractionResult.CONSUME);
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickItem e) -> {
            if (e.getEntity() instanceof ServerPlayer p && pulse(p, e.getHand())) {
                e.setCanceled(true);
                e.setCancellationResult(InteractionResult.CONSUME);
            }
        });
    }

    private static boolean pulse(ServerPlayer p, InteractionHand hand) {
        return pulse(p, hand, Realm.current(p));
    }

    static boolean pulse(ServerPlayer p, InteractionHand hand, Realm realm) {
        if (!p.server.isSameThread() || !p.isAlive() || p.isSpectator() || !p.isShiftKeyDown()) return false;
        if (realm == null) return false;
        var stack = p.getItemInHand(hand);
        boolean valid = stack.is(realm.key.get());
        for (var other : Realm.values()) if (stack.is(other.key.get()) && p.getData(SinData.PLAYER).cleared(other.path)) valid = true;
        if (!valid) return false;
        long now = p.server.overworld().getGameTime();
        if (p.getData(NEXT) > now) return true;
        p.setData(NEXT, now + 100);
        boolean ready = realm.count(p) >= 3 || realm.encounterNearby(p);
        String id = ready ? realm.sanctum : realm.tower;
        var target = locate(p.serverLevel(), p.position(), id, !ready);
        if (target.isEmpty()) {
            p.displayClientMessage(Component.translatable("way.sincrown.none"), true);
            return true;
        }
        var end = target.get().getCenter();
        var delta = end.subtract(p.position());
        int octant = Math.floorMod((int)Math.round(Math.atan2(delta.z, delta.x) * 4 / Math.PI), 8);
        p.displayClientMessage(Component.translatable("way.sincrown.found", Component.translatable("way.sincrown.dir" + octant),
                Math.round(delta.horizontalDistance()), Component.translatable("way.sincrown." + id)), true);
        PacketDistributor.sendToPlayer(p, new SkillFeedbackS2CPayload(p.getId(), -1, "navigate",
                SinPath.get(realm.path).accent(), 0, p.getEyePosition(), end, 0));
        if (realm == Realm.FIRMAMENT) ModSounds.firmament(p, "guide");
        else if (realm == Realm.GARDEN) ModSounds.garden(p, "guide");
        else {
            p.playNotifySound(ModSounds.WAYFIND.get(), SoundSource.PLAYERS, .75f, 1);
            p.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, .55f, 1.35f);
        }
        return true;
    }

    static long deadline(ServerPlayer p) { return p.getData(NEXT); }

    // All single-piece jigsaws use random-spread placement. Sort candidates first, then
    // validate their real starts (including biome/exclusion rules), never generate terrain.
    static Optional<BlockPos> locate(ServerLevel level, Vec3 origin, String id, boolean tower) {
        if (!level.structureManager().shouldGenerateStructures()) return Optional.empty();
        var key = ResourceKey.create(Registries.STRUCTURE, SinCrown.id(id));
        var entry = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolder(key);
        if (entry.isEmpty()) return Optional.empty();
        var state = level.getChunkSource().getGeneratorState();
        var from = new ChunkPos(BlockPos.containing(origin));
        var candidates = new HashSet<ChunkPos>();
        for (var placement : state.getPlacementsForStructure(entry.get())) {
            if (!(placement instanceof RandomSpreadStructurePlacement spread)) continue;
            for (int i = -3; i <= 3; i++) for (int j = -3; j <= 3; j++) {
                var pos = spread.getPotentialStructureChunk(state.getLevelSeed(), from.x + i * spread.spacing(), from.z + j * spread.spacing());
                if (distance(origin, pos.getMiddleBlockPosition(0)) < 640 && level.getWorldBorder().isWithinBounds(pos)
                        && spread.isStructureChunk(state, pos.x, pos.z)) candidates.add(pos);
            }
        }
        BlockPos nearest = null;
        double best = 640;
        for (var pos : candidates.stream().sorted(Comparator.comparingDouble(c -> distance(origin, c.getMiddleBlockPosition(0))))
                .limit(12).toList()) {
            // Largest template is 43 wide; rotation can offset its centre from the start chunk.
            if (distance(origin, pos.getMiddleBlockPosition(0)) > best + 48) break;
            var start = level.getChunk(pos.x, pos.z, ChunkStatus.STRUCTURE_STARTS).getStartForStructure(entry.get().value());
            if (start == null || !start.isValid()) continue;
            var box = start.getPieces().getFirst().getBoundingBox();
            var point = box.getCenter().atY(box.minY() + (tower ? 29 : 5));
            double distance = distance(origin, point);
            if (distance < best && level.getWorldBorder().isWithinBounds(point)) {
                if (tower && !unopened(level, point, id.equals(Realm.GARDEN.tower) || id.equals(Realm.FIRMAMENT.tower))) continue;
                nearest = point;
                best = distance;
            }
        }
        return Optional.ofNullable(nearest);
    }

    private static boolean unopened(ServerLevel level, BlockPos point, boolean inspectSaved) {
        if (level.isLoaded(point)) return level.getBlockEntity(point) instanceof RandomizableContainer chest
                && chest.getLootTable() != null;
        if (!inspectSaved) return true;
        // A previous pavilion may unload before the third pulse. Read its saved chest,
        // but never promote an unexplored target to terrain or feature generation.
        var pos = new ChunkPos(point);
        var chunk = level.getChunk(pos.x, pos.z, ChunkStatus.STRUCTURE_STARTS);
        if (!chunk.getPersistedStatus().isOrAfter(ChunkStatus.FULL)) return true;
        var tag = chunk.getBlockEntityNbtForSaving(point, level.registryAccess());
        return tag != null && tag.contains("LootTable");
    }

    private static double distance(Vec3 from, BlockPos to) {
        return Math.hypot(from.x - to.getX() - .5, from.z - to.getZ() - .5);
    }
}
