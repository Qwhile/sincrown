package com.sincrown.sin;

import com.sincrown.data.SinData;
import com.sincrown.registry.ModSounds;
import java.util.Optional;
import java.util.Map;
import com.sincrown.envy.EnvyCombat;
import com.sincrown.greed.GreedCombat;
import com.sincrown.greed.GreedState;
import com.sincrown.registry.EnvyItems;
import com.sincrown.registry.GreedItems;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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

    private record Pair(SinType first, SinType second) {
        static Pair of(SinType a, SinType b) { return a.compareTo(b) < 0 ? new Pair(a,b) : new Pair(b,a); }
    }
    @FunctionalInterface private interface Reaction {
        void apply(ServerPlayer attacker, ServerPlayer partner, LivingEntity target);
    }
    private static final Map<Pair, Reaction> REACTIONS = Map.of(Pair.of(SinType.ENVY, SinType.GREED), SinResonanceManager::gilded);
    private static final Supplier<AttachmentType<Long>> LOCK = SinData.TYPES.register("resonance_lock",
            () -> AttachmentType.builder(() -> 0L).build());
    private static final Supplier<AttachmentType<Optional<Mark>>> PROC = SinData.TYPES.register("resonance_proc",
            () -> AttachmentType.<Optional<Mark>>builder(Optional::empty).build());

    public static void proc(ServerPlayer p, SinType mark) {
        p.setData(PROC, Optional.of(new Mark(p.getUUID(), mark, p.level().getGameTime() + WINDOW)));
    }

    // Reuse reflection's armor and immunity-frame bypass, but don't recursively trigger combat rewards.
    public static final class GildedDamage extends DamageSource {
        private GildedDamage(ServerPlayer p) { super(p.registryAccess().holderOrThrow(EnvyCombat.SHADOW), p); }
    }

    private static void gilded(ServerPlayer p, ServerPlayer partner, LivingEntity target) {
        boolean solo = partner == null;
        float damage = solo ? 4 : 6;
        var source = new GildedDamage(p);
        if (target instanceof EnderDragon dragon) dragon.hurt(dragon.head, source, damage);
        else target.hurt(source, damage);
        GreedCombat.drop(p, target, new ItemStack(Items.GOLD_NUGGET, solo ? 1 : 2));
        if (!solo && GreedCombat.elite(target)) GreedCombat.drop(p, target, new ItemStack(GreedItems.COIN.get()));
        grant(p, solo);
        if (!solo) grant(partner, false);
        GreedCombat.ring(target, 1.3, 22);
        EnvyCombat.jadeRing(target);
        ModSounds.envy(target, ModSounds.GILDED);
    }

    private static void grant(ServerPlayer p, boolean solo) {
        var path = p.getData(SinData.PLAYER).main().orElseThrow();
        SinEngine.karma(p, path, solo ? 4 : 8, true);
        if (path == SinType.ENVY) EnvyCombat.resonate(p, solo);
        else GreedState.bolster(p, solo ? 2 : 4, solo ? 5 : 10);
    }

    private SinResonanceManager() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(SinResonanceManager::onDamage);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, SinResonanceManager::onDefeat);
    }

    private static void onDefeat(LivingDeathEvent event) {
        if (event.getEntity() instanceof Enemy && event.getSource().getEntity() instanceof ServerPlayer player
                && !player.isSpectator() && !player.isAlliedTo(event.getEntity())) {
            player.getData(SinData.PLAYER).main().filter(sin -> sin != SinType.ENVY && sin != SinType.GREED && SinPath.get(sin).implemented())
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
        ServerPlayer owner = mark != null && now <= mark.expires() && level.getPlayerByUUID(mark.owner()) instanceof ServerPlayer other
                && other.isAlive() && !other.isSpectator() && other.distanceToSqr(target) <= 64 * 64
                && other.getData(SinData.PLAYER).main().orElse(null) == mark.path() ? other : null;
        if (GreedCombat.hostile(player, target) && target.isAlive()) {
            Reaction reaction = owner == null || owner == player || owner.isAlliedTo(target) ? null : REACTIONS.get(Pair.of(sin, mark.path()));
            ServerPlayer partner = owner;
            if (reaction == null) {
                var solo = player.getData(PROC).orElse(null);
                if (solo != null && now <= solo.expires() && (solo.path() == SinType.GREED ? GreedItems.equipped(player, GreedItems.MARK)
                        : EnvyItems.equipped(player, EnvyItems.MARK))) reaction = REACTIONS.get(Pair.of(sin, solo.path()));
                partner = null;
            }
            if (reaction != null) {
                if (target.getData(LOCK) > now) return false;
                target.setData(LOCK, now + 60);
                target.removeData(MARK);
                reaction.apply(player, partner, target);
                return true;
            }
        }
        if (owner == null || owner == player) {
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
