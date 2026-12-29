package com.sincrown.firmament;

import net.minecraft.server.level.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class CrownCantor extends FirmamentMob {
    private Vec3 anchor;
    public CrownCantor(EntityType<? extends CrownCantor> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }
    @Override public boolean hurt(DamageSource source, float amount) {
        if (!super.hurt(source,amount)) return false;
        if (source.getEntity() instanceof LivingEntity attacker && distanceToSqr(attacker)<=9) interrupt();
        return true;
    }
    public void interrupt() {
        if (!(level() instanceof ServerLevel level) || action()!=Action.CAST) return;
        action(Action.IDLE,0,"burst");
        level.sendParticles(VIOLET,getX(),getY(.5),getZ(),90,1.8,1,1.8,.15);
        for (var mob : level.getEntitiesOfClass(Mob.class,getBoundingBox().inflate(7),
                m -> m!=this && m instanceof Enemy && m.isAlive() && distanceToSqr(m)<=49))
            mob.hurt(damageSources().mobAttack(this),damage()*4);
        if (isAlive()) kill();
    }
    @Override void fight(ServerLevel level, LivingEntity target) {
        if (action()==Action.CAST && position().distanceToSqr(anchor)>.36) { interrupt(); return; }
        if (tickCount%60==0) for (var m : level.getEntitiesOfClass(Mob.class,getBoundingBox().inflate(10),
                e -> e!=this && e instanceof Enemy && distanceToSqr(e)<=100 && hasLineOfSight(e)))
            m.addEffect(new MobEffectInstance(MobEffects.ABSORPTION,80,1));
        if (remaining>0) {
            if (--remaining>0) return;
            if (action()==Action.CAST && target!=null && hasLineOfSight(target) && distanceToSqr(target)<=400) {
                var beam=target.getEyePosition().subtract(getEyePosition());
                int count=(int)Math.ceil(beam.length()*5);
                for (int i=0;i<count;i++) {
                    var v=getEyePosition().add(beam.scale((double)i/count));
                    level.sendParticles(PALE,v.x,v.y,v.z,2,.03,.03,.03,0);
                }
                action(Action.FIRE,6,"ray");
                target.hurt(damageSources().mobAttack(this),damage());
            } else { action(Action.IDLE,0,null); cooldown=44; }
            return;
        }
        if (target==null) return;
        getLookControl().setLookAt(target,30,30);
        var delta=target.position().add(0,1.3,0).subtract(position());
        setDeltaMovement(delta.normalize().scale(delta.horizontalDistance()>10 ? .18 : 0)
                .add(0,Math.clamp(delta.y*.08,-.1,.1),0));
        if (cooldown>0) cooldown--;
        else if (distanceToSqr(target)<=256 && hasLineOfSight(target)) {
            anchor=position();
            setDeltaMovement(Vec3.ZERO);
            action(Action.CAST,20,"chant");
        }
    }
}
