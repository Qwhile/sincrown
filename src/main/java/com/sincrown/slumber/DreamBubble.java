package com.sincrown.slumber;

import com.sincrown.registry.ModSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;

/** Short-lived, unsaved projectiles. The server alone steers and resolves collisions. */
public final class DreamBubble extends Projectile {
    private static final double SPEED = .115;
    private LivingEntity target;
    private Vec3 lastTarget;
    private float damage;

    public DreamBubble(EntityType<? extends DreamBubble> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder data) {}

    static void volley(ServerLevel level, VeilDreamweaver owner, LivingEntity target) {
        volley(level, owner, target, owner.getBoundingBox().getCenter(), owner.damage(), 3);
    }

    static void volley(ServerLevel level, LivingEntity owner, LivingEntity target, Vec3 origin, float damage, int spread) {
        Vec3 forward = target.getBoundingBox().getCenter().subtract(origin).normalize();
        for (int i = -spread; i <= spread; i++) {
            var bubble = new DreamBubble(SlumberMob.BUBBLE.get(), level);
            bubble.setOwner(owner);
            bubble.setPos(origin);
            bubble.target = target;
            bubble.lastTarget = target.position();
            bubble.damage = damage;
            var ray = forward.yRot((float)(i * .32)).add(0, (i % 2) * .19, 0);
            bubble.setDeltaMovement(ray.normalize().scale(SPEED));
            level.addFreshEntity(bubble);
        }
    }

    @Override public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) return;
        if (tickCount >= 200 || !(getOwner() instanceof LivingEntity owner) || !owner.isAlive() || owner.level() != level) {
            discard();
            return;
        }
        if (owner instanceof Belphegor boss && boss.paused()) { discard(); return; }
        // A blink breaks the lock permanently; the bubble coasts along its last heading.
        if (target != null) {
            if (!target.isAlive() || target.level() != level || !owner.canAttack(target)
                    || target.position().distanceToSqr(lastTarget) >= 1) target = null;
            else {
                lastTarget = target.position();
                Vec3 aim = target.getBoundingBox().getCenter().subtract(position()).normalize().scale(SPEED);
                setDeltaMovement(getDeltaMovement().lerp(aim, .075).normalize().scale(SPEED));
            }
        }
        var hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
        if (hit.getType() != HitResult.Type.MISS && !EventHooks.onProjectileImpact(this, hit)) hitTargetOrDeflectSelf(hit);
        if (!isRemoved()) setPos(position().add(getDeltaMovement()));
    }

    @Override protected boolean canHitEntity(Entity entity) {
        return entity instanceof LivingEntity victim && !(entity instanceof SlumberMob)
                && !(entity instanceof DreamLink) && !(entity instanceof Belphegor)
                && getOwner() instanceof LivingEntity owner && owner.canAttack(victim) && super.canHitEntity(entity);
    }
    @Override protected void onHit(HitResult result) {
        if (!(level() instanceof ServerLevel level)) return;
        super.onHit(result);
        if (result instanceof EntityHitResult hit && getOwner() instanceof LivingEntity owner)
            hit.getEntity().hurt(damageSources().mobProjectile(this, owner), damage);
        var at = result.getLocation();
        level.sendParticles(ParticleTypes.BUBBLE_POP, at.x, at.y, at.z, 10, .22, .22, .22, .04);
        ModSounds.slumber(this, "bubble_pop");
        discard();
    }
}
