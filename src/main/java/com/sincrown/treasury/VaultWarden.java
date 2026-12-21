package com.sincrown.treasury;

import com.sincrown.greed.GreedCombat;
import com.sincrown.greed.GreedStat;
import com.sincrown.registry.ModSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class VaultWarden extends TreasuryNative {
    private boolean bash;
    private long brokenUntil;

    public VaultWarden(EntityType<? extends VaultWarden> type, Level level) { super(type, level); }

    @Override public double points(GreedStat stat, int tier) {
        return switch (stat) { case GUARD, LIFE, MIGHT -> tier; default -> 0; };
    }
    @Override public String echoSkill(boolean rotate) { return "midas_touch"; }

    public boolean broken() { return level().getGameTime() < brokenUntil; }
    public void checkArmor() { if (getAttributeValue(Attributes.ARMOR) < 10) fracture(); }
    public void fracture() {
        if (!(level() instanceof ServerLevel) || !isAlive() || broken()) return;
        brokenUntil = level().getGameTime() + 60;
        spawnAtLocation(new ItemStack(Items.GOLD_NUGGET, 2));
        playSound(ModSounds.WARDEN_LOCK.get(), 1, 1.2f);
        playSound(SoundEvents.GLASS_BREAK, .54f, 1.35f);
        GreedCombat.ring(this, 1.1, 16);
    }

    @Override public boolean hurt(DamageSource source, float amount) {
        if (level() instanceof ServerLevel && amount > 0 && !isInvulnerableTo(source)) {
            Vec3 from = source.getSourcePosition();
            double facing = from == null ? 0 : Vec3.directionFromRotation(0, getYRot())
                    .dot(from.subtract(position()).multiply(1, 0, 1).normalize());
            checkArmor();
            if (facing < -.25 && source.getEntity() != null) fracture();
            if (broken()) amount *= 1.25f;
            else if (facing > .25 && !source.is(DamageTypeTags.BYPASSES_ARMOR)) {
                amount *= .25f;
                if (invulnerableTime <= 10) playSound(SoundEvents.SHIELD_BLOCK, .72f, .7f);
            }
        }
        return super.hurt(source, amount);
    }

    @Override public boolean doHurtTarget(Entity target) {
        if (!(level() instanceof ServerLevel world)) return false;
        boolean hit = super.doHurtTarget(target);
        if (bash) {
            animate("shield_lock", ModSounds.WARDEN_LOCK.get());
            if (hit && target instanceof LivingEntity victim) victim.knockback(1.55, getX()-victim.getX(), getZ()-victim.getZ());
        } else {
            animate("vault_slam", ModSounds.WARDEN_SLAM.get());
            GreedCombat.ring(this, 3.5, 32);
            for (var p : world.getEntitiesOfClass(Player.class, getBoundingBox().inflate(3.5),
                    e -> e != target && canAttack(e) && distanceToSqr(e) <= 12.25 && hasLineOfSight(e)
                            && getLookAngle().dot(e.position().subtract(position())) > 0)) {
                p.hurt(damageSources().mobAttack(this), (float)getAttributeValue(Attributes.ATTACK_DAMAGE));
            }
        }
        bash = !bash;
        return hit;
    }
    @Override protected SoundEvent getAmbientSound() { return ModSounds.WARDEN_IDLE.get(); }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return ModSounds.WARDEN_HURT.get(); }
    @Override protected SoundEvent getDeathSound() { return ModSounds.WARDEN_DEATH.get(); }
}
