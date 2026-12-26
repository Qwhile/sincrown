package com.sincrown.sloth;

import com.sincrown.banquet.AmberAcid;
import com.sincrown.banquet.BanquetLink;
import com.sincrown.data.SinData;
import com.sincrown.fissure.BloodLink;
import com.sincrown.fissure.BoilingBlood;
import com.sincrown.registry.ModSounds;
import com.sincrown.registry.SlothItems;
import com.sincrown.sin.*;
import java.util.List;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.*;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import static com.sincrown.sin.SinType.SLOTH;
import static com.sincrown.sloth.SlothState.*;

public final class SlothCombat {
    private SlothCombat() {}
    public static void register() {
        SlothState.register();
        SlothDamage.register();
        var bus = NeoForge.EVENT_BUS;
        bus.addListener((PlayerEvent.StartTracking e) -> {
            if (e.getEntity() instanceof ServerPlayer viewer && e.getTarget() instanceof ServerPlayer p && ultimate(p))
                PacketDistributor.sendToPlayer(viewer, of(p).fieldPacket(p));
        });
        bus.addListener((PlayerTickEvent.Post e) -> { if (e.getEntity() instanceof ServerPlayer p) tick(p); });
        bus.addListener((LivingEvent.LivingJumpEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) jump(p); });
        bus.addListener(EventPriority.LOWEST, (LivingKnockBackEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) of(p).freeUntil = Math.max(of(p).freeUntil, now(p) + 10);
        });
        bus.addListener(EventPriority.LOWEST, (LivingDeathEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) clear(p); });
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) clear(p); });
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) clear(p); });
    }
    public static void cast(ServerPlayer p, Runnable action) {
        var s = of(p);
        activity(p);
        s.casting = true;
        try { action.run(); } finally { s.casting = false; }
    }
    private static List<LivingEntity> nearby(ServerPlayer p, double radius, boolean front) {
        Vec3 look = p.getLookAngle().multiply(1, 0, 1).normalize();
        return p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(radius), e ->
                SinTargets.canTarget(p, e) && p.distanceToSqr(e) <= radius*radius && p.hasLineOfSight(e)
                && (!front || look.dot(e.position().subtract(p.position()).multiply(1, 0, 1).normalize()) >= .35));
    }
    private static void ring(ServerPlayer p, double r) {
        for (int i = 0; i < 32; i++) {
            double a = i * Math.PI / 16;
            p.serverLevel().sendParticles(i % 4 == 0 ? ParticleTypes.END_ROD : ParticleTypes.SNOWFLAKE,
                    p.getX() + Math.sin(a)*r, p.getY() + .15, p.getZ() + Math.cos(a)*r, 2, .08, .18, .08, .02);
        }
    }
    static void mist(ServerPlayer p, boolean blink) {
        p.serverLevel().sendParticles(ParticleTypes.SNOWFLAKE, p.getX(), p.getY(.35), p.getZ(), blink ? 30 : 6,
                blink ? 2 : .45, .28, blink ? 2 : .45, .01);
    }
    private static void slow(ServerPlayer p, LivingEntity e, int ticks, float exposure, float factor) {
        if (SinTargets.isBoss(e)) {
            if (exposure > 0) SlothDamage.expose(p, e, exposure * factor * SlothPower.scale());
        } else e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, Math.round(ticks * factor), 2));
    }
    /** Bosses and targets which reject stasis take extra damage from subsequent direct hits instead. */
    public static void still(ServerPlayer p, LivingEntity e) {
        if (!p.server.isSameThread() || p.isRemoved() || !SinTargets.canTarget(p, e) || SinTargets.resonanceImmune(e)) return;
        if (!SinTargets.isBoss(e)) {
            if (e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 2), p)) return;
            var slow = e.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
            if (slow != null && slow.getAmplifier() >= 2) return;
        }
        SlothDamage.expose(p, e, .15f);
    }
    public static Runnable prepare(ServerPlayer p, String id) {
        var s = of(p);
        if (!s.releasing || s.hold == null || !s.hold.id().equals(id)) return null;
        boolean held = s.stance;
        float q = effective(p), atk = SkillPower.attack(p), f = p.getData(SinData.PLAYER).active(SLOTH, id);
        float cost = SlothPower.cost(id, held);
        float bonus = SlothPower.bonus(p, q);
        float damage = SlothPower.damage(id, held, atk, bonus, f);
        float pierce = id.equals("heavy_slump") && held ? (q >= 100 ? .6f + .1f * passive(p, "crushing_inertia") : .35f) : 0;
        var attack = new SlothDamage.Attack(q, held ? q : s.charge * cost, pierce * SlothPower.scale(), false,
                s.pain > 0 && id.equals("stasis_veil"));
        return switch (id) {
            case "heavy_slump" -> {
                var hammer = s.hold.hammer();
                double radius = ((held ? 7 : 4.5) + passive(p, "lingering_weight")) * (hammer == null ? 1 : 1.2);
                var enemies = nearby(p, radius, !held);
                if (!held && enemies.isEmpty()) yield null;
                yield () -> {
                    if (hammer != null) hammer.set(SlothItems.ENERGY.get(), hammer.get(SlothItems.ENERGY.get()) - 20);
                    attack.commit(p);
                    for (var e : enemies) {
                        if (e instanceof BloodLink link) link.brittle(p);
                        BanquetLink.intercept(p, e);
                        SlothDamage.strike(p, e, attack, damage);
                    }
                    ring(p, radius);
                    ModSounds.sloth(p, held ? "crush" : "slump");
                };
            }
            case "sloth_blink" -> {
                var aim = SlothBlink.aim(p, held);
                if (!aim.valid()) yield null;
                Vec3 dest = aim.point();
                yield () -> {
                    attack.commit(p);
                    mist(p, true);
                    ModSounds.sloth(p, "mist");
                    p.teleportTo(dest.x, dest.y, dest.z);
                    p.fallDistance = 0;
                    if (held) for (var e : nearby(p, 4.5, false)) {
                        SlothDamage.strike(p, e, attack, damage);
                        slow(p, e, 60, .12f, f);
                        if (!SinTargets.isBoss(e)) e.knockback(f, p.getX() - e.getX(), p.getZ() - e.getZ());
                    }
                    ring(p, held ? 4.5 : 1);
                    s.freeUntil = now(p) + 12 + Math.round(12 * passive(p, "cloud_drift"));
                    float anchor = passive(p, "dream_anchor");
                    if (anchor > 0) {
                        s.anchorUntil = now(p) + Math.round(40 * anchor);
                        protect(p, 6 * anchor * SlothPower.defense(p), 40);
                        attributes(p);
                    }
                    ModSounds.sloth(p, "blink");
                };
            }
            case "stasis_veil" -> () -> {
                attack.commit(p);
                veil(p, held, f, attack, damage, SlothPower.veilShield(SlothPower.defense(p), f, bonus));
                ModSounds.sloth(p, held ? "counter" : "veil");
            };
            case "eternal_slumber" -> () -> {
                attack.commit(p);
                s.budget = held ? q : 0;
                s.ultimateUntil = now(p) + 240;
                s.radius = held && q >= 100 ? 11 : 9;
                s.echo = 0;
                s.broadcast(p);
                field(p, true);
                ModSounds.sloth(p, "slumber");
            };
            default -> null;
        };
    }
    private static boolean intercept(ServerPlayer p, double radius) {
        boolean boss = BoilingBlood.stasis(p, radius) | AmberAcid.stasis(p, radius);
        for (var shot : p.serverLevel().getEntitiesOfClass(Projectile.class, p.getBoundingBox().inflate(radius))) {
            if (shot.onGround() || shot.getDeltaMovement().lengthSqr() < 1e-6 || shot.distanceToSqr(p) > radius*radius
                    || !(shot.getOwner() instanceof LivingEntity owner) || !SinTargets.canTarget(p, owner)) continue;
            if (SinTargets.isBoss(owner)) boss = true; else shot.discard();
        }
        return boss;
    }
    private static void veil(ServerPlayer p, boolean held, float f, SlothDamage.Attack a, float damage, float shield) {
        double radius = held ? 8 : 6;
        boolean boss = intercept(p, radius);
        float shared = passive(p, "shared_stillness");
        for (var e : nearby(p, radius, false)) {
            boss |= SinTargets.isBoss(e);
            if (held) SlothDamage.strike(p, e, a, damage);
            slow(p, e, 60, .10f * shared, f);
        }
        if (held) p.heal(Math.min(10, of(p).pain * .5f) * f * SlothPower.scale());
        if (!held) protect(p, shield, 120);
        if (boss) {
            guardTeam(p, f);
            SinEngine.update(p, d -> d.update(SLOTH, d.paths().get(SLOTH).refund(now(p), 40, "stasis_veil")));
        }
        for (var ally : p.serverLevel().players()) {
            if (p == ally || !p.isAlliedTo(ally) || !ally.isAlive() || ally.isSpectator() || p.distanceToSqr(ally) > 100) continue;
            if (boss) guardTeam(ally, f);
            if (!held && shared > 0) protect(ally, shield * shared, 120);
        }
        ring(p, radius);
    }
    private static void guardTeam(ServerPlayer p, float factor) {
        var s = of(p);
        s.guardUntil = now(p) + 60;
        s.guard = Math.min(.8f, .25f * factor * SlothPower.scale());
        sync(p);
    }
    static void field(ServerPlayer p, boolean pulse) {
        int radius = of(p).radius;
        if (pulse) for (var e : nearby(p, radius, false)) {
            if (SinTargets.isBoss(e)) continue;
            e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 10, 4, false, false), p);
            e.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 10, 1, false, false), p);
        }
        // Cap, don't repeatedly multiply: overlapping fields cannot freeze a shot forever.
        for (var shot : p.serverLevel().getEntitiesOfClass(Projectile.class, p.getBoundingBox().inflate(radius))) {
            if (shot.onGround() || shot.distanceToSqr(p) > radius*radius || shot.getDeltaMovement().lengthSqr() <= .01
                    || !(shot.getOwner() instanceof LivingEntity owner) || !SinTargets.eligible(p, owner)
                    || SinTargets.isBoss(owner)) continue;
            shot.setDeltaMovement(shot.getDeltaMovement().normalize().scale(.1));
            shot.hasImpulse = true;
        }
    }

    static void finish(ServerPlayer p) {
        var s = of(p);
        if (s.ultimateUntil == 0) return;
        int radius = s.radius;
        float damage = SlothPower.finale(SkillPower.attack(p), (float)KarmaScaling.primary(p, SLOTH), s.budget, s.echo);
        // Close before dealing damage: no recursive echo, refund, or second detonation.
        s.ultimateUntil = s.radius = 0;
        s.budget = s.echo = 0;
        s.broadcast(p);
        var a = new SlothDamage.Attack(0, 0, .6f, false, false);
        a.committed = true;
        for (var e : nearby(p, radius, false)) SlothDamage.strike(p, e, a, damage);
        float shield = Math.min(20 * SlothPower.defense(p), a.actual * .2f);
        if (shield > 0) {
            protect(p, shield, 120);
            for (var ally : p.serverLevel().players()) {
                if (ally != p && p.isAlliedTo(ally) && ally.isAlive() && !ally.isSpectator() && p.distanceToSqr(ally) <= radius*radius)
                    protect(ally, shield * .5f, 120);
            }
        }
        sync(p);
        ring(p, radius);
        ModSounds.sloth(p, "finale");
    }
}
