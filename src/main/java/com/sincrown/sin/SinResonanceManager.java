package com.sincrown.sin;

import com.sincrown.data.SinData;
import com.sincrown.registry.ModSounds;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.common.NeoForge;

public final class SinResonanceManager {
    public record Mark(UUID owner, SinType path, long expires) {}
    private static final int WINDOW = 120;
    // A short-lived combat mark must not survive a mob unloading, dying or being copied.
    private static final Supplier<AttachmentType<Optional<Mark>>> MARK =
            SinData.TYPES.register("resonance", () -> AttachmentType.<Optional<Mark>>builder(Optional::empty).build());

    private SinResonanceManager() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(SinResonanceManager::onDamage);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, SinResonanceManager::onDefeat);
    }

    private static void onDefeat(LivingDeathEvent event) {
        if (event.getEntity() instanceof Enemy && event.getSource().getEntity() instanceof ServerPlayer player
                && !player.isSpectator() && !player.isAlliedTo(event.getEntity())) {
            player.getData(SinData.PLAYER).main().filter(sin -> sin != SinType.ENVY && SinPath.get(sin).implemented())
                    .ifPresent(sin -> SinEngine.karma(player, sin, 1, true));
        }
    }

    public static void onDamage(LivingDamageEvent.Post event) {
        if (event.getNewDamage() > 0 && !event.getSource().is(com.sincrown.envy.EnvyCombat.SHADOW)
                && event.getSource().getEntity() instanceof ServerPlayer player
                && event.getEntity() instanceof Mob mob && !player.isAlliedTo(mob)) {
            hit(player, mob);
        }
    }

    public static boolean hit(ServerPlayer player, LivingEntity target) {
        if (!(target.level() instanceof ServerLevel level) || player.level() != level
                || player.isSpectator() || !player.isAlive() || target == player || player.isAlliedTo(target)) return false;
        var sin = player.getData(SinData.PLAYER).main().orElse(null);
        if (sin == null || !SinPath.get(sin).implemented()) return false;
        var mark = target.getData(MARK).orElse(null);
        long now = level.getGameTime();
        if (mark == null || now >= mark.expires() || !(level.getPlayerByUUID(mark.owner()) instanceof ServerPlayer owner)
                || !owner.isAlive() || owner.isSpectator() || owner.distanceToSqr(target) > 64 * 64) {
            target.setData(MARK, Optional.of(new Mark(player.getUUID(), sin, now + WINDOW)));
            return false;
        }
        boolean teammate = owner != player && owner.isAlliedTo(player);
        if (!teammate && sin == mark.path()) return false;
        target.removeData(MARK);
        SinEngine.karma(owner, mark.path(), 1, true);
        SinEngine.karma(player, sin, 1, true);
        owner.heal(1);
        if (owner != player) player.heal(1);
        level.sendParticles(ParticleTypes.GLOW, target.getX(), target.getY(0.6), target.getZ(), 18, .3, .4, .3, .02);
        ModSounds.resonate(level, target);
        return true;
    }
}
