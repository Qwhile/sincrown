package com.sincrown.slumber;

import com.sincrown.data.SinData;
import com.sincrown.rift.FramedPortal;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.attachment.AttachmentType;
import static com.sincrown.slumber.SlumberRealm.*;

public final class SlumberPortal extends FramedPortal {
    static final Supplier<AttachmentType<GlobalPos>> RETURN = SinData.TYPES.register("slumber_return", () ->
            AttachmentType.builder(() -> GlobalPos.of(Level.OVERWORLD, BlockPos.ZERO))
                    .serialize(GlobalPos.CODEC).copyOnDeath().build());

    static void register() {}
    SlumberPortal() { super(LEVEL, FRAME, BRICKS, KEY, RETURN, "slumber"); }

    public static boolean ignite(ServerPlayer p, BlockPos clicked, InteractionHand hand) {
        return PORTAL.get().light(p, clicked, hand);
    }

    @Override protected BlockPos arrival(ServerLevel level, BlockPos source) {
        // The slab centre is always on the traversable grid, even for negative coordinates.
        return SlumberIslands.center(source);
    }

    @Override protected int gateFloor() { return 61; }
    @Override protected int[] gateOffsets() { return new int[]{0, 32, -32, 64, -64}; }

    @Override protected boolean suitableGate(ServerLevel level, BlockPos base) {
        if (base.getY() > 70) return false;
        var below = level.getBlockState(base.below(2));
        return below.is(STONE) || below.is(BRICKS) || below.is(CLOUD) || below.is(LIFT);
    }
}
