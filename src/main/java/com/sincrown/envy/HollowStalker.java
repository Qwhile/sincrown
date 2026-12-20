package com.sincrown.envy;

import com.sincrown.registry.ModSounds;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

public final class HollowStalker extends RiftNative {
    private UUID watched;
    private boolean ranged;
    private int ready, expires, recovery, lunging;

    public HollowStalker(EntityType<? extends HollowStalker> type, Level level) { super(type,level); }

    static void listen() {
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> {
            if (e.getNewDamage()>0 && e.getSource().is(DamageTypes.PLAYER_ATTACK)
                    && e.getSource().getEntity() instanceof ServerPlayer p && p.isSprinting()) observe(p,false);
        });
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (!e.loadedFromDisk() && e.getLevel() instanceof ServerLevel
                    && (e.getEntity() instanceof AbstractArrow || e.getEntity() instanceof FireworkRocketEntity)
                    && ((Projectile)e.getEntity()).getOwner() instanceof ServerPlayer p) observe(p,true);
        });
    }

    private static void observe(ServerPlayer p, boolean shot) {
        if (p.isSpectator() || p.isCreative() || !p.isAlive()) return;
        for (var mob : p.serverLevel().getEntitiesOfClass(HollowStalker.class,p.getBoundingBox().inflate(22),
                m -> m.isAlive() && !m.isNoAi() && !m.isAlliedTo(p) && m.hasLineOfSight(p))) {
            if (mob.watched==null) mob.ready=mob.tickCount+10;
            mob.watched=p.getUUID();
            mob.ranged=shot;
            mob.expires=mob.tickCount+120;
        }
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (watched==null) return;
        if (tickCount>expires) { watched=null; return; }
        if (tickCount<ready || tickCount<recovery || !(level().getPlayerByUUID(watched) instanceof ServerPlayer p)
                || isAlliedTo(p) || !canAttack(p) || !hasLineOfSight(p) || distanceToSqr(p)>(ranged ? 26*26 : 8*8)) return;
        Vec3 delta=p.getEyePosition().subtract(getEyePosition());
        setTarget(p);
        lookAt(p,180,90);
        getNavigation().stop();
        if (ranged) {
            var arrow=new Arrow(level(),this,new ItemStack(Items.ARROW),null);
            arrow.pickup=AbstractArrow.Pickup.DISALLOWED;
            arrow.setBaseDamage(getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE)*.48);
            arrow.shoot(delta.x,delta.y+delta.horizontalDistance()*.095,delta.z,1.55f,2);
            level().addFreshEntity(arrow);
        } else {
            Vec3 step=delta.multiply(1,0,1).normalize().scale(.94);
            if (!level().noCollision(this,getBoundingBox().move(step))) return;
            setDeltaMovement(step.add(0,.24,0));
            hasImpulse=true;
            lunging=tickCount+12;
        }
        animate("attack_mimic",ModSounds.CLAW.get());
        EnvyFx.ring(this,.64,1.4,EnvyFx.JADE,12);
        recovery=tickCount+52;
        watched=null;
    }

    @Override public boolean doHurtTarget(Entity target) {
        if (!(level() instanceof ServerLevel)) return false;
        if (tickCount>=lunging) animate("attack_mimic",ModSounds.CLAW.get());
        else target.push(getDeltaMovement().x,.18,getDeltaMovement().z);
        return super.doHurtTarget(target);
    }
    @Override protected SoundEvent getAmbientSound() { return ModSounds.WHISPER.get(); }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return ModSounds.HOLLOW_HURT.get(); }
    @Override protected SoundEvent getDeathSound() { return ModSounds.HOLLOW_DEATH.get(); }
}
