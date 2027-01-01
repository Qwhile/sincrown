package com.sincrown.sin;

import com.sincrown.SinCrown;
import com.sincrown.data.SinData;
import com.sincrown.envy.EnvyCombat;
import com.sincrown.greed.GreedCombat;
import com.sincrown.registry.GreedItems;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.CriticalHitEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** A cast can hit several enemies synchronously. Record only its primary victim for the replay. */
public final class CrownEffects {
    private static final Supplier<AttachmentType<CrownEffects>> STATE = SinData.TYPES.register("crown_effects",
            () -> AttachmentType.builder(CrownEffects::new).build());
    private static final Supplier<AttachmentType<Set<UUID>>> DOMAIN = SinData.TYPES.register("crown_domain",
            () -> AttachmentType.<Set<UUID>>builder(() -> new HashSet<>()).build());
    private static final AttributeModifier PRESSURE = new AttributeModifier(SinCrown.id("gold_judgment"), -.20,
            AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    private record Replay(UUID target, long due, float amount) {}
    private final List<Replay> echoes = new ArrayList<>();
    private final Set<LivingEntity> field = new HashSet<>();
    private final Map<UUID, Float> bossDamage = new HashMap<>();
    private SinType path;
    private LivingEntity primary;
    private float hit, total;
    private long until, nextWave;
    private int recovery;
    private boolean refund, casting, bursting;

    public static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(CrownEffects::damage);
        bus.addListener((PlayerTickEvent.Post e) -> {
            if (e.getEntity() instanceof ServerPlayer p && p.hasData(STATE)) p.getData(STATE).tick(p);
        });
        bus.addListener(EventPriority.LOWEST, (CriticalHitEvent e) -> {
            if (e.isCriticalHit() && e.getEntity() instanceof ServerPlayer && e.getTarget() instanceof LivingEntity mob)
                e.setDamageMultiplier(e.getDamageMultiplier() * judgment(mob));
        });
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) clear(p);
        });
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) clear(p);
        });
        bus.addListener(EventPriority.LOWEST, (LivingDeathEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) clear(p);
            if (e.getSource().getEntity() instanceof ServerPlayer p && p.hasData(STATE)
                    && SinTargets.rewards(p, e.getEntity()) && (SinTargets.isElite(e.getEntity())
                    || EnvyCombat.stronger(p, e.getEntity()))) p.getData(STATE).refund = true;
        });
    }

    static float judgment(LivingEntity e) { return e.hasData(DOMAIN) && !e.getData(DOMAIN).isEmpty() ? 1.18f : 1; }
    static void clear(ServerPlayer p) {
        if (!p.hasData(STATE)) return;
        p.getData(STATE).field.forEach(m -> release(p, m));
        p.removeData(STATE);
    }
    private static void release(ServerPlayer p, LivingEntity m) {
        if (!m.hasData(DOMAIN) || !m.getData(DOMAIN).remove(p.getUUID()) || !m.getData(DOMAIN).isEmpty()) return;
        for (var key : List.of(Attributes.MOVEMENT_SPEED, Attributes.ATTACK_SPEED)) {
            var a = m.getAttribute(key);
            if (a != null) a.removeModifier(PRESSURE.id());
        }
        m.removeData(DOMAIN);
    }
    private static List<LivingEntity> nearby(ServerPlayer p, int radius) {
        return p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(radius),
                m -> m.isAlive() && p.distanceToSqr(m) <= radius * radius && SinTargets.canTarget(p, m));
    }
    private void suppress(ServerPlayer p) {
        var inside = nearby(p, 12);
        field.removeIf(m -> {
            if (inside.contains(m)) return false;
            release(p, m);
            return true;
        });
        for (var m : inside) if (field.add(m)) {
            m.getData(DOMAIN).add(p.getUUID());
            for (var key : List.of(Attributes.MOVEMENT_SPEED, Attributes.ATTACK_SPEED)) {
                var a = m.getAttribute(key);
                if (a != null) a.addOrUpdateTransientModifier(PRESSURE);
            }
        }
    }
    static void start(ServerPlayer p, SinType path) {
        clear(p);
        if (path == SinType.LUST) return; // LustState owns both the field and early curtain call.
        var s = p.getData(STATE);
        s.path = path;
        s.until = p.level().getGameTime() + 240;
        if (path == SinType.GREED) s.suppress(p);
        if (path == SinType.WRATH || path == SinType.GLUTTONY || path == SinType.SLOTH) CrossSkills.crown(p, path, s.until);
    }
    static void aim(ServerPlayer p, LivingEntity target) {
        if (!p.hasData(STATE)) return;
        var s = p.getData(STATE);
        if (s.casting && s.primary == null) s.primary = target;
    }
    public static void cast(ServerPlayer p, Runnable action) {
        if (!p.hasData(STATE)) { action.run(); return; }
        var s = p.getData(STATE);
        s.primary = null;
        s.hit = 0;
        s.casting = true;
        try { action.run(); }
        finally { s.casting = false; }
        afterCast(p);
    }
    static void afterCast(ServerPlayer p) {
        if (!p.hasData(STATE)) return;
        var s = p.getData(STATE);
        long now = p.level().getGameTime();
        if (now >= s.until || (s.path != SinType.ENVY && s.path != SinType.GREED)) return;
        if (s.path == SinType.GREED) {
            for (var m : nearby(p, 12)) SinResonanceManager.pierce(p, m, 6, s.path);
            GreedCombat.drop(p, p, new ItemStack(GreedItems.COIN.get()));
            GreedCombat.ring(p, 4, 28);
        } else {
            // Utility casts without a damage event use a visible enemy and the caster's attack as the base.
            var target = s.primary != null ? s.primary : nearby(p, 12).stream().filter(p::hasLineOfSight)
                    .min(Comparator.comparingDouble(p::distanceToSqr)).orElse(null);
            if (target != null) s.echoes.add(new Replay(target.getUUID(), now + 6,
                    .4f * (s.hit > 0 ? s.hit : (float)p.getAttributeValue(Attributes.ATTACK_DAMAGE))));
        }
        s.primary = null;
        s.hit = 0;
    }
    private static void damage(LivingDamageEvent.Post event) {
        if (event.getSource() instanceof com.sincrown.lust.LustTransferDamage) return;
        if (!(event.getSource().getEntity() instanceof ServerPlayer p) || !p.hasData(STATE)
                || !SinDamage.positive(event.getNewDamage()) || !SinTargets.eligible(p, event.getEntity())) return;
        var s = p.getData(STATE);
        if (p.level().getGameTime() >= s.until || s.bursting) return;
        var e = event.getEntity();
        if (s.path == SinType.ENVY) {
            if (s.casting && !(event.getSource() instanceof SinResonanceManager.ReactionDamage)) {
                if (s.primary == null) s.primary = e;
                if (e == s.primary) s.hit += event.getNewDamage();
            }
            if (SinTargets.isBoss(e) && s.bossDamage.merge(e.getUUID(), event.getNewDamage(), Float::sum) >= e.getMaxHealth() * .15f)
                s.refund = true;
        } else if (s.path == SinType.GLUTTONY && (s.casting || SinDamage.weapon(event.getSource())
                && event.getSource().getDirectEntity() == p)
                && !(event.getSource() instanceof SinResonanceManager.ReactionDamage)) {
            // All victims of the same sweep share one wave, including nested damage callbacks.
            long now = p.level().getGameTime();
            if (now < s.nextWave) return;
            s.nextWave = now + 30;
            s.bursting = true;
            try {
                float power = com.sincrown.gluttony.GluttonyState.sizeMult(p);
                for (var m : nearby(p, 5)) SinResonanceManager.pierce(p, m, 5 * power, s.path);
            } finally { s.bursting = false; }
        } else if (s.path == SinType.WRATH) {
            s.total += Math.min(event.getNewDamage(), e.getMaxHealth());
            if (s.total < 40) return;
            s.total %= 40;
            long now = p.level().getGameTime();
            if (now < s.nextWave) return;
            s.nextWave = now + 20;
            s.bursting = true;
            try {
                for (var m : nearby(p, 5)) SinResonanceManager.burstRaw(p, m, 6f, true, s.path);
                p.serverLevel().sendParticles(ParticleTypes.FLAME, p.getX(), p.getY(.5), p.getZ(), 42, 2, .3, 2, .06);
            } finally { s.bursting = false; }
        }
    }
    private void tick(ServerPlayer p) {
        long now = p.level().getGameTime();
        if (!p.isAlive() || p.isSpectator() || p.getData(SinData.PLAYER).main().orElse(null) != path) { clear(p); return; }
        echoes.removeIf(copy -> {
            if (copy.due > now) return false;
            if (p.serverLevel().getEntity(copy.target) instanceof LivingEntity e && p.distanceToSqr(e) <= 1024)
                SinResonanceManager.echo(p, e, copy.amount);
            return true;
        });
        if (path == SinType.WRATH && now <= until && (recovery += 35) >= 100) {
            recovery -= 100;
            SinEngine.update(p, d -> {
                for (var type : SinResonanceManager.PATHS) if (!d.paths().get(type).cooldowns().isEmpty())
                    d = d.update(type, d.paths().get(type).refund(now, 1, null));
                return d;
            });
        }
        if (now < until) {
            if (path == SinType.GREED && now % 4 == 0) suppress(p);
            return;
        }
        if (path == SinType.ENVY && refund) {
            refund = false;
            SinEngine.update(p, d -> {
                for (var type : SinResonanceManager.PATHS) d = d.update(type, d.paths().get(type).shorten(now, .25));
                return d;
            });
        }
        if (echoes.isEmpty()) clear(p);
    }
}
