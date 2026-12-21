package com.sincrown.treasury;

import static com.sincrown.treasury.SunkenTreasury.*;
import com.sincrown.data.SinData;
import com.sincrown.rift.FramedPortal;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.attachment.AttachmentType;

public final class TreasuryPortal extends FramedPortal {
    private static final Supplier<AttachmentType<GlobalPos>> RETURN = SinData.TYPES.register("treasury_return", () ->
            AttachmentType.builder(() -> GlobalPos.of(Level.OVERWORLD, BlockPos.ZERO))
                    .serialize(GlobalPos.CODEC).copyOnDeath().build());

    static void register() {} // Initialize the return attachment before registration freezes.

    TreasuryPortal() { super(LEVEL, FRAME, BRICKS, KEY, RETURN, "treasury"); }

    public static boolean ignite(ServerPlayer p, BlockPos clicked, InteractionHand hand) {
        return PORTAL.get().light(p, clicked, hand);
    }
}
