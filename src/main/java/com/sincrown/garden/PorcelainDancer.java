package com.sincrown.garden;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class PorcelainDancer extends GardenMob {
    private static final int WINDUP = 16, RETIE = 7;
    private static final int DASH = 6, STUN = 40;
    private static final EntityDataAccessor<Integer> THREAD = SynchedEntityData.defineId(PorcelainDancer.class, EntityDataSerializers.INT);
    private int strokes;
    private Vec3 direction = Vec3.ZERO;
    private boolean struck;

    public PorcelainDancer(EntityType<? extends PorcelainDancer> type, Level level) { super(type, level); }

    @Override protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(THREAD, 0);
    }
    public int threadTarget() { return action() == Action.CHARGE ? entityData.get(THREAD) : 0; }

    @Override public boolean hurt(DamageSource source, float amount) {
        if (!(level() instanceof ServerLevel level) || !super.hurt(source, amount)) return false;
        if (action() == Action.CHARGE && isAlive() && source.getEntity() instanceof LivingEntity attacker
                && canAttack(attacker)) stun(level);
        return true;
    }

    @Override public void onSilkSwap() {
        if (level() instanceof ServerLevel level && isAlive()) stun(level);
    }

    private void stun(ServerLevel level) {
        strokes = 0;
        cooldown = 0;
        setDeltaMovement(0, getDeltaMovement().y, 0);
        action(Action.STUN, STUN, "dancer_stun");
        level.sendParticles(SILK, getX(), getY(.6), getZ(), 28, .38, .48, .38, .1);
    }

    private void tie(LivingEntity target) {
        entityData.set(THREAD, target.getId());
        action(Action.CHARGE, strokes == 3 ? WINDUP : RETIE, strokes == 3 ? "dancer_charge" : null);
    }

    @Override void fight(ServerLevel level, LivingEntity target) {
        if (action() == Action.STUN) {
            if (--remaining == 0) action(Action.IDLE, 0, null);
            return;
        }
        if (cooldown > 0) cooldown--;
        if (target == null || action() != Action.IDLE && target.getId() != entityData.get(THREAD)) {
            if (action() == Action.CHARGE) stun(level);
            else if (action() != Action.IDLE) action(Action.IDLE, 0, null);
            else getNavigation().stop();
            return;
        }
        if (action() == Action.DASH) {
            lunge(level, target);
            if (--remaining == 0) {
                if (--strokes > 0) tie(target);
                else {
                    action(Action.IDLE, 0, null);
                    cooldown = 42;
                }
            }
            return;
        }
        getLookControl().setLookAt(target, 60, 30);
        if (action() == Action.CHARGE) {
            if (!hasLineOfSight(target)) { stun(level); return; }
            if (--remaining > 0) return;
            // Lock each stroke once. Retie between strokes, never steer a dash into a dodge.
            direction = target.position().subtract(position()).multiply(1, 0, 1).normalize();
            if (direction.lengthSqr() == 0) direction = Vec3.directionFromRotation(0, getYRot());
            setYRot((float)Math.toDegrees(Math.atan2(-direction.x, direction.z)));
            setYBodyRot(getYRot());
            setYHeadRot(getYRot());
            struck = false;
            action(Action.DASH, DASH, "dancer_dash");
            return;
        }
        if (cooldown == 0 && distanceToSqr(target) <= 64 && Math.abs(getY() - target.getY()) < 2 && hasLineOfSight(target)) {
            strokes = 3;
            tie(target);
        } else if (tickCount % 8 == 0) getNavigation().moveTo(target, 1);
    }

    private void lunge(ServerLevel level, LivingEntity target) {
        // Front-loaded thrust, then a short planted beat. Use vanilla block collision, not teleportation.
        Vec3 step = direction.scale(remaining >= 3 ? 1.65 : .45);
        Vec3 before = position();
        if (!onGround() || !level.noBlockCollision(this, getBoundingBox().move(step).move(0, -1.1, 0)))
            move(MoverType.SELF, step);
        Vec3 mid = before.lerp(position(), .5);
        level.sendParticles(ROSE, mid.x, mid.y + .95, mid.z, 5, .21, .36, .21, .025);
        if (struck || !hasLineOfSight(target)) return;
        var reach = target.getBoundingBox().inflate(.72, .35, .72);
        Vec3 start = before.add(0, .9, 0), end = position().add(0, .9, 0);
        if (!reach.contains(start) && reach.clip(start, end).isEmpty()) return;
        struck = true;
        target.hurt(damageSources().mobAttack(this), damage());
    }
}
