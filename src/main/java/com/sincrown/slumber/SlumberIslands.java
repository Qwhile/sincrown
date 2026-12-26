package com.sincrown.slumber;

import com.mojang.serialization.MapCodec;
import com.sincrown.SinCrown;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import static com.sincrown.slumber.SlumberRealm.*;

/** Seeded, chunk-order-independent slabs. Only the surface pass needs neighbouring structure starts. */
public final class SlumberIslands extends ChunkGenerator {
    public static final MapCodec<SlumberIslands> CODEC = BiomeSource.CODEC.fieldOf("biome_source")
            .xmap(SlumberIslands::new, SlumberIslands::getBiomeSource);
    private static final ResourceLocation SALT = SinCrown.id("slumber_islands");
    private static final ResourceLocation TOWER = SinCrown.id("stopped_clocktower");
    private static final ResourceLocation TEMPLE = SinCrown.id("eternal_belfry");
    static final int SPACING = 32, CLOUD_Y = 59;

    public SlumberIslands(BiomeSource biomes) { super(biomes); }
    @Override protected MapCodec<SlumberIslands> codec() { return CODEC; }
    @Override public int getGenDepth() { return 192; }
    @Override public int getMinY() { return 0; }
    @Override public int getSeaLevel() { return 0; }
    @Override public int getSpawnHeight(LevelHeightAccessor level) { return 66; }
    @Override public void applyCarvers(WorldGenRegion region, long seed, RandomState random, BiomeManager biomes,
            StructureManager structures, ChunkAccess chunk, GenerationStep.Carving stage) {}
    @Override public void spawnOriginalMobs(WorldGenRegion region) {}
    @Override public void addDebugScreenInfo(List<String> lines, RandomState random, BlockPos pos) {}

    static BlockPos center(BlockPos pos) {
        return new BlockPos(Math.floorDiv(pos.getX(), SPACING) * SPACING + 16, 64,
                Math.floorDiv(pos.getZ(), SPACING) * SPACING + 16);
    }

    record Column(int bottom, int top, BlockState face, BlockState side) {
        BlockState at(int y) { return y == top ? face : side; }
    }

    private static Column rock(int top, int depth, boolean rim, boolean corner) {
        return new Column(top - depth + 1, top, (rim ? BRICKS.get() : STONE.get()).defaultBlockState(),
                (corner ? PILLAR.get() : STONE.get()).defaultBlockState());
    }

    private static Column cloud(boolean rising) {
        var state = (rising ? LIFT : CLOUD).get().defaultBlockState();
        return new Column(CLOUD_Y, CLOUD_Y, state, state);
    }

    record Slab(int cx, int cz, int rx, int rz, int top, int depth) {
        Column sample(int x, int z) {
            int dx = Math.abs(x - cx), dz = Math.abs(z - cz);
            if (dx <= rx && dz <= rz) return rock(top, depth, dx == rx || dz == rz, dx == rx && dz == rz);
            // Scalloped three-to-seven-wide drifts join every pair of neighbours on both axes.
            int across = Math.min(dx, dz), along = Math.max(dx, dz);
            int gap = dx > dz ? dx - rx : dz - rz;
            if (across <= (along % 6 < 3 ? 3 : 1)) return cloud(gap <= 3 && top > CLOUD_Y);
            if (gap >= 1 && gap <= 3 && across >= 5 && across <= 7) return cloud(gap == 1 || across == 6);
            return null;
        }
    }

    static Slab slab(RandomState random, int x, int z) {
        int i = Math.floorDiv(x, SPACING), j = Math.floorDiv(z, SPACING);
        var r = random.getOrCreateRandomFactory(SALT).at(i, 0, j);
        return new Slab(i * SPACING + 16, j * SPACING + 16, 7 + r.nextInt(6), 6 + r.nextInt(7),
                CLOUD_Y + r.nextInt(7), 5 + r.nextInt(10));
    }

    @Override public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random) {
        var c = slab(random, x, z).sample(x, z);
        return c == null || !type.isOpaque().test(c.face) ? level.getMinBuildHeight() : c.top + 1;
    }

    @Override public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState random) {
        var c = slab(random, x, z).sample(x, z);
        var states = new BlockState[level.getHeight()];
        Arrays.fill(states, Blocks.AIR.defaultBlockState());
        if (c != null) for (int y = c.bottom; y <= c.top; y++)
            if (!level.isOutsideBuildHeight(y)) states[y - level.getMinBuildHeight()] = c.at(y);
        return new NoiseColumn(level.getMinBuildHeight(), states);
    }

    private static void write(ChunkAccess chunk, BlockPos.MutableBlockPos pos, int x, int z, Column column) {
        var surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        var floor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        for (int y = column.bottom; y <= column.top; y++) {
            var block = column.at(y);
            chunk.setBlockState(pos.set(x, y, z), block, false);
            surface.update(x & 15, y, z & 15, block);
            floor.update(x & 15, y, z & 15, block);
        }
    }

    @Override public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState random,
            StructureManager structures, ChunkAccess chunk) {
        var pos = new BlockPos.MutableBlockPos();
        var origin = chunk.getPos();
        var island = slab(random, origin.getMinBlockX(), origin.getMinBlockZ());
        for (int x = origin.getMinBlockX(); x <= origin.getMaxBlockX(); x++) {
            for (int z = origin.getMinBlockZ(); z <= origin.getMaxBlockZ(); z++) {
                var c = island.sample(x, z);
                if (c != null) write(chunk, pos, x, z, c);
            }
        }
        return CompletableFuture.completedFuture(chunk);
    }

    /** A rotated jigsaw may point into any quadrant. Base the plinth on the actual piece, not its start chunk. */
    record Plinth(BoundingBox box, boolean temple) {
        Column sample(int x, int z) {
            int dx = Math.max(box.minX() - x, x - box.maxX()), dz = Math.max(box.minZ() - z, z - box.maxZ());
            int distance = Math.max(dx, dz), margin = temple ? 5 : 3;
            // The first stair occupies minY; the approach must be a full block below it.
            int y = box.minY() - 1;
            if (distance <= margin) {
                // A broad cap sits on staggered square shafts, with a deeper central keel.
                int a = Math.abs(x - box.getCenter().getX()), b = Math.abs(z - box.getCenter().getZ());
                int depth = temple ? a <= 9 && b <= 9 ? 43 : a <= 16 && b <= 16 ? 31 : 14 : 18;
                if (temple && a >= 13 && b >= 13 && a <= 21 && b <= 21) depth = (x < box.getCenter().getX()) == (z < box.getCenter().getZ()) ? 37 : 26;
                return rock(y, depth, distance == margin, dx == margin && dz == margin);
            }
            if (temple && distance <= margin + 6 && Math.min(dx, dz) >= -3) {
                int height = (x < box.minX()) == (z < box.minZ()) ? y + 2 : y - 2;
                return rock(height, 22, distance == margin + 6, dx == dz && distance == margin + 6);
            }
            if (distance <= margin + 3 || temple && distance <= margin + 9 && Math.min(dx, dz) >= -6)
                return cloud(true);
            return null;
        }
    }

    @Override public void buildSurface(WorldGenRegion region, StructureManager structures, RandomState random, ChunkAccess chunk) {
        if (!structures.shouldGenerateStructures()) return;
        var registry = structures.registryAccess().registryOrThrow(Registries.STRUCTURE);
        var cp = chunk.getPos();
        var sites = new ArrayList<Plinth>();
        // SURFACE guarantees STRUCTURE_STARTS out to 8 chunks. Templates plus outriggers fit in four.
        for (int i = cp.x - 4; i <= cp.x + 4; i++) for (int j = cp.z - 4; j <= cp.z + 4; j++) {
            for (var start : region.getChunk(i, j, ChunkStatus.STRUCTURE_STARTS).getAllStarts().values()) {
                if (!start.isValid()) continue;
                var id = registry.getKey(start.getStructure());
                if (TEMPLE.equals(id) || TOWER.equals(id)) sites.add(new Plinth(start.getPieces().getFirst().getBoundingBox(), TEMPLE.equals(id)));
            }
        }
        if (sites.isEmpty()) return;
        var pos = new BlockPos.MutableBlockPos();
        for (int x = cp.getMinBlockX(); x <= cp.getMaxBlockX(); x++) for (int z = cp.getMinBlockZ(); z <= cp.getMaxBlockZ(); z++) {
            for (var site : sites) {
                var c = site.sample(x, z);
                if (c == null) continue;
                for (int y = CLOUD_Y + 6; y >= CLOUD_Y - 13; y--) {
                    if (y < c.bottom || y > c.top) chunk.setBlockState(pos.set(x, y, z), Blocks.AIR.defaultBlockState(), false);
                }
                write(chunk, pos, x, z, c);
                break;
            }
        }
    }
}
