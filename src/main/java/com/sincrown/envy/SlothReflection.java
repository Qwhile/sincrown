package com.sincrown.envy;

import com.sincrown.banquet.AmberAcid;
import com.sincrown.fissure.BoilingBlood;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.SinTargets;
import com.sincrown.sin.SkillPower;
import com.sincrown.sloth.SlothBlink;
import com.sincrown.sloth.SlothPower;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;

/** Single-use tap echoes. Only the Envy recast consumes them; no synthetic Sloth press or release. */
final class SlothReflection {
    private SlothReflection() {}

    static Runnable prepare(ServerPlayer p, String id) {
        if (EnvyCombat.cross(p) || !EnvyCombat.ownsEcho(p, id)) return null;
        return switch (id) {
            case "heavy_slump" -> {
                var look = p.getLookAngle().multiply(1, 0, 1).normalize();
                var targets = EnvyCombat.nearby(p, p, 4.5).stream().filter(e ->
                        look.dot(e.position().subtract(p.position()).multiply(1, 0, 1).normalize()) >= .35).toList();
                if (targets.isEmpty()) yield null;
                yield () -> {
                    float damage = SlothPower.damage(id, false, SkillPower.attack(p), 0, 1);
                    for (var e : targets) EnvyCombat.shadow(p, e, damage);
                    EnvyFx.ring(p, 4.5, .15, EnvyFx.JADE, 32);
                    ModSounds.sloth(p, "slump");
                };
            }
            case "sloth_blink" -> {
                var aim = SlothBlink.aim(p, false);
                if (!aim.valid()) yield null;
                var dest = aim.point();
                yield () -> {
                    EnvyFx.ring(p, 1, .2, EnvyFx.FLASH, 16);
                    p.teleportTo(dest.x, dest.y, dest.z);
                    p.fallDistance = 0;
                    EnvyFx.ring(p, 1, .2, EnvyFx.JADE, 16);
                    ModSounds.sloth(p, "blink");
                };
            }
            case "stasis_veil" -> () -> veil(p);
            default -> null;
        };
    }

    private static void veil(ServerPlayer p) {
        boolean boss = BoilingBlood.stasis(p, 6) | AmberAcid.stasis(p, 6);
        for (var shot : p.serverLevel().getEntitiesOfClass(Projectile.class, p.getBoundingBox().inflate(6))) {
            if (shot.onGround() || shot.getDeltaMovement().lengthSqr() < 1e-6 || shot.distanceToSqr(p) > 36
                    || !(shot.getOwner() instanceof LivingEntity owner) || !SinTargets.canTarget(p, owner)) continue;
            if (SinTargets.isBoss(owner)) boss = true;
            else shot.discard();
        }
        for (var e : EnvyCombat.nearby(p, p, 6)) {
            if (SinTargets.isBoss(e)) boss = true;
            else e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 2), p);
        }
        EnvyBenefits.shield(p, 8);
        // Boss shots and phases stay intact. Convert the lost control to team ward and a Z refund.
        if (boss) {
            EnvyBenefits.shield(p, 6);
            for (var ally : p.serverLevel().players()) {
                if (ally != p && p.isAlliedTo(ally) && ally.isAlive() && !ally.isSpectator() && p.distanceToSqr(ally) <= 100)
                    EnvyBenefits.shield(ally, 6);
            }
            EnvyCombat.refund(p, 40, "pilfer_boon");
        }
        EnvyFx.ring(p, 6, .2, EnvyFx.JADE, 32);
        ModSounds.sloth(p, "veil");
    }
}
