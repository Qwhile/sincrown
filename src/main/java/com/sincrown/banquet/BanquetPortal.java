package com.sincrown.banquet;

import static com.sincrown.banquet.RotBanquet.*;
import com.sincrown.data.SinData;
import com.sincrown.rift.FramedPortal;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.attachment.AttachmentType;

public final class BanquetPortal extends FramedPortal {
    static final Supplier<AttachmentType<GlobalPos>> RETURN = SinData.TYPES.register("banquet_return", () ->
            AttachmentType.builder(() -> GlobalPos.of(Level.OVERWORLD, BlockPos.ZERO))
                    .serialize(GlobalPos.CODEC).copyOnDeath().build());

    static void register() {} // Initialize the return attachment before registration freezes.

    BanquetPortal() { super(LEVEL, FRAME, BRICKS, KEY, RETURN, "banquet"); }

    @Override public void animateTick(net.minecraft.world.level.block.state.BlockState state, Level level,
            BlockPos pos, net.minecraft.util.RandomSource random) {
        level.addParticle(net.minecraft.core.particles.ParticleTypes.FALLING_HONEY,
                pos.getX()+random.nextDouble(),pos.getY()+.95,pos.getZ()+random.nextDouble(),0,-.08,0);
    }

    public static boolean ignite(ServerPlayer p, BlockPos clicked, InteractionHand hand) {
        return PORTAL.get().light(p, clicked, hand);
    }
}
