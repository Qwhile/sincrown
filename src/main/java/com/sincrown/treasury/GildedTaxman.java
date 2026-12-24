package com.sincrown.treasury;

import com.sincrown.greed.GreedStat;
import com.sincrown.greed.GreedState;
import com.sincrown.registry.ModSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.SpectralArrow;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

public final class GildedTaxman extends TreasuryNative {
    private static final String RECEIPT = "sincrown:tax_cast";
    private int cooldown, charge;

    public GildedTaxman(EntityType<? extends GildedTaxman> type, Level level) { super(type, level); }

    @Override public double points(GreedStat stat, int tier) {
        return switch (stat) { case HASTE, MINING, MIGHT -> tier; default -> 0; };
    }
    @Override public String echoSkill(boolean rotate) { return rotate ? "hoard_vortex" : "plunder_hand"; }

    static void listen() {
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post event) -> {
            if (!(event.getEntity().level() instanceof ServerLevel level)
                    || (event.getNewDamage() <= 0 && event.getReduction(DamageContainer.Reduction.ABSORPTION) <= 0)
                    || !(event.getSource().getDirectEntity() instanceof SpectralArrow shot) || !shot.getTags().contains(RECEIPT)
                    || !(shot.getOwner() instanceof GildedTaxman taxman) || !taxman.isAlive() || taxman.isAlliedTo(event.getEntity())) return;
            shot.removeTag(RECEIPT);
            taxman.setAbsorptionAmount(22);
            taxman.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 60));
            if (event.getEntity() instanceof ServerPlayer p) GreedState.tax(p);
            level.sendParticles(ParticleTypes.GLOW, taxman.getX(), taxman.getY(.6), taxman.getZ(), 18, .38, .52, .38, .05);
        });
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        var target = getTarget();
        if (target == null || !canAttack(target) || !hasLineOfSight(target) || distanceToSqr(target) > 22 * 22) {
            charge = 0;
            return;
        }
        if (tickCount < cooldown) return;
        if (charge == 0) {
            charge = tickCount + 10;
            animate("tax_cast", ModSounds.TAX_CAST.get());
        }
        getNavigation().stop();
        lookAt(target, 180, 90);
        ((ServerLevel)level()).sendParticles(ParticleTypes.GLOW, getX(), getEyeY(), getZ(), 3, .25, .2, .25, .02);
        if (tickCount < charge) return;
        charge = 0;
        cooldown = tickCount + 66;
        var shot = new SpectralArrow(level(), this, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SPECTRAL_ARROW), null);
        shot.addTag(RECEIPT);
        shot.pickup = AbstractArrow.Pickup.DISALLOWED;
        shot.setBaseDamage(getAttributeValue(Attributes.ATTACK_DAMAGE) / 2.35);
        var delta = target.getBoundingBox().getCenter().subtract(shot.position());
        shot.shoot(delta.x, delta.y + delta.horizontalDistance() * .048, delta.z, 2.35f, .65f);
        level().addFreshEntity(shot);
    }

    @Override public boolean doHurtTarget(Entity target) {
        if (!(level() instanceof ServerLevel) || charge != 0) return false;
        animate("hook_swipe", ModSounds.TAX_CAST.get());
        if (!super.doHurtTarget(target)) return false;
        var pull = position().subtract(target.position()).normalize().scale(.45);
        target.push(pull.x, .12, pull.z);
        return true;
    }
    @Override protected SoundEvent getAmbientSound() { return ModSounds.TAX_IDLE.get(); }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return ModSounds.TAX_HURT.get(); }
    @Override protected SoundEvent getDeathSound() { return ModSounds.TAX_DEATH.get(); }
}
