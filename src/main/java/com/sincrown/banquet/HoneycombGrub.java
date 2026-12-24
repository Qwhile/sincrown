package com.sincrown.banquet;

import com.sincrown.registry.ModSounds;
import com.sincrown.gluttony.GluttonyCombat;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

public final class HoneycombGrub extends BanquetMob {
    private int charge, cooldown;

    public HoneycombGrub(EntityType<? extends HoneycombGrub> type, Level level) { super(type, level); }

    @Override public FeastPower innateFeast() {
        return charge > 0 ? new FeastPower(3, 12, 3, 1.18f) : new FeastPower(0, 0, 0, 1);
    }

    @Override void fight(ServerLevel level, LivingEntity target) {
        if (cooldown > 0) cooldown--;
        if (target == null || !target.isAlive() || target.level() != level || !canAttack(target)) {
            charge = 0;
            return;
        }
        getLookControl().setLookAt(target, 40, 30);
        if (charge > 0) {
            level.sendParticles(ParticleTypes.FALLING_HONEY, getX(), getY(.9), getZ(), 1, .2, .12, .2, 0);
            if (--charge == 0) {
                setHealth(Math.max(1, getHealth() * .9f));
                AmberAcid.fire(level, this, target, damage());
                cooldown = 55;
                playSound(SoundEvents.SLIME_JUMP, .9f, .66f);
            }
        } else if (distanceToSqr(target) > 225 || !hasLineOfSight(target)) {
            if (tickCount % 8 == 0) getNavigation().moveTo(target, 1.1);
        } else {
            getNavigation().stop();
            if (cooldown == 0) {
                charge = 14;
                animate("acid_spit", ModSounds.GRUB_SPIT.get());
            }
        }
    }

    @Override protected void tickDeath() {
        if (level() instanceof ServerLevel level && deathTime == 0) {
            animate("honey_burst", ModSounds.GRUB_BURST.get());
            GluttonyCombat.starHoney(level,position());
            level.sendParticles(ParticleTypes.FALLING_HONEY,getX(),getY(.6),getZ(),40,.8,.4,.8,.08);
        }
        super.tickDeath();
    }

    @Override protected SoundEvent getAmbientSound() { return ModSounds.GRUB_IDLE.get(); }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return ModSounds.GRUB_HURT.get(); }
}
