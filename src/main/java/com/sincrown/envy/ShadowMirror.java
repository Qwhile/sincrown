package com.sincrown.envy;

import com.sincrown.sin.SkillPower;
import com.sincrown.sin.ProcFeed;
import static com.sincrown.envy.EnvyCombat.*;
import static com.sincrown.envy.EnvyState.of;

import com.sincrown.registry.ModSounds;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class ShadowMirror extends MirrorMob {
    private UUID owner;
    private boolean broken;
    private long swapReady, slashReady;

    public ShadowMirror(EntityType<? extends ShadowMirror> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    ServerPlayer owner() {
        return owner != null && level().getPlayerByUUID(owner) instanceof ServerPlayer p ? p : null;
    }

    private static boolean safe(LivingEntity actor, Vec3 dest) {
        var level = actor.level();
        var pos = BlockPos.containing(dest);
        var box = actor.getBoundingBox().move(dest.subtract(actor.position()));
        return level.isLoaded(pos) && level.getWorldBorder().isWithinBounds(box)
                && level.noCollision(actor, box) && !level.containsAnyLiquid(box)
                && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), net.minecraft.core.Direction.UP)
                && !level.getBlockState(pos).is(net.minecraft.tags.BlockTags.FIRE);
    }

    static Runnable prepare(ServerPlayer p) {
        if (p.isPassenger() || p.isSleeping()) return null;
        var level = p.serverLevel();
        var direction = Vec3.directionFromRotation(0, p.getYRot());
        for (int i = 4; i >= 1; i--) {
            var ahead = p.position().add(direction.scale(i));
            for (int dy : new int[]{0, 1, -1}) {
                var pos = Vec3.atBottomCenterOf(BlockPos.containing(ahead).offset(0, dy, 0));
                if (!safe(p, pos)) continue;
                var m = new ShadowMirror(MIRROR.get(), level);
                m.owner = p.getUUID();
                m.moveTo(pos.x, pos.y, pos.z, p.getYRot(), 0);
                if (!p.hasLineOfSight(m)) continue;
                return () -> {
                    of(p).mirror = m.getUUID();
                    of(p).mirrorUntil = now(p) + Math.round(160 * active(p, "envy_phantom"));
                    m.swapReady = now(p) + 5;
                    level.addFreshEntity(m);
                    EnvyFx.arc(p, m);
                    ModSounds.envy(m, ModSounds.SWAP);
                };
            }
        }
        return null;
    }

    boolean swap(ServerPlayer p) {
        if (now(p) < swapReady || p.isPassenger() || p.isSleeping() || distanceToSqr(p) > 24*24
                || !safe(p, position()) || !safe(this, p.position())) return false;
        var previous = p.position();
        EnvyFx.arc(this, p);
        p.teleportTo(getX(), getY(), getZ());
        p.fallDistance = 0;
        moveTo(previous.x, previous.y, previous.z);
        getNavigation().stop();
        swapReady = now(p) + 24;
        ModSounds.envy(p, ModSounds.SWAP);
        return true;
    }

    void slash(LivingEntity target) {
        var p = owner();
        if (p == null || !hostile(p, target)) return;
        getLookControl().setLookAt(target);
        getNavigation().moveTo(target, 1.3);
        if (now(p) < slashReady || distanceToSqr(target) > 100 || !hasLineOfSight(target)) return;
        slashReady = now(p) + 20;
        triggerAnim("body", "slash");
        EnvyFx.arc(this, target);
        var pull = position().subtract(target.position()).normalize().scale(.36);
        target.push(pull.x, .08, pull.z);
        if (target instanceof Mob mob) mob.setTarget(this);
        of(p).echoes.add(new EnvyState.Echo(target.getUUID(), now(p)+1, SkillPower.mirror(SkillPower.attack(p)) * active(p, "envy_phantom"), false, false));
    }

    @Override public boolean hurt(DamageSource source, float amount) {
        if (source.getEntity() instanceof ServerPlayer) return false;
        return super.hurt(source, amount);
    }

    // Owner attacks must pass through the decoy to the marked foe behind it.
    @Override public boolean isPickable() { return false; }

    @Override public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel) || broken) return;
        var p = owner();
        if (p == null || !p.isAlive() || !getUUID().equals(of(p).mirror) || !knows(p, "envy_phantom")) {
            discard();
            return;
        }
        if (now(p) >= of(p).mirrorUntil || !isAlive()) {
            broken = true;
            of(p).mirror = null;
            of(p).mirrorUntil = 0;
            if (knows(p, "last_reflection")) {
                float damage = SkillPower.reflect(SkillPower.attack(p)) * passive(p, "last_reflection");
                splash(p, this, 3, damage);
                ProcFeed.emit(p, "mirror", damage);
                refund(p, Math.round(100 * passive(p, "last_reflection")),  "envy_phantom");
            } else {
                EnvyFx.shatter(this);
                ModSounds.envy(this, ModSounds.SHATTER);
            }
            discard();
        } else if (tickCount % 8 == 0) EnvyFx.ring(this, .42, .2, EnvyFx.ABYSS, 6);
    }
}
