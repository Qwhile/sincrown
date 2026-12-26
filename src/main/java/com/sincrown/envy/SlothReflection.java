package com.sincrown.envy;

import com.sincrown.banquet.AmberAcid;
import com.sincrown.fissure.BoilingBlood;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.SinTargets;
import com.sincrown.sin.SkillPower;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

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
                    float damage = 8 + .65f * SkillPower.attack(p);
                    for (var e : targets) EnvyCombat.shadow(p, e, damage);
                    EnvyFx.ring(p, 4.5, .15, EnvyFx.JADE, 32);
                    ModSounds.sloth(p, "slump");
                };
            }
            case "sloth_blink" -> {
                var dest = destination(p);
                if (dest == null) yield null;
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

    /** Horizontal skip only. Sweep the entire player box before accepting a stable landing. */
    private static Vec3 destination(ServerPlayer p) {
        if (p.isPassenger() || p.isSleeping()) return null;
        var level = p.serverLevel();
        var border = level.getWorldBorder();
        var direction = Vec3.directionFromRotation(0, p.getYRot());
        Vec3 best = null;
        for (double d = .125; d <= 6.5; d += .125) {
            var offset = direction.scale(d);
            var box = p.getBoundingBox().move(offset).deflate(1e-5);
            if (box.minY < level.getMinBuildHeight() || box.maxY > level.getMaxBuildHeight()
                    || box.minX < border.getMinX() || box.maxX > border.getMaxX()
                    || box.minZ < border.getMinZ() || box.maxZ > border.getMaxZ()
                    || !level.hasChunkAt(BlockPos.containing(box.minX, box.minY, box.minZ))
                    || !level.hasChunkAt(BlockPos.containing(box.maxX, box.minY, box.minZ))
                    || !level.hasChunkAt(BlockPos.containing(box.minX, box.minY, box.maxZ))
                    || !level.hasChunkAt(BlockPos.containing(box.maxX, box.minY, box.maxZ))
                    || !level.noCollision(p, box)) break;
            var at = p.position().add(offset);
            var feet = BlockPos.containing(at);
            var floor = feet.below();
            if (d >= 1 && at.y - feet.getY() < .001 && !level.containsAnyLiquid(box)
                    && !level.getBlockState(feet).is(BlockTags.FIRE)
                    && level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)) best = at;
        }
        return best;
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
