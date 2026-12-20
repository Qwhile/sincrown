package com.sincrown.altar;

import com.sincrown.registry.ModBlocks;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import org.joml.Vector3f;

public record AltarStructureValidator(List<BlockPos> missing, List<PedestalEntity> pedestals) {
    public static final int RADIUS = 2;

    public static AltarStructureValidator inspect(ServerLevel level, BlockPos center) {
        var missing = new ArrayList<BlockPos>();
        var pedestals = new ArrayList<PedestalEntity>();
        if (!level.isLoaded(center) || !level.getBlockState(center).is(ModBlocks.ALTAR.get())) missing.add(center);
        for (var direction : Direction.Plane.HORIZONTAL) {
            var pos = center.relative(direction, RADIUS);
            if (level.isLoaded(pos) && level.getBlockState(pos).is(ModBlocks.PEDESTAL.get())
                    && level.getBlockEntity(pos) instanceof PedestalEntity pedestal && !pedestal.isRemoved()) {
                pedestals.add(pedestal);
            } else missing.add(pos);
        }
        return new AltarStructureValidator(List.copyOf(missing), List.copyOf(pedestals));
    }

    public boolean complete() { return missing.isEmpty(); }

    public boolean offered() {
        return complete() && pedestals.stream().allMatch(p -> p.item().is(Items.AMETHYST_SHARD));
    }

    public void hint(ServerPlayer player) {
        player.displayClientMessage(Component.translatable("altar.sincrown.missing", missing.size()), true);
        var dust = new DustParticleOptions(new Vector3f(.21f, .95f, .74f), 1.1f);
        for (var pos : missing) {
            for (int corner = 0; corner < 4; corner++) {
                player.serverLevel().sendParticles(player, dust, false, pos.getX() + .12 + .76 * (corner & 1),
                        pos.getY() + .36, pos.getZ() + .12 + .76 * (corner >> 1), 12, .035, .22, .035, 0);
            }
        }
    }
}
