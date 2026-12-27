package com.sincrown.garden;

import com.mojang.serialization.MapCodec;
import com.sincrown.SinCrown;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import static com.sincrown.garden.GardenRealm.*;

/** Intersecting marble avenues and raised parterres. All coordinates are world-relative,
 * including the clipped corners of beds spanning several chunks. */
public final class GardenTerraces extends ChunkGenerator {
    public static final MapCodec<GardenTerraces> CODEC = BiomeSource.CODEC.fieldOf("biome_source")
            .xmap(GardenTerraces::new, GardenTerraces::getBiomeSource);
    private static final ResourceLocation SALT = SinCrown.id("garden_terraces");
    static final int FLOOR = 63, SPACING = 48;

    public GardenTerraces(BiomeSource biomes) { super(biomes); }
    @Override protected MapCodec<GardenTerraces> codec() { return CODEC; }
    @Override public int getGenDepth() { return 192; }
    @Override public int getMinY() { return 0; }
    @Override public int getSeaLevel() { return 0; }
    @Override public int getSpawnHeight(LevelHeightAccessor level) { return FLOOR + 1; }
    @Override public void applyCarvers(WorldGenRegion region, long seed, RandomState random, BiomeManager biomes,
            StructureManager structures, ChunkAccess chunk, GenerationStep.Carving stage) {}
    @Override public void spawnOriginalMobs(WorldGenRegion region) {}
    @Override public void addDebugScreenInfo(List<String> lines, RandomState random, BlockPos pos) {}

    static BlockPos crossing(BlockPos source) {
        return new BlockPos(Math.floorDiv(source.getX() + SPACING / 2, SPACING) * SPACING, FLOOR + 1,
                Math.floorDiv(source.getZ() + SPACING / 2, SPACING) * SPACING);
    }

    @Override public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random) {
        return FLOOR + 1;
    }

    @Override public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState random) {
        var states = new BlockState[level.getHeight()];
        Arrays.fill(states, Blocks.AIR.defaultBlockState());
        for (int y = getMinY(); y <= FLOOR; y++) if (!level.isOutsideBuildHeight(y))
            states[y - level.getMinBuildHeight()] = y == 0 ? Blocks.BEDROCK.defaultBlockState() : STONE.get().defaultBlockState();
        return new NoiseColumn(level.getMinBuildHeight(), states);
    }

    @Override public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState random,
            StructureManager structures, ChunkAccess chunk) {
        var pos = new BlockPos.MutableBlockPos();
        var cp = chunk.getPos();
        var surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        var floor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        var stone = STONE.get().defaultBlockState();
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            pos.set(cp.getMinBlockX() + x, 0, cp.getMinBlockZ() + z);
            chunk.setBlockState(pos, Blocks.BEDROCK.defaultBlockState(), false);
            for (int y = 1; y <= FLOOR; y++) chunk.setBlockState(pos.setY(y), stone, false);
            surface.update(x, FLOOR, z, stone);
            floor.update(x, FLOOR, z, stone);
        }
        return CompletableFuture.completedFuture(chunk);
    }

    enum Tile { MARBLE, INLAY, LAMP, HEDGE, ROSE, PETALS, BORDER, POOL, LILY, OBELISK }

    record Plot(int radius, int height, boolean pool, int twist) {
        Tile tile(int x, int z) {
            int dx = Math.abs(Math.floorMod(x, SPACING) - SPACING / 2);
            int dz = Math.abs(Math.floorMod(z, SPACING) - SPACING / 2);
            int a = Math.max(dx, dz), b = Math.min(dx, dz);
            int octagon = a + (b + 1) / 2;
            // A seven-wide avenue remains clear even under the lanterns.
            if (a >= 21) return a == 21 || (a == 24 && b % 8 == 0) ? Tile.INLAY : Tile.MARBLE;
            if (a == 20 && (b == 16 || b == 6)) return Tile.LAMP;
            if (a == 20 && b >= 3 && b <= 16) return Tile.HEDGE;
            if (octagon == 26 || octagon == 19 || b == 2 && a > radius) return Tile.INLAY;
            if (a == 0) return Tile.OBELISK;
            if (octagon == radius) return Tile.BORDER;
            int pattern = Math.floorMod(3 * x + 7 * z + dx * dz + twist, 19);
            if (octagon < radius) {
                if (pool && a > 1) return pattern == 0 ? Tile.LILY : Tile.POOL;
                if (a <= 1) return Tile.BORDER;
                return b == 1 || dx == dz ? Tile.ROSE : Tile.PETALS;
            }
            if (b < 3 || octagon < radius + 3 || octagon > 25 || octagon == 20) return Tile.MARBLE;
            if (a - b <= 1) return Tile.MARBLE;
            if (a - b == 2) return Tile.INLAY;
            if (octagon == 18 && b == 4) return Tile.LAMP;
            if (octagon == 17 || octagon == 21) return Tile.HEDGE;
            return octagon == radius + 4 || pattern < 3 ? Tile.ROSE : Tile.PETALS;
        }
    }

    static Plot plot(RandomState random, int x, int z) {
        var r = random.getOrCreateRandomFactory(SALT).at(Math.floorDiv(x, SPACING), 0, Math.floorDiv(z, SPACING));
        return new Plot(6 + r.nextInt(4), 4 + r.nextInt(5), r.nextBoolean(), r.nextInt(19));
    }

    private static void decorate(ChunkAccess chunk, BlockPos.MutableBlockPos p, Tile tile, Plot plot) {
        switch (tile) {
            case MARBLE -> {}
            case INLAY -> chunk.setBlockState(p, BRICKS.get().defaultBlockState(), false);
            case BORDER -> chunk.setBlockState(p.setY(FLOOR + 1), BRICKS.get().defaultBlockState(), false);
            case POOL, LILY -> {
                chunk.setBlockState(p, Blocks.WATER.defaultBlockState(), false);
                if (tile == Tile.LILY) chunk.setBlockState(p.setY(FLOOR + 1), Blocks.LILY_PAD.defaultBlockState(), false);
            }
            case LAMP, OBELISK -> {
                int height = tile == Tile.OBELISK ? plot.height : 3;
                chunk.setBlockState(p.setY(FLOOR + 1), BRICKS.get().defaultBlockState(), false);
                for (int y = 2; y <= height; y++) chunk.setBlockState(p.setY(FLOOR + y), PILLAR.get().defaultBlockState(), false);
                chunk.setBlockState(p.setY(FLOOR + height + 1), CRYSTAL.get().defaultBlockState(), false);
            }
            case HEDGE -> {
                chunk.setBlockState(p.setY(FLOOR + 1), BRICKS.get().defaultBlockState(), false);
                chunk.setBlockState(p.setY(FLOOR + 2), Blocks.AZALEA_LEAVES.defaultBlockState()
                        .setValue(LeavesBlock.PERSISTENT, true), false);
            }
            case ROSE, PETALS -> {
                chunk.setBlockState(p.setY(FLOOR + 1), Blocks.MOSS_BLOCK.defaultBlockState(), false);
                if (tile == Tile.ROSE) {
                    var rose = Blocks.ROSE_BUSH.defaultBlockState();
                    chunk.setBlockState(p.setY(FLOOR + 2), rose, false);
                    chunk.setBlockState(p.setY(FLOOR + 3), rose.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER), false);
                } else chunk.setBlockState(p.setY(FLOOR + 2), Blocks.PINK_PETALS.defaultBlockState()
                        .setValue(BlockStateProperties.FLOWER_AMOUNT, 3), false);
            }
        }
    }

    @Override public void buildSurface(WorldGenRegion region, StructureManager structures, RandomState random, ChunkAccess chunk) {
        var cp = chunk.getPos();
        var sites = new ArrayList<BoundingBox>();
        // A rotated 43-wide single piece plus its four-block approach fits within three chunks.
        if (structures.shouldGenerateStructures()) {
            for (int i = cp.x - 3; i <= cp.x + 3; i++) for (int j = cp.z - 3; j <= cp.z + 3; j++) {
                for (var start : region.getChunk(i, j, ChunkStatus.STRUCTURE_STARTS).getAllStarts().values()) {
                    if (!start.isValid()) continue;
                    var site = start.getBoundingBox().inflatedBy(4);
                    if (site.intersects(cp.getMinBlockX(), cp.getMinBlockZ(), cp.getMaxBlockX(), cp.getMaxBlockZ())) sites.add(site);
                }
            }
        }
        // SPACING is a multiple of 16: each chunk belongs to exactly one seeded plot.
        var plot = plot(random, cp.getMinBlockX(), cp.getMinBlockZ());
        var p = new BlockPos.MutableBlockPos();
        for (int x = cp.getMinBlockX(); x <= cp.getMaxBlockX(); x++) {
            columns: for (int z = cp.getMinBlockZ(); z <= cp.getMaxBlockZ(); z++) {
                for (var box : sites) if (box.intersects(x, z, x, z)) continue columns;
                decorate(chunk, p.set(x, FLOOR, z), plot.tile(x, z), plot);
            }
        }
    }
}
