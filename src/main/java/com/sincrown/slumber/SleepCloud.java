package com.sincrown.slumber;

import com.sincrown.registry.ModSounds;
import com.sincrown.sloth.SlothState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;

/** Crouch to stay on the cloud. Both landing and walking onto a pad work. */
public final class SleepCloud extends Block {
    private final boolean rising;
    SleepCloud(boolean rising) {
        super(Properties.of().strength(.35f).sound(SoundType.WOOL).noOcclusion().lightLevel(s -> rising ? 9 : 3)
                .isViewBlocking((s,l,p) -> false).isSuffocating((s,l,p) -> false));
        this.rising = rising;
    }

    @Override protected boolean skipRendering(BlockState state, BlockState other, Direction face) {
        return other.getBlock() instanceof SleepCloud || super.skipRendering(state, other, face);
    }

    @Override public void fallOn(Level level, BlockState state, BlockPos pos, Entity entity, float distance) {
        entity.resetFallDistance();
        if (entity instanceof ServerPlayer p) support(p);
    }

    @Override public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
        if (entity instanceof ServerPlayer p && p.onGround()) support(p);
    }

    // ServerPlayer movement packets do not always trigger stepOn (notably stationary jumps).
    static void register() {
        NeoForge.EVENT_BUS.addListener((LivingFallEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer p)
                event.setDistance(SlothState.landing(p, event.getDistance()));
        });
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Pre event) -> {
            if (!(event.getEntity() instanceof ServerPlayer p) || !p.onGround()) return;
            var pos = p.getOnPos();
            if (p.level().getBlockState(pos).getBlock() instanceof SleepCloud cloud) cloud.support(p);
        });
    }

    private void support(ServerPlayer p) {
        if (!p.isAlive() || p.isSpectator() || p.isPassenger() || p.getAbilities().flying) return;
        SlothState.cloud(p, rising ? 32 : 16);
        if (p.isSuppressingBounce() || p.getDeltaMovement().y > .05 || !SlothState.launch(p, rising)) return;
        var motion = p.getDeltaMovement();
        // Normal walking is packet-driven. Preserve a bounded, accepted horizontal step, not a teleport.
        var step = p.getKnownMovement();
        if (motion.horizontalDistanceSqr() < 1e-6 && step.horizontalDistanceSqr() <= .35 * .35) motion = step;
        p.setDeltaMovement(motion.x, rising ? 1.02 : .38, motion.z);
        p.hurtMarked = true;
        ModSounds.slumber(p, rising ? "lift" : "cloud");
    }
}
