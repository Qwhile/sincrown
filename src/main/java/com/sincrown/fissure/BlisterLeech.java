package com.sincrown.fissure;

import com.sincrown.registry.ModSounds;
import com.sincrown.wrath.WrathState;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

public final class BlisterLeech extends FissureMob {
    private int charge, cooldown;

    public BlisterLeech(EntityType<? extends BlisterLeech> type, Level level) { super(type, level); }

    @Override public WrathState.Power innatePower() {
        return new WrathState.Power(.8f * (1 - getHealth() / getMaxHealth()), 0);
    }

    int interval() { return 64 - Math.round(40 * effectivePower().attack()); }

    @Override void fight(ServerLevel level, LivingEntity target) {
        if (cooldown > 0) cooldown--;
        if (target == null || !target.isAlive() || target.level() != level || !canAttack(target)) {
            charge = 0;
            return;
        }
        getLookControl().setLookAt(target, 40, 30);
        if (charge > 0) {
            level.sendParticles(ParticleTypes.LAVA, getX(), getY(.9), getZ(), 1, .2, .12, .2, 0);
            if (--charge == 0) {
                setHealth(Math.max(1, getHealth() * .9f));
                BoilingBlood.fire(level, this, target, damage());
                cooldown = interval();
                playSound(SoundEvents.SLIME_JUMP, .9f, .66f);
            }
        } else if (distanceToSqr(target) > 225 || !hasLineOfSight(target)) {
            if (tickCount % 8 == 0) getNavigation().moveTo(target, 1.1);
        } else {
            getNavigation().stop();
            if (cooldown == 0) {
                charge = 14;
                animate("blister_spit", ModSounds.LEECH_SPIT.get());
            }
        }
    }

    @Override protected void tickDeath() {
        if (level() instanceof ServerLevel level) {
            if (deathTime == 0) animate("rupture_swell", SoundEvents.WARDEN_HEARTBEAT);
            if (deathTime < 11) level.sendParticles(ParticleTypes.FLAME, getX(), getY(.6), getZ(), 6, .6, .3, .6, .025);
            if (deathTime == 11) {
                level.sendParticles(ParticleTypes.LAVA, getX(), getY(.6), getZ(), 50, 1.1, .5, 1.1, .06);
                playSound(ModSounds.LEECH_BURST.get(), 1.2f, 1);
                playSound(SoundEvents.SLIME_SQUISH, .7f, .55f);
                for (var victim : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(3),
                        e -> BoilingBlood.vulnerable(this, e) && distanceToSqr(e) <= 9 && hasLineOfSight(e)))
                    victim.hurt(damageSources().mobAttack(this), damage());
            }
        }
        super.tickDeath();
    }

    @Override protected SoundEvent getAmbientSound() { return ModSounds.LEECH_IDLE.get(); }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return ModSounds.LEECH_HURT.get(); }
}
