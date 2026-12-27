package com.sincrown.garden;

import com.sincrown.registry.LustItems;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/** A real interceptable projectile; vanilla handles swept block/entity collisions and deflection. */
public final class PerfumeBolt extends ThrowableItemProjectile {
    private float damage;

    public PerfumeBolt(EntityType<? extends PerfumeBolt> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }

    static void fire(ServerLevel level, ThornSiren owner, LivingEntity target) {
        var shot = new PerfumeBolt(GardenMob.PERFUME.get(), level);
        shot.setOwner(owner);
        shot.setPos(owner.getX(), owner.getY(.68), owner.getZ());
        shot.damage = owner.damage();
        shot.setDeltaMovement(target.getBoundingBox().getCenter().subtract(shot.position()).normalize().scale(.56));
        level.addFreshEntity(shot);
    }

    @Override protected Item getDefaultItem() { return LustItems.PETAL.get(); }
    @Override protected boolean canHitEntity(Entity entity) {
        return entity instanceof LivingEntity victim && getOwner() instanceof LivingEntity owner
                && !(owner instanceof GardenMob && victim instanceof GardenMob) && owner.canAttack(victim)
                && super.canHitEntity(entity);
    }
    @Override public void tick() {
        if (level() instanceof ServerLevel && (tickCount >= 60 || getOwner() == null || !getOwner().isAlive())) {
            discard();
            return;
        }
        super.tick();
        if (!isRemoved() && level() instanceof ServerLevel level)
            level.sendParticles(GardenMob.ROSE, getX(), getY(), getZ(), 2, .08, .08, .08, .01);
    }
    @Override protected void onHit(HitResult result) {
        super.onHit(result);
        if (!(level() instanceof ServerLevel level)) return;
        if (result instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity victim
                && getOwner() instanceof LivingEntity owner && victim.hurt(damageSources().mobProjectile(this, owner), damage))
            victim.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, 0), owner);
        var at = result.getLocation();
        level.sendParticles(GardenMob.SILK, at.x, at.y, at.z, 14, .25, .2, .25, .05);
        discard();
    }
}
