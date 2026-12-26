package com.sincrown.banquet;

import com.sincrown.data.SinData;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/** A short-lived ballistic trace belongs to its level, even when the shooter dies. */
public final class AmberAcid {
    private static final Supplier<AttachmentType<List<AmberAcid>>> SHOTS = SinData.TYPES.register("amber_acid",
            () -> AttachmentType.<List<AmberAcid>>builder(() -> new ArrayList<>()).build());
    private final LivingEntity owner;
    private final float damage;
    private Vec3 pos, velocity;
    private int age, pool;
    private boolean splashed;

    private AmberAcid(LivingEntity owner, LivingEntity target, float damage) {
        this.owner = owner;
        this.damage = damage;
        pos = owner.getEyePosition();
        var delta = target.position().add(0, .35, 0).subtract(pos);
        int flight = Math.clamp((int)Math.ceil(delta.length() / .76), 5, 24);
        velocity = delta.scale(1.0 / flight).add(0, .025 * (flight - 1), 0);
    }

    static void pool(ServerLevel level, LivingEntity source, Vec3 center, float damage) {
        var floor = level.clip(new ClipContext(center.add(0,1,0), center.add(0,-3,0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, source));
        if (floor.getType() != HitResult.Type.BLOCK) return;
        var acid = new AmberAcid(source, source, damage);
        acid.pos = floor.getLocation();
        acid.pool = 80;
        level.getData(SHOTS).add(acid);
    }

    static void listen() {
        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Post event) -> {
            if (event.getLevel() instanceof ServerLevel level && level.hasData(SHOTS))
                level.getData(SHOTS).removeIf(shot -> shot.tick(level));
        });
    }

    static void fire(ServerLevel level, LivingEntity source, LivingEntity target, float damage) {
        level.getData(SHOTS).add(new AmberAcid(source, target, damage));
    }

    static boolean vulnerable(LivingEntity owner, LivingEntity e) {
        return e.isAlive() && !e.isSpectator() && !(e instanceof BanquetMob)
                && !(e instanceof StarEaterBeelzebub) && !(e instanceof BanquetLink) && !owner.isAlliedTo(e)
                && (!(e instanceof Player p) || !p.isCreative());
    }

    /** Intercept only airborne shots, never an existing pool. */
    /** Preserve boss projectiles and already splashed ground hazards. */
    public static boolean stasis(net.minecraft.server.level.ServerPlayer p, double radius) {
        var level = p.serverLevel();
        if (!level.hasData(SHOTS)) return false;
        boolean boss = false;
        var it = level.getData(SHOTS).iterator();
        while (it.hasNext()) {
            var shot = it.next();
            if (shot.pool != 0 || shot.splashed || shot.pos.distanceToSqr(p.position()) > radius*radius
                    || !vulnerable(shot.owner, p)) continue;
            if (com.sincrown.sin.SinTargets.isBoss(shot.owner)) boss = true; else it.remove();
        }
        return boss;
    }

    public static int intercept(net.minecraft.server.level.ServerPlayer p, double radius) {
        var level = p.serverLevel();
        if (!level.hasData(SHOTS)) return 0;
        var shots = level.getData(SHOTS);
        int before = shots.size();
        shots.removeIf(s -> s.pool == 0 && !s.splashed && s.pos.distanceToSqr(p.position()) <= radius*radius
                && vulnerable(s.owner, p));
        return before - shots.size();
    }

    private boolean tick(ServerLevel level) {
        if (!level.isLoaded(BlockPos.containing(pos))) return true;
        if (pool > 0) {
            level.sendParticles(ParticleTypes.LANDING_HONEY, pos.x, pos.y + .08, pos.z, 7, .82, .05, .82, .01);
            for (var e : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(pos, 4, .6, 4),
                    e -> vulnerable(owner, e) && e.position().distanceToSqr(pos) <= 4)) {
                e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 22, 1));
                if (pool % 20 == 0) {
                    e.hurt(new net.minecraft.world.damagesource.DamageSource(level.registryAccess()
                            .holderOrThrow(com.sincrown.gluttony.GluttonyDamage.ACID), owner), damage * .25f);
                    if (e instanceof net.minecraft.server.level.ServerPlayer p && !com.sincrown.gluttony.GluttonyState.giant(p))
                        p.getFoodData().setFoodLevel(Math.max(0,p.getFoodData().getFoodLevel()-1));
                }
            }
            return --pool == 0;
        }
        Vec3 next = pos.add(velocity);
        var hit = level.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
        next = hit.getLocation();
        level.sendParticles(ParticleTypes.FALLING_HONEY, pos.x, pos.y, pos.z, 6, .09, .09, .09, .012);
        level.sendParticles(ParticleTypes.DRIPPING_HONEY, pos.x, pos.y, pos.z, 3, .11, .11, .11, .01);
        LivingEntity victim = null;
        if (!splashed) for (var e : level.getEntitiesOfClass(LivingEntity.class, new AABB(pos, next).inflate(.18), e -> vulnerable(owner, e))) {
            var box = e.getBoundingBox().inflate(.16);
            var cut = box.clip(pos, next);
            if (box.contains(pos) || cut.isPresent()) {
                victim = e;
                next = box.contains(pos) ? pos : cut.get();
            }
        }
        pos = next;
        if (victim != null) {
            splashed = true;
            victim.hurt(level.damageSources().mobAttack(owner), damage);
            var floor = level.clip(new ClipContext(pos, pos.add(0, -4, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
            if (floor.getType() == HitResult.Type.BLOCK) {
                pos = floor.getLocation();
                pool = 80;
            } else velocity = Vec3.ZERO;
        } else if (hit.getType() == HitResult.Type.BLOCK) pool = 80;
        velocity = velocity.add(0, -.05, 0);
        return ++age > 60 && pool == 0;
    }
}
