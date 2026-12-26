package com.sincrown.sloth;

import com.sincrown.banquet.AmberAcid;
import com.sincrown.banquet.BanquetLink;
import com.sincrown.data.SinData;
import com.sincrown.fissure.BloodLink;
import com.sincrown.fissure.BoilingBlood;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.*;
import java.util.List;
import net.minecraft.core.BlockPos;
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
import static com.sincrown.sin.SinType.SLOTH;
import static com.sincrown.sloth.SlothState.*;

public final class SlothCombat {
    private SlothCombat() {}
    public static void register() {
        SlothState.register();
        SlothDamage.register();
        var bus = NeoForge.EVENT_BUS;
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
        if (blink) for (var e : nearby(p, 4.5, false)) slow(p, e, 10, .12f, p.getData(SinData.PLAYER).active(SLOTH, "sloth_blink"));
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
    /** Sweep the whole player box; do not skip walls, unloaded chunks or the border. */
    private static Vec3 destination(ServerPlayer p, double distance) {
        var level = p.serverLevel();
        Vec3 best = null;
        var border = level.getWorldBorder();
        var direction = p.getLookAngle();
        // A shallow downward aim should skim the floor instead of intersecting it on step one.
        if (p.onGround() && direction.y < 0 && direction.y > -.5) direction = direction.multiply(1, 0, 1).normalize();
        for (double d = .125; d <= distance; d += .125) {
            Vec3 offset = direction.scale(d);
            var box = p.getBoundingBox().move(offset).deflate(1e-5);
            if (!level.hasChunkAt(BlockPos.containing(box.minX, box.minY, box.minZ))
                    || !level.hasChunkAt(BlockPos.containing(box.maxX, box.minY, box.minZ))
                    || !level.hasChunkAt(BlockPos.containing(box.minX, box.minY, box.maxZ))
                    || !level.hasChunkAt(BlockPos.containing(box.maxX, box.minY, box.maxZ))
                    || box.minY < level.getMinBuildHeight() || box.maxY > level.getMaxBuildHeight()
                    || box.minX < border.getMinX() || box.maxX > border.getMaxX()
                    || box.minZ < border.getMinZ() || box.maxZ > border.getMaxZ() || !level.noCollision(p, box)) break;
            if (d < 1 || level.containsAnyLiquid(box)) continue;
            var feet = p.position().add(offset);
            var floor = level.clip(new net.minecraft.world.level.ClipContext(feet.add(0, .01, 0), feet.add(0, -.25, 0),
                    net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, p));
            if (floor.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) continue;
            double drop = feet.y - floor.getLocation().y;
            if (drop >= -1e-5 && level.noCollision(p, box.move(0, -drop, 0))
                    && !level.containsAnyLiquid(box.move(0, -drop, 0))) best = floor.getLocation();
        }
        return best;
    }
    public static Runnable prepare(ServerPlayer p, String id) {
        var s = of(p);
        if (!s.releasing || s.hold == null || !s.hold.id().equals(id)) return null;
        boolean held = s.stance;
        float q = effective(p), atk = SkillPower.attack(p), f = p.getData(SinData.PLAYER).active(SLOTH, id);
        float cost = held ? 1 : switch (id) {
            case "heavy_slump" -> .25f;
            case "sloth_blink" -> .2f;
            case "stasis_veil" -> .3f;
            default -> 0;
        };
        float amount = f * SlothPower.scale() * (1 + cost * SlothPower.bonus(p, q));
        float pierce = id.equals("heavy_slump") && held ? (q >= 100 ? .6f + .1f * passive(p, "crushing_inertia") : .35f) : 0;
        var attack = new SlothDamage.Attack(q, held ? q : s.charge * cost, pierce, false, s.pain > 0 && id.equals("stasis_veil"));
        return switch (id) {
            case "heavy_slump" -> {
                double radius = (held ? 7 : 4.5) + passive(p, "lingering_weight");
                var enemies = nearby(p, radius, !held);
                if (!held && enemies.isEmpty()) yield null;
                yield () -> {
                    attack.commit(p);
                    for (var e : enemies) {
                        if (e instanceof BloodLink link) link.brittle(p);
                        BanquetLink.intercept(p, e);
                        SlothDamage.strike(p, e, attack, (held ? 14 + .95f*atk : 8 + .65f*atk) * amount);
                    }
                    ring(p, radius);
                    ModSounds.sloth(p, held ? "crush" : "slump");
                };
            }
            case "sloth_blink" -> {
                Vec3 dest = destination(p, held ? 11.5 : 6.5);
                if (dest == null || p.isPassenger() || p.isSleeping()) yield null;
                yield () -> {
                    attack.commit(p);
                    if (held) for (var e : nearby(p, 4.5, false)) {
                        SlothDamage.strike(p, e, attack, (8 + .5f*atk)*amount);
                        slow(p, e, 60, .12f, f);
                        if (!SinTargets.isBoss(e)) e.knockback(f, p.getX() - e.getX(), p.getZ() - e.getZ());
                    }
                    ring(p, held ? 4.5 : 1);
                    p.teleportTo(dest.x, dest.y, dest.z);
                    p.fallDistance = 0;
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
                veil(p, held, f, attack, (10 + .7f*atk) * amount);
                ModSounds.sloth(p, held ? "counter" : "veil");
            };
            case "eternal_slumber" -> () -> {
                attack.commit(p);
                s.budget = held ? q : 0;
                s.ultimateUntil = now(p) + 240;
                ring(p, 3);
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
    private static void veil(ServerPlayer p, boolean held, float f, SlothDamage.Attack a, float damage) {
        double radius = held ? 8 : 6;
        boolean boss = intercept(p, radius);
        float shared = passive(p, "shared_stillness");
        for (var e : nearby(p, radius, false)) {
            boss |= SinTargets.isBoss(e);
            if (held) SlothDamage.strike(p, e, a, damage);
            slow(p, e, 60, .10f * shared, f);
        }
        if (held) p.heal(Math.min(10, of(p).pain * .5f) * f * SlothPower.scale());
        float shield = 8 * SlothPower.defense(p) * f;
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
    static void finish(ServerPlayer p, float budget) {
        var a = new SlothDamage.Attack(0, 0, 0, false, false);
        a.committed = true;
        float damage = (14 + SkillPower.attack(p) + .1f * budget) * SlothPower.scale();
        for (var e : nearby(p, 8, false)) SlothDamage.strike(p, e, a, damage);
        protect(p, Math.min(20, a.actual * .2f), 120);
        ring(p, 8);
        ModSounds.sloth(p, "finale");
    }
}
