package com.sincrown.slumber;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class VeilDreamweaver extends SlumberMob {
    static final int CAST = 24, RELEASE = 15;
    private int cast, cooldown;

    public VeilDreamweaver(EntityType<? extends VeilDreamweaver> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }
    @Override protected void registerGoals() {
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    @Override void fight(ServerLevel level, LivingEntity target) {
        if (cooldown > 0) cooldown--;
        double bob = .018 * Math.sin((tickCount + getId()) * .09);
        if (target == null) {
            if (cast > 0) { cast = 0; action(Action.IDLE, null); }
            setDeltaMovement(0, level.noCollision(this, getBoundingBox().move(0, -.85, 0)) ? bob : .04, 0);
            return;
        }
        getLookControl().setLookAt(target, 35, 30);
        Vec3 offset = target.position().subtract(position());
        double range = offset.horizontalDistance();
        Vec3 drift = offset.multiply(1, 0, 1).normalize().scale(Math.clamp((range - 9) * .025, -.06, .085));
        setDeltaMovement(drift.add(0, Math.clamp((offset.y + 1.25) * .05, -.065, .065) + bob, 0));
        if (distanceToSqr(target) > 18 * 18 || !hasLineOfSight(target)) {
            if (cast > 0) { cast = 0; action(Action.IDLE, null); }
            return;
        }
        if (cast > 0) {
            level.sendParticles(ParticleTypes.SNOWFLAKE, getX(), getY(.65), getZ(), 2, .45, .25, .45, .02);
            if (--cast == CAST - RELEASE) {
                DreamBubble.volley(level, this, target);
                cooldown = 55;
            }
            if (cast == 0) action(Action.IDLE, null);
        } else if (cooldown == 0) {
            cast = CAST;
            action(Action.CAST, "weaver_cast");
        }
    }
}
