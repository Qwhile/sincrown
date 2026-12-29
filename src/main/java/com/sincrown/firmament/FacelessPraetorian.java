package com.sincrown.firmament;

import net.minecraft.server.level.*;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class FacelessPraetorian extends FirmamentMob {
    private Vec3 direction = Vec3.ZERO;
    private int lastStrike = -100;
    public FacelessPraetorian(EntityType<? extends FacelessPraetorian> type, Level level) { super(type, level); }

    @Override public boolean hurt(DamageSource source, float amount) {
        if (!super.hurt(source, amount)) return false;
        if (level() instanceof ServerLevel && isAlive() && source.getEntity() instanceof ServerPlayer p && canAttack(p)) {
            setTarget(p);
            if (action()==Action.CHARGE && (tickCount-lastStrike<=10 || !source.is(DamageTypes.PLAYER_ATTACK)))
                action(Action.STUN,40,"stun");
            lastStrike = tickCount;
        }
        return true;
    }

    @Override void fight(ServerLevel level, LivingEntity target) {
        if (remaining>0) {
            if (--remaining>0) return;
            if (action()==Action.CHARGE) {
                if (target!=null && distanceToSqr(target)<=16 && hasLineOfSight(target)
                        && direction.dot(target.position().subtract(position()).normalize())>.65
                        && target.hurt(damageSources().mobAttack(this), damage())) action(Action.CLEAVE,10,"cleave");
                else action(Action.STUN,40,"stun");
            } else {
                action(Action.IDLE,0,null);
                cooldown=20;
            }
            return;
        }
        if (target==null) {
            target=level.players().stream().filter(p -> canAttack(p) && distanceToSqr(p)<=36 && hasLineOfSight(p))
                    .min(java.util.Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
            setTarget(target);
            if (target==null) { getNavigation().stop(); return; }
        }
        getLookControl().setLookAt(target,30,30);
        if (cooldown>0) cooldown--;
        if (distanceToSqr(target)>10 || !hasLineOfSight(target)) getNavigation().moveTo(target,1);
        else if (cooldown==0) {
            direction=target.position().subtract(position()).normalize();
            action(Action.CHARGE,24,"charge");
        }
    }
}
