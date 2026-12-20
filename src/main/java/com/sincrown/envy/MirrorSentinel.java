package com.sincrown.envy;

import com.sincrown.registry.ModSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;

public final class MirrorSentinel extends RiftNative {
    private static final String REFLECTED="sincrown:reflected";
    private boolean sweeping;

    public MirrorSentinel(EntityType<? extends MirrorSentinel> type, Level level) { super(type,level); }

    private boolean guards(Vec3 from) {
        return from!=null && getArmorValue()>=10 && !isNoAi() && isAlive()
                && Vec3.directionFromRotation(0,getYRot()).dot(from.subtract(position()).multiply(1,0,1).normalize())>.38;
    }

    static void parry(ProjectileImpactEvent event) {
        var shot=event.getProjectile();
        if (!(shot.level() instanceof ServerLevel) || !(event.getRayTraceResult() instanceof EntityHitResult hit)
                || !(hit.getEntity() instanceof MirrorSentinel guard) || shot.getOwner()==guard
                || shot.getTags().contains(REFLECTED) || !guard.guards(shot.position())) return;
        var owner=shot.getOwner();
        var aim=owner==null ? shot.getDeltaMovement().reverse() : owner.getEyePosition().subtract(shot.position());
        float speed=(float)Math.clamp(shot.getDeltaMovement().length(),.6,2.7);
        // A loyalty trident must still return to the player who threw it.
        if (!shot.deflect(ProjectileDeflection.REVERSE,guard,shot instanceof ThrownTrident ? owner : guard,false)) return;
        shot.shoot(aim.x,aim.y,aim.z,speed,0);
        shot.addTag(REFLECTED);
        shot.hurtMarked=true;
        event.setCanceled(true);
        guard.animate("shield_bash",ModSounds.BASH.get());
        EnvyFx.ring(guard,1,1.3,EnvyFx.FLASH,12);
    }

    @Override public boolean hurt(DamageSource source,float amount) {
        if (level() instanceof ServerLevel && !source.is(EnvyCombat.SHADOW)
                && !source.is(DamageTypeTags.BYPASSES_ARMOR) && guards(source.getSourcePosition())) {
            amount*=.22f;
            if (invulnerableTime<=10) playSound(ModSounds.BASH.get(),.55f,1.22f);
        }
        return super.hurt(source,amount);
    }

    @Override public boolean doHurtTarget(Entity target) {
        if (!(level() instanceof ServerLevel world)) return false;
        boolean hit=super.doHurtTarget(target);
        if (sweeping) {
            animate("halberd_sweep",ModSounds.SWEEP.get());
            for (var p : world.getEntitiesOfClass(Player.class,getBoundingBox().inflate(3.3),
                    other -> other!=target && canAttack(other) && distanceToSqr(other)<=11 && hasLineOfSight(other)
                            && getLookAngle().dot(other.position().subtract(position()).normalize())>-.15)) {
                p.hurt(damageSources().mobAttack(this),(float)getAttributeValue(Attributes.ATTACK_DAMAGE)*.8f);
                EnvyFx.arc(this,p);
            }
        } else {
            animate("shield_bash",ModSounds.BASH.get());
            if (hit && target instanceof LivingEntity victim)
                victim.knockback(1.1,getX()-target.getX(),getZ()-target.getZ());
        }
        sweeping=!sweeping;
        return hit;
    }
    @Override protected SoundEvent getAmbientSound() { return ModSounds.GUARD.get(); }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return ModSounds.ARMOR_HURT.get(); }
    @Override protected SoundEvent getDeathSound() { return ModSounds.ARMOR_DEATH.get(); }
}
