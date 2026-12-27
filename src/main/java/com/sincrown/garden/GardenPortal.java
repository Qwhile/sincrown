package com.sincrown.garden;

import com.sincrown.data.SinData;
import com.sincrown.registry.ModSounds;
import com.sincrown.rift.FramedPortal;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.attachment.AttachmentType;
import static com.sincrown.garden.GardenRealm.*;

public final class GardenPortal extends FramedPortal {
    static final Supplier<AttachmentType<GlobalPos>> RETURN = SinData.TYPES.register("garden_return", () ->
            AttachmentType.builder(() -> GlobalPos.of(Level.OVERWORLD, BlockPos.ZERO))
                    .serialize(GlobalPos.CODEC).copyOnDeath().build());

    static void register() {}
    GardenPortal() { super(LEVEL, FRAME, BRICKS, KEY, RETURN, "garden"); }

    public static boolean ignite(ServerPlayer p, BlockPos clicked, InteractionHand hand) {
        return PORTAL.get().light(p, clicked, hand);
    }

    @Override protected void playPortalSound(ServerLevel level, BlockPos pos, boolean travel) {
        ModSounds.garden(level, pos, travel ? "travel" : "open");
    }

    @Override protected BlockPos arrival(ServerLevel level, BlockPos source) {
        return GardenTerraces.crossing(source);
    }

    @Override protected int gateFloor() { return GardenTerraces.FLOOR + 2; }

    @Override protected int[] gateOffsets() {
        int step = GardenTerraces.SPACING;
        return new int[]{0, 8, -8, 16, -16, step, -step, 2 * step, -2 * step};
    }

    @Override protected boolean suitableGate(ServerLevel level, BlockPos base) {
        if (base.getY() != gateFloor()) return false;
        var floor = level.getBlockState(base.below(2));
        if (!floor.is(STONE) && !floor.is(BRICKS)) return false;
        // Open stages and stair landings can pass an ordinary air check. Never build inside them.
        int x = base.getX(), z = base.getZ();
        for (int i : new int[]{x - 2, x + 3}) for (int j : new int[]{z - 2, z + 2}) {
            var chunk = new ChunkPos(new BlockPos(i, base.getY(), j));
            for (var start : level.structureManager().startsForStructure(chunk, s -> true))
                if (start.getBoundingBox().intersects(x - 2, z - 2, x + 3, z + 2)) return false;
        }
        return true;
    }
}
