package com.sincrown.fissure;

import com.sincrown.SinCrown;
import com.sincrown.data.SinData;
import com.sincrown.registry.ModSounds;
import com.sincrown.wrath.WrathState;
import java.util.function.Supplier;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.*;

public final class MawStalker extends FissureMob {
    private static final Supplier<AttachmentType<Long>> BLEED = SinData.TYPES.register("maw_bleed",
            () -> AttachmentType.builder(() -> 0L).build());
    private static final AttributeModifier SPEED = new AttributeModifier(SinCrown.id("feral_maw"), .52,
            AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    private long lockedUntil;
    private int combo, pounce, cooldown;
    private boolean bitten;

    public MawStalker(EntityType<? extends MawStalker> type, Level level) { super(type, level); }

    static void listen() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST, (LivingDamageEvent.Pre e) -> {
            if (e.getEntity() instanceof MawStalker m && m.level() instanceof ServerLevel
                    && !e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY))
                e.setNewDamage(e.getNewDamage() * (m.locked() ? 1.5f : 1 - m.effectivePower().guard()));
        });
        bus.addListener(EventPriority.LOWEST, (LivingShieldBlockEvent e) -> {
            if (e.getEntity() instanceof Player p && p.getUseItem().is(Items.SHIELD) && e.getBlocked()
                    && e.getBlockedDamage() > 0 && e.getDamageSource().getDirectEntity() instanceof MawStalker m) m.lockJaw();
        });
        bus.addListener((LivingHealEvent e) -> {
            var entity = e.getEntity();
            if (entity.level() instanceof ServerLevel level && entity.hasData(BLEED)) {
                if (entity.getData(BLEED) > level.getGameTime()) e.setAmount(e.getAmount() * .5f);
                else entity.removeData(BLEED);
            }
        });
    }

    boolean locked() { return lockedUntil > level().getGameTime(); }
    boolean feral() { return getHealth() < getMaxHealth() * .6f && !locked(); }
    @Override public WrathState.Power innatePower() {
        return feral() ? new WrathState.Power(.25f, .3f) : new WrathState.Power(0, 0);
    }

    public void lockJaw() {
        if (!(level() instanceof ServerLevel) || locked() || !isAlive()) return;
        lockedUntil = level().getGameTime() + 40;
        pounce = combo = cooldown = 0;
        getNavigation().stop();
        getAttribute(Attributes.MOVEMENT_SPEED).removeModifier(SPEED.id());
        setDeltaMovement(0, getDeltaMovement().y, 0);
        animate("jaw_lock", ModSounds.MAW_LOCK.get());
    }

    private void bite(LivingEntity victim) {
        if (victim.hurt(damageSources().mobAttack(this), damage()) && !locked() && combo > 0) {
            victim.setData(BLEED, level().getGameTime() + 60);
            ((ServerLevel)level()).sendParticles(ParticleTypes.CRIMSON_SPORE, victim.getX(), victim.getY(.5), victim.getZ(),
                    15, .3, .25, .3, .04);
        }
    }

    @Override void fight(ServerLevel level, LivingEntity target) {
        var speed = getAttribute(Attributes.MOVEMENT_SPEED);
        if (feral() != speed.hasModifier(SPEED.id())) {
            if (feral()) speed.addTransientModifier(SPEED);
            else speed.removeModifier(SPEED.id());
        }
        if (locked()) {
            getNavigation().stop();
            level.sendParticles(ParticleTypes.FLAME, getX(), getY(.6), getZ(), 2, .2, .16, .2, .01);
            return;
        }
        if (cooldown > 0) cooldown--;
        if (target == null || !target.isAlive() || target.level() != level || !canAttack(target)) {
            if (combo > 0) lockJaw();
            return;
        }
        getLookControl().setLookAt(target, 55, 35);
        double range = distanceToSqr(target);
        if (combo == 0 && feral() && range <= 36 && cooldown == 0 && hasLineOfSight(target)) combo = 3;
        if (combo > 0) {
            if (pounce == 0) {
                getNavigation().stop();
                var delta = target.position().subtract(position()).multiply(1, 0, 1);
                var motion = delta.normalize().scale(Math.min(.94, delta.length() * .23));
                setDeltaMovement(motion.x, .32, motion.z);
                animate("feral_pounce", ModSounds.MAW_POUNCE.get());
                bitten = false;
                pounce = 12;
            }
            if (!bitten && range <= 5 && hasLineOfSight(target)) {
                bitten = true;
                bite(target);
                if (locked()) return; // A block or anvil counter interrupted this very bite.
            }
            if (--pounce == 0 && --combo == 0) lockJaw();
        } else if (range <= 4 && hasLineOfSight(target)) {
            getNavigation().stop();
            if (cooldown == 0) {
                cooldown = 24;
                bite(target);
            }
        } else if (tickCount % 6 == 0) getNavigation().moveTo(target, 1.12);
    }

    @Override protected SoundEvent getAmbientSound() { return ModSounds.MAW_IDLE.get(); }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return ModSounds.MAW_HURT.get(); }
    @Override protected SoundEvent getDeathSound() { return ModSounds.MAW_DEATH.get(); }
}
