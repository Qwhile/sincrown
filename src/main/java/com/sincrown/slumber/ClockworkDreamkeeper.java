package com.sincrown.slumber;

import com.sincrown.sloth.SlothDamage;
import com.sincrown.sloth.SlothInput;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** No wandering or proximity goals: only an actual hit wakes a keeper. */
public final class ClockworkDreamkeeper extends SlumberMob {
    static final int WINDUP = 24, SLAM = 16, IMPACT = 5, EXPOSED = 30;
    private int remaining;
    private Vec3 aim = Vec3.ZERO;

    public ClockworkDreamkeeper(EntityType<? extends ClockworkDreamkeeper> type, Level level) { super(type, level); }

    private static boolean quick(DamageSource source) {
        if (!(source.getDirectEntity() instanceof ServerPlayer player)) return false;
        // Vanilla resets the swing timer before hurt(); use the live weapon speed instead.
        return source.is(DamageTypes.PLAYER_ATTACK) && player.getAttributeValue(Attributes.ATTACK_SPEED) >= 1.5
                || source.is(SlothDamage.PRESSURE) && SlothInput.tappingSlump(player);
    }

    @Override public boolean hurt(DamageSource source, float amount) {
        if (!(level() instanceof ServerLevel level)) return false;
        if (!super.hurt(source, action() == Action.STAGGER ? amount * 1.6f : amount)) return false;
        if (isAlive() && source.getEntity() instanceof LivingEntity attacker && canAttack(attacker)) {
            if (getTarget() == null) setTarget(attacker);
            if (action() == Action.WINDUP && quick(source)) {
                remaining = EXPOSED;
                action(Action.STAGGER, "keeper_break");
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY(.6), getZ(), 24, .45, .35, .45, .12);
            }
        }
        return true;
    }

    @Override void fight(ServerLevel level, LivingEntity target) {
        if (action() == Action.STAGGER || action() == Action.SLAM) {
            remaining--;
            if (action() == Action.SLAM && remaining == SLAM - IMPACT) slam(level, target);
            if (remaining == 0) action(Action.IDLE, null);
            return;
        }
        if (target == null) {
            getNavigation().stop();
            if (action() == Action.WINDUP) action(Action.IDLE, null);
            return;
        }
        if (action() == Action.WINDUP) {
            if (remaining % 4 == 0) level.sendParticles(ParticleTypes.WAX_ON, getX(), getY(.7), getZ(), 5, .45, .3, .45, .02);
            if (--remaining > 0) return;
            remaining = SLAM;
            action(Action.SLAM, "keeper_slam");
            return;
        }
        getLookControl().setLookAt(target, 45, 30);
        if (distanceToSqr(target) <= 12.25 && hasLineOfSight(target)) {
            getNavigation().stop();
            aim = direction(target);
            setYRot((float)Math.toDegrees(Math.atan2(-aim.x, aim.z)));
            setYBodyRot(getYRot());
            setYHeadRot(getYRot());
            remaining = WINDUP;
            action(Action.WINDUP, "keeper_wind");
        } else if (tickCount % 8 == 0) getNavigation().moveTo(target, 1);
    }

    private void slam(ServerLevel level, LivingEntity target) {
        var center = position().add(aim.scale(1.8));
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, center.x, center.y + .8, center.z, 3, .35, .15, .35, 0);
        if (target != null && distanceToSqr(target) <= 16 && hasLineOfSight(target) && aim.dot(direction(target)) >= .35
                && target.hurt(damageSources().mobAttack(this), damage()))
            target.knockback(1.2, getX() - target.getX(), getZ() - target.getZ());
    }

    private Vec3 direction(LivingEntity target) {
        return target.position().subtract(position()).multiply(1, 0, 1).normalize();
    }
}
