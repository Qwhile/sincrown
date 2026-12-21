package com.sincrown.altar;

import com.sincrown.data.SinData;
import com.sincrown.network.OpenAltarS2CPayload;
import com.sincrown.registry.ModSounds;
import com.sincrown.registry.Milestones;
import com.sincrown.sin.SinEngine;
import com.sincrown.sin.SinPath;
import com.sincrown.sin.SinType;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public final class AltarRitual {
    private record Visit(GlobalPos altar, long expires) {}
    // Transient, single-use and owned by the server. Never trust client-supplied coordinates.
    private static final Supplier<AttachmentType<Optional<Visit>>> VISIT = SinData.TYPES.register("altar_visit",
            () -> AttachmentType.<Optional<Visit>>builder(Optional::empty).build());

    public static void registerVisit() {
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) cancel(player);
        });
    }

    private static void cancel(ServerPlayer player) { player.removeData(VISIT); }

    private static boolean canUse(ServerPlayer player, BlockPos pos) {
        return player.server.isSameThread() && player.isAlive() && !player.isSpectator() && !player.isRemoved()
                && player.canInteractWithBlock(pos, .5) && player.serverLevel().mayInteract(player, pos);
    }

    public static boolean open(ServerPlayer player, BlockPos pos) {
        cancel(player);
        if (!canUse(player, pos)) return false;
        var level = player.serverLevel();
        var altar = AltarStructureValidator.inspect(level, pos);
        if (!altar.complete()) {
            altar.hint(player);
            return false;
        }
        com.sincrown.sin.Guidance.altar(player);
        player.setData(VISIT, Optional.of(new Visit(GlobalPos.of(level.dimension(), pos.immutable()),
                level.getGameTime() + 2400)));
        PacketDistributor.sendToPlayer(player, new OpenAltarS2CPayload(altar.offered()));
        return true;
    }

    public static boolean choose(ServerPlayer player, SinType sin) {
        var visit = player.getData(VISIT).orElse(null);
        cancel(player);
        var level = player.serverLevel();
        if (visit == null || visit.expires() < level.getGameTime() || !visit.altar().dimension().equals(level.dimension())
                || !canUse(player, visit.altar().pos())) return reject(player, "expired");
        var pos = visit.altar().pos();
        var altar = AltarStructureValidator.inspect(level, pos);
        if (!altar.complete()) {
            altar.hint(player);
            return false;
        }
        var previous = player.getData(SinData.PLAYER).main();
        if (!SinPath.get(sin).implemented() || previous.orElse(null) == sin) return reject(player, "unavailable");
        if (previous.isPresent() && (!altar.offered() || !player.mayBuild()
                || altar.pedestals().stream().anyMatch(p -> !level.mayInteract(player, p.getBlockPos())))) {
            return reject(player, "offer");
        }
        if (!SinEngine.select(player, sin)) return false;
        Milestones.refresh(player);
        if (previous.isPresent()) altar.pedestals().forEach(p -> p.replace(ItemStack.EMPTY));
        awaken(level, pos, SinPath.get(sin));
        player.displayClientMessage(Component.translatable("altar.sincrown.awakened",
                Component.translatable(SinPath.get(sin).translationKey())), true);
        return true;
    }

    private static boolean reject(ServerPlayer player, String reason) {
        player.displayClientMessage(Component.translatable("altar.sincrown." + reason), true);
        return false;
    }

    private static void awaken(ServerLevel level, BlockPos pos, SinPath path) {
        ModSounds.awaken(level, pos);
        var accent = new DustParticleOptions(Vec3.fromRGB24(path.accent()).toVector3f(), 1.35f);
        var shadow = new DustParticleOptions(Vec3.fromRGB24(path.shadow()).toVector3f(), 1.8f);
        double x = pos.getX() + .5, y = pos.getY() + 1, z = pos.getZ() + .5;
        for (int i = 0; i < 36; i++) {
            double arc = i * Math.PI / 9, radius = .86 - i * .018;
            for (int side : new int[]{1, -1}) {
                level.sendParticles(side == 1 ? accent : shadow, x + side * radius * Math.cos(arc),
                        y + i * .12, z + side * radius * Math.sin(arc), 4, .06, .09, .06, .01);
            }
        }
        level.sendParticles(ParticleTypes.GLOW, x, y + 1.3, z, 85, .3, 1.25, .3, .08);
        level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, x, y, z, 22, .35, .2, .35, .32);
    }
}
