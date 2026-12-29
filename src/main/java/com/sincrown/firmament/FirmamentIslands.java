package com.sincrown.firmament;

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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import static com.sincrown.firmament.FirmamentRealm.*;

/** Suspended marble islands with continuous cardinal crossings. */
public final class FirmamentIslands extends ChunkGenerator {
    public static final MapCodec<FirmamentIslands> CODEC = BiomeSource.CODEC.fieldOf("biome_source")
            .xmap(FirmamentIslands::new, FirmamentIslands::getBiomeSource);
    private static final ResourceLocation SALT = SinCrown.id("firmament_islands");
    static final int FLOOR = 111, SPACING = 48;

    public FirmamentIslands(BiomeSource biomes) { super(biomes); }
    @Override protected MapCodec<FirmamentIslands> codec() { return CODEC; }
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

    // A three-wide continuous deck crosses each island. Chain links form its two rails.
    private static int offset(int x) { return Math.abs(Math.floorMod(x + SPACING / 2, SPACING) - SPACING / 2); }
    static int depth(int x, int z) {
        int u = offset(x), v = offset(z);
        double radius = 15 + 1.7 * Math.sin(.31*x + .24*z) + 1.2 * Math.cos(.45*z - .18*x);
        return Math.max(Math.min(u,v) <= 1 ? 1 : 0, (int)Math.ceil((radius - Math.hypot(u,v))*1.35));
    }
    private static BlockState material(int x, int z, int y) {
        return (y == FLOOR && (offset(x)==1 || offset(z)==1 || Math.floorMod(x*17+z*29,31)==0)
                ? BRICKS.get() : STONE.get()).defaultBlockState();
    }
    @Override public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random) {
        return depth(x,z)>0 ? FLOOR+1 : level.getMinBuildHeight();
    }
    @Override public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState random) {
        var states = new BlockState[level.getHeight()];
        Arrays.fill(states, Blocks.AIR.defaultBlockState());
        for (int y=FLOOR-depth(x,z)+1; y<=FLOOR; y++) if (!level.isOutsideBuildHeight(y))
            states[y-level.getMinBuildHeight()] = material(x,z,y);
        return new NoiseColumn(level.getMinBuildHeight(), states);
    }
    @Override public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState random,
            StructureManager structures, ChunkAccess chunk) {
        var p = new BlockPos.MutableBlockPos();
        var cp = chunk.getPos();
        var surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        var floor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        for (int x=cp.getMinBlockX(); x<=cp.getMaxBlockX(); x++) for (int z=cp.getMinBlockZ(); z<=cp.getMaxBlockZ(); z++) {
            int d = depth(x,z);
            for (int y=FLOOR-d+1; y<=FLOOR; y++) chunk.setBlockState(p.set(x,y,z),material(x,z,y),false);
            if (d>0) {
                surface.update(x&15,FLOOR,z&15,material(x,z,FLOOR));
                floor.update(x&15,FLOOR,z&15,material(x,z,FLOOR));
            }
        }
        return CompletableFuture.completedFuture(chunk);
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
        var p = new BlockPos.MutableBlockPos();
        for (int x=cp.getMinBlockX(); x<=cp.getMaxBlockX(); x++) {
            columns: for (int z=cp.getMinBlockZ(); z<=cp.getMaxBlockZ(); z++) {
                // Pad the entire rotated footprint, including four approach aprons.
                for (var box : sites) if (box.intersects(x,z,x,z)) {
                    for (int y=FLOOR-3; y<=FLOOR; y++) chunk.setBlockState(p.set(x,y,z),material(x,z,y),false);
                    continue columns;
                }
                int u=offset(x), v=offset(z);
                if (Math.min(u,v)==2 && Math.max(u,v)>=14) {
                    chunk.setBlockState(p.set(x,FLOOR,z),BRICKS.get().defaultBlockState(),false);
                    var rail = Math.max(u,v)%5==4 ? PILLAR.get().defaultBlockState() : Blocks.CHAIN.defaultBlockState()
                            .setValue(BlockStateProperties.AXIS, u==2 ? net.minecraft.core.Direction.Axis.Z : net.minecraft.core.Direction.Axis.X);
                    chunk.setBlockState(p.setY(FLOOR+1),rail,false);
                } else if (u==7 && v==7) {
                    int h = 3 + random.getOrCreateRandomFactory(SALT).at(x,0,z).nextInt(9);
                    for (int i=1; i<=h; i++) chunk.setBlockState(p.set(x,FLOOR+i,z),
                            i==h ? BRICKS.get().defaultBlockState() : PILLAR.get().defaultBlockState(),false);
                }
            }
        }
    }
}
