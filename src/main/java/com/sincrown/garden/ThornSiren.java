package com.sincrown.garden;

import com.sincrown.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class ThornSiren extends GardenMob {
    public static final int CAST = 24;
    public static final double RADIUS = 2.65;
    private static final double CLOSE = 2.75;
    private static final EntityDataAccessor<Boolean> RING = SynchedEntityData.defineId(ThornSiren.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<BlockPos> GROUND = SynchedEntityData.defineId(ThornSiren.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Float> HEIGHT = SynchedEntityData.defineId(ThornSiren.class, EntityDataSerializers.FLOAT);
    private boolean nextRing;
    private int castingAt;

    public ThornSiren(EntityType<? extends ThornSiren> type, Level level) { super(type, level); }

    @Override protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(RING, false);
        data.define(GROUND, BlockPos.ZERO);
        data.define(HEIGHT, 0f);
    }
    public boolean casting() { return action() == Action.CAST; }
    public boolean ring() { return casting() && entityData.get(RING); }
    public Vec3 center() { return entityData.get(GROUND).getBottomCenter().add(0, entityData.get(HEIGHT), 0); }

    @Override public boolean hurt(DamageSource source, float amount) {
        if (!(level() instanceof ServerLevel) || !super.hurt(source, amount)) return false;
        if (source.getEntity() instanceof LivingEntity attacker && close(attacker)) onSilkSwap();
        return true;
    }

    @Override public void onSilkSwap() {
        if (!(level() instanceof ServerLevel level) || !isAlive() || !casting()) return;
        action(Action.INTERRUPT, 16, "interrupt");
        cooldown = 32;
        level.sendParticles(SILK, getX(), getY(.75), getZ(), 22, .43, .4, .43, .08);
    }

    private boolean close(LivingEntity e) {
        return distanceToSqr(e) <= CLOSE * CLOSE && canAttack(e) && hasLineOfSight(e);
    }

    @Override void fight(ServerLevel level, LivingEntity target) {
        if (cooldown > 0) cooldown--;
        if (action() == Action.INTERRUPT) {
            if (--remaining == 0) action(Action.IDLE, 0, null);
            return;
        }
        if (casting()) {
            if (target == null || target.getId() != castingAt || !hasLineOfSight(target) || close(target)
                    || !level.getEntitiesOfClass(Player.class, getBoundingBox().inflate(CLOSE), this::close).isEmpty()) {
                onSilkSwap();
                return;
            }
            getLookControl().setLookAt(target, 40, 30);
            if (--remaining > 0) return;
            nextRing = !ring();
            if (ring()) snare(level, target);
            else {
                PerfumeBolt.fire(level, this, target);
                ModSounds.garden(this, "siren_shot");
            }
            action(Action.IDLE, 0, null);
            cooldown = 34;
            return;
        }
        if (target == null) { getNavigation().stop(); return; }
        getLookControl().setLookAt(target, 40, 30);
        double range = distanceToSqr(target);
        if (range > 18 * 18 || !hasLineOfSight(target)) {
            if (tickCount % 8 == 0) getNavigation().moveTo(target, 1);
        } else if (range < 4 * 4) {
            if (tickCount % 6 == 0) {
                var away = position().subtract(target.position()).multiply(1, 0, 1).normalize();
                var dest = position().add(away.scale(5));
                getNavigation().moveTo(dest.x, dest.y, dest.z, 1.15);
            }
        } else if (cooldown == 0) {
            castingAt = target.getId();
            entityData.set(RING, nextRing && lockGround(level, target));
            action(Action.CAST, CAST, "siren_cast");
        } else if (range > 12 * 12 && tickCount % 8 == 0) getNavigation().moveTo(target, .85);
        else if (range <= 12 * 12) getNavigation().stop();
    }

    // Snap once to the top face, including slabs. A moving target never drags the danger zone.
    private boolean lockGround(ServerLevel level, LivingEntity target) {
        Vec3 from = target.blockPosition().getBottomCenter().add(0, .95, 0);
        var hit = level.clip(new ClipContext(from, from.add(0, -6, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (hit.getType() == HitResult.Type.MISS) return false;
        BlockPos ground = BlockPos.containing(hit.getLocation());
        entityData.set(GROUND, ground);
        entityData.set(HEIGHT, (float)(hit.getLocation().y - ground.getY()));
        return true;
    }

    private void snare(ServerLevel level, LivingEntity target) {
        Vec3 at = center();
        ModSounds.garden(level, BlockPos.containing(at), "snare");
        for (int i = 0; i < 20; i++) {
            double angle = Math.TAU * i / 20;
            level.sendParticles(i % 2 == 0 ? ROSE : SILK, at.x + RADIUS * Math.cos(angle), at.y + .45,
                    at.z + RADIUS * Math.sin(angle), 4, .06, .32, .06, .035);
        }
        for (var victim : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(RADIUS, 1.5, RADIUS),
                e -> (e == target || e instanceof Player) && canAttack(e))) {
            Vec3 d = victim.position().subtract(at);
            if (d.horizontalDistanceSqr() > RADIUS * RADIUS || Math.abs(d.y) > 1.5 || !hasLineOfSight(victim)) continue;
            if (level.clip(new ClipContext(at.add(0, .3, 0), victim.getBoundingBox().getCenter(),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() != HitResult.Type.MISS) continue;
            if (victim.hurt(damageSources().mobAttack(this), damage()))
                victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50, 3), this);
        }
    }
}
