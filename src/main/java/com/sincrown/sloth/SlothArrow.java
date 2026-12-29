package com.sincrown.sloth;

import com.sincrown.sin.SinTargets;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;

/** Slow, homing stasis arrow. Only the server steers, collides and resolves damage. */
public final class SlothArrow extends Projectile {
    public static final double SPEED = .85;
    private static final double TURN = Math.toRadians(7.0);
    private static final int MAX_LIFE = 160;
    private static final double MAX_RANGE = 100.0;
    private static final double RETENTION_RANGE = 64.0;

    private Vec3 origin = Vec3.ZERO;
    private int targetId = -1;
    private int[] candidates = new int[0];
    private boolean retargetTried;
    private boolean homingStopped;
    private int lostLos;

    public SlothArrow(EntityType<? extends SlothArrow> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    static SlothArrow fire(EntityType<SlothArrow> type, ServerPlayer p, LivingEntity target, Vec3 direction,
                           SlothDamage.Attack attack, int[] allowed) {
        var arrow = new SlothArrow(type, p.serverLevel());
        arrow.setOwner(p);
        Vec3 dir = direction.lengthSqr() < 1e-8 ? p.getLookAngle().normalize() : direction.normalize();
        Vec3 start = p.getEyePosition().add(dir.scale(.45)).subtract(0, .12, 0);
        arrow.setPos(start);
        arrow.origin = start;
        arrow.targetId = target == null ? -1 : target.getId();
        arrow.candidates = allowed.clone();
        arrow.setDeltaMovement(dir.scale(SPEED));
        SlothDamage.launchBow(p, arrow, attack);
        p.serverLevel().addFreshEntity(arrow);
        return arrow;
    }

    @Override public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) return;
        if (tickCount >= MAX_LIFE || origin.distanceToSqr(position()) >= MAX_RANGE * MAX_RANGE || isInLava()) {
            discard();
            return;
        }
        if (!(getOwner() instanceof ServerPlayer p) || !p.isAlive() || p.isRemoved() || p.isSpectator()
                || p.level() != level) {
            discard();
            return;
        }
        Vec3 dir = getDeltaMovement().lengthSqr() < 1e-8 ? Vec3.ZERO : getDeltaMovement().normalize();
        if (dir == Vec3.ZERO) { discard(); return; }

        LivingEntity target = resolveTarget(p);
        if (target == null && !retargetTried && candidates.length > 0) {
            retargetTried = true;
            target = SlothBow.retarget(p, this, candidates);
            if (target != null) targetId = target.getId();
        }
        if (target == null && candidates.length == 0) homingStopped = true;

        if (target != null) {
            if (tickCount % 5 == 0) {
                if (SlothBow.clearShot(this, position(), target)) lostLos = 0;
                else lostLos += 5;
                if (lostLos >= 10) {
                    homingStopped = true;
                    targetId = -1;
                    target = null;
                }
            }
            if (target != null) {
                Vec3 desired = target.getBoundingBox().getCenter().subtract(position());
                if (desired.lengthSqr() > 1e-6) dir = steer(dir, desired.normalize(), TURN);
            }
        }

        Vec3 velocity = dir.scale(SPEED);
        setDeltaMovement(velocity);

        Vec3 from = position(), to = from.add(velocity);
        if (origin.distanceToSqr(to) > MAX_RANGE * MAX_RANGE) { discard(); return; }
        BlockHitResult block = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(level, this, from, to,
                getBoundingBox().expandTowards(velocity).inflate(.2), this::canHitEntity);
        if (entity != null && entity.getEntity() instanceof LivingEntity victim
                && (block.getType() == HitResult.Type.MISS
                || entity.getLocation().distanceToSqr(from) <= block.getLocation().distanceToSqr(from))) {
            if (!EventHooks.onProjectileImpact(this, entity)) SlothBow.impact(p, this, victim);
            discard();
            return;
        }
        if (block.getType() != HitResult.Type.MISS) {
            if (!EventHooks.onProjectileImpact(this, block)) SlothBow.impactBlock(p, block.getLocation());
            discard();
            return;
        }
        setPos(to);
    }

    private LivingEntity resolveTarget(ServerPlayer p) {
        if (targetId < 0) return null;
        Entity entity = level().getEntity(targetId);
        if (!(entity instanceof LivingEntity living) || !living.isAlive() || living.level() != level()
                || !SinTargets.canTarget(p, living) || living.distanceToSqr(this) > RETENTION_RANGE * RETENTION_RANGE) {
            targetId = -1;
            return null;
        }
        return living;
    }

    private static Vec3 steer(Vec3 dir, Vec3 desired, double maxAngle) {
        double dot = Math.clamp(dir.dot(desired), -1.0, 1.0);
        double angle = Math.acos(dot);
        if (angle < 1e-5) return desired;
        double step = Math.min(angle, maxAngle);
        Vec3 axis = dir.cross(desired);
        if (axis.lengthSqr() < 1e-9) {
            axis = dir.cross(new Vec3(0, 1, 0));
            if (axis.lengthSqr() < 1e-9) axis = dir.cross(new Vec3(1, 0, 0));
        }
        axis = axis.normalize();
        return dir.scale(Math.cos(step)).add(axis.scale(Math.sin(step))).normalize();
    }

    @Override protected boolean canHitEntity(Entity entity) {
        return entity instanceof LivingEntity living && getOwner() instanceof ServerPlayer p
                && SinTargets.canTarget(p, living);
    }

    @Override public boolean shouldRenderAtSqrDistance(double distance) { return distance < 160 * 160; }
}
