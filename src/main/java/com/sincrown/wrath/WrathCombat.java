package com.sincrown.wrath;

import com.sincrown.sin.SkillPower;
import com.sincrown.sin.ProcFeed;
import com.sincrown.sin.SinTargets;
import com.sincrown.SinCrown;
import com.sincrown.data.PathProgress;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.SinEngine;
import com.sincrown.sin.CrossSkills;
import com.sincrown.sin.SinPath;
import com.sincrown.sin.SinType;
import java.util.HashSet;
import java.util.List;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import static com.sincrown.registry.WrathItems.*;
import static com.sincrown.wrath.WrathDamage.strike;
import static com.sincrown.wrath.WrathState.*;

public final class WrathCombat {
    public static final ResourceKey<DamageType> PIERCE = ResourceKey.create(Registries.DAMAGE_TYPE, SinCrown.id("wrath_pierce"));
    private static final DustParticleOptions RED = new DustParticleOptions(
            Vec3.fromRGB24(SinPath.get(SinType.WRATH).accent()).toVector3f(), 1.3f);

    public static void register() {
        WrathState.register();
        WrathDamage.register();
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(WrathCombat::tick);
        bus.addListener(WrathCombat::fall);
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) clear(p);
        });
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) clear(p);
        });
    }


    static boolean teammate(ServerPlayer p, ServerPlayer other, double radius) {
        return other != p && other.isAlive() && !other.isSpectator() && p.isAlliedTo(other)
                && p.distanceToSqr(other) <= radius * radius;
    }

    static List<LivingEntity> nearby(ServerPlayer p, double radius, boolean frontal) {
        var facing = Vec3.directionFromRotation(0, p.getYRot());
        return p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(radius),
                e -> e.isAlive() && SinTargets.canTarget(p, e) && p.distanceToSqr(e) <= radius * radius
                        && (!frontal || facing.dot(e.position().subtract(p.position()).multiply(1, 0, 1).normalize()) >= .35)
                        && p.hasLineOfSight(e));
    }

    static void sparks(LivingEntity e) {
        if (e.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.FLAME, e.getX(), e.getY(.55), e.getZ(), 10, .25, .35, .25, .045);
            level.sendParticles(RED, e.getX(), e.getY(.6), e.getZ(), 12, .32, .4, .32, .025);
        }
    }

    static void ring(ServerPlayer p, double radius, boolean arc) {
        int steps = arc ? 32 : 48;
        for (int i = 0; i < steps; i++) {
            double a = Math.toRadians(p.getYRot()) + (arc ? 2.4 * i / steps - 1.2 : 2 * Math.PI * i / steps);
            double x = p.getX() - Math.sin(a) * radius, z = p.getZ() + Math.cos(a) * radius;
            double y = p.getY() + (arc ? .45 + i * .04 : .12);
            p.serverLevel().sendParticles(RED, x, y, z, 2, .08, .08, .08, .01);
            if (i % 2 == 0) p.serverLevel().sendParticles(ParticleTypes.FLAME, x, y, z, 1, 0, .1, 0, .03);
        }
    }

    private static boolean ready(ServerPlayer p) {
        return !p.level().isClientSide && p.server.isSameThread() && p.isAlive() && !p.isRemoved() && !p.isSpectator();
    }

    public static float price(ServerPlayer p, float base) {
        return equipped(p, VAMBRACE) ? base * .8f : base;
    }

    public static float bloodCost(float hp, float price) {
        return Math.max(0f, Math.min(price, hp - 1f));
    }

    public static float wardFactor(float paid, float price) {
        float ratio = price > 0 ? Math.clamp(paid / price, 0f, 1f) : 1f;
        return .6f + .4f * ratio;
    }

    private static void burn(ServerPlayer p, float paid) {
        if (paid > 0) p.setHealth(p.getHealth() - paid);
        var s = of(p);
        if (knows(p, "blood_furnace")) s.boiling = now(p) + 100;
        if (knows(p, "relentless_fury") && (main(p) || p.getData(com.sincrown.data.SinData.PLAYER).carries(SinType.WRATH))) s.enrage(p);
        WrathDamage.flashpoint(p);
    }

    public static Runnable prepare(ServerPlayer p, String action) {
        if (!ready(p) || !knows(p, action)) return null;
        return prepare(p, action, false);
    }

    public static Runnable echo(ServerPlayer p, String action) {
        if (!ready(p) || !WrathEcho.SKILLS.contains(action) || !com.sincrown.envy.EnvyCombat.ownsEcho(p, action)) return null;
        return prepare(p, action, true);
    }

    public static float baseCost(ServerPlayer p, String action) {
        return p.getMaxHealth() * switch (action) {
            case "blood_cleave", "fissure_leap" -> .15f;
            case "crimson_roar" -> .2f;
            case PathProgress.INCARNATE -> .3f;
            default -> 0;
        };
    }

    private static Runnable prepare(ServerPlayer p, String action, boolean echo) {
        float base = baseCost(p, action);
        if (base == 0) return null; // Unknown action, not a zero-payment cast.
        float price = price(p, echo ? base / 2 : base);
        return () -> {
            float paid = bloodCost(p.getHealth(), price);
            burn(p, paid);
            switch (action) {
                case "blood_cleave" -> cleave(p, true, paid);
                case "fissure_leap" -> leap(p);
                case "crimson_roar" -> roar(p, base, wardFactor(paid, price));
                case PathProgress.INCARNATE -> {
                    var s = of(p);
                    s.incarnate = now(p) + 240;
                    s.drained = 0;
                    s.saved = false;
                    WrathDamage.flashpoint(p);
                    ring(p, 3, false);
                    ModSounds.wrath(p, ModSounds.INCARNATE);
                }
            }
            of(p).refresh(p);
        };
    }

    public static boolean arc(ServerPlayer p, ItemStack stack) {
        if (!ready(p) || !stack.is(AXE.get()) || stack != p.getMainHandItem() && stack != p.getOffhandItem()
                || p.getCooldowns().isOnCooldown(AXE.get())) return false;
        int energy = stack.getOrDefault(ENERGY.get(), 0);
        if (energy < 20) return false;
        float paid = bloodCost(p.getHealth(), price(p, p.getMaxHealth() * .1f));
        stack.set(ENERGY.get(), energy - 20);
        p.getCooldowns().addCooldown(AXE.get(), 40);
        burn(p, paid);
        cleave(p, false, paid);
        of(p).refresh(p);
        return true;
    }

    private static void cleave(ServerPlayer p, boolean heavy, float paid) {
        var s = of(p);
        long time = now(p);
        boolean rewardedBurst = false;
        int burst = 0;
        float dealt = 0, pierced = 0;
        float attack = SkillPower.attack(p);
        for (var e : nearby(p, 5.5, true)) {
            var b = s.brands.get(e);
            int count = b == null ? 0 : b.count(time);
            boolean immune = SinTargets.isBoss(e) || e.getAttribute(Attributes.ARMOR) == null;
            float scale = heavy ? active(p, "blood_cleave") : 1;
            float base = SkillPower.cleave(attack, paid) * (heavy ? scale : .8f);
            float before = e.getHealth();
            s.directCleave = 0;
            if (!strike(p, e, base, false, heavy)) continue;
            dealt += Math.min(before, s.directCleave);
            if (heavy && !main(p)) com.sincrown.sin.SinResonanceManager.skill(p, e, SinType.WRATH);
            if (heavy && e.isAlive()) {
                if (e instanceof com.sincrown.fissure.BloodFurnaceBehemoth boss) boss.fracture(p);
                com.sincrown.banquet.BanquetLink.intercept(p, e);
                com.sincrown.slumber.DreamLink.intercept(p, e);
                if (immune) strike(p, e, base * .25f, true);
                else s.melt(p, e);
            }
            if (count > 0) {
                b.stacks = 0;
                burst += count;
                rewardedBurst |= SinTargets.rewards(p, e);
                float hp = e.getHealth();
                strike(p, e, SkillPower.ember(attack, s.incarnate > time) * count * scale, true);
                pierced += hp - e.getHealth();
                sparks(e);
            }
        }
        if (heavy && dealt > 0) WrathDamage.drain(p, dealt);
        if (burst > 0) {
            float hp = p.getHealth();
            if (heavy) leech(p, Math.min(12, burst * (s.incarnate > time ? 4 : 3)) * active(p, "blood_cleave"));
            ProcFeed.emit(p, "detonate", pierced, p.getHealth() - hp);
            if (rewardedBurst && main(p) && time >= s.nextBurst) {
                s.nextBurst = time + 40;
                SinEngine.karma(p, SinType.WRATH, 2, true);
            }
            ModSounds.wrath(p, ModSounds.DETONATE);
        }
        ring(p, 3.8, true);
        ModSounds.wrath(p, heavy ? ModSounds.CLEAVE : ModSounds.ARC);
    }

    private static void roar(ServerPlayer p, float base, float factor) {
        var s = of(p);
        s.grant(p, base * 2.5f * active(p, "crimson_roar") * factor, true);
        var debuff = p.getActiveEffects().stream().map(MobEffectInstance::getEffect)
                .filter(effect -> effect.value().getCategory() == MobEffectCategory.HARMFUL).findFirst();
        debuff.ifPresent(p::removeEffect);
        s.counter = now(p) + 30;
        for (var e : nearby(p, 6, false))
            if (e instanceof com.sincrown.banquet.MawAttendant attendant) attendant.choke();
        s.retaliated = false;
        ring(p, 2, false);
        ModSounds.wrath(p, ModSounds.ROAR);
    }

    static void counter(ServerPlayer p, boolean hostileHit) {
        boolean hit = false;
        float total = 0;
        for (var e : nearby(p, 6, false)) {
            float before = e.getHealth();
            if (e instanceof com.sincrown.banquet.MawAttendant attendant) attendant.choke();
            if (e instanceof com.sincrown.fissure.MawStalker maw) maw.lockJaw();
            if (strike(p, e, SkillPower.roar(SkillPower.attack(p)) * active(p, "crimson_roar"), false)) {
                hit = true;
                total += Math.max(0, before - e.getHealth());
                if (!main(p)) com.sincrown.sin.SinResonanceManager.skill(p, e, SinType.WRATH);
            }
        }
        if (knows(p, "crimson_roar")) SinEngine.update(p, d -> d.update(SinType.WRATH,
                d.paths().get(SinType.WRATH).refund(now(p), 80, "crimson_roar")));
        if (hit) ProcFeed.emit(p, "counter", total);
        if (hit && hostileHit && main(p)) SinEngine.karma(p, SinType.WRATH, 4, true);
        CrossSkills.counter(p);
        ring(p, 6, false);
        ModSounds.wrath(p, ModSounds.ANVIL);
    }

    private static void leap(ServerPlayer p) {
        var s = of(p);
        s.launch = p.position();
        s.airborne = now(p);
        p.fallDistance = 0;
        p.setOnGround(false);
        var look = p.getLookAngle();
        p.setDeltaMovement(look.x * 1.18, Math.clamp(.56 + look.y * .38, .25, .92), look.z * 1.18);
        p.hurtMarked = true;
        sparks(p);
        ModSounds.wrath(p, ModSounds.LEAP);
    }

    private static void fall(LivingFallEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && present(p) && of(p).launch != null && limitLeap(p, of(p))) {
            event.setCanceled(true);
            land(p);
        }
    }

    private static void land(ServerPlayer p) {
        com.sincrown.sin.CombatHud.cast(p, "landing");
        var s = of(p);
        s.launch = null;
        p.fallDistance = 0;
        s.surge = now(p) + 80;
        boolean elite = false;
        for (var e : nearby(p, 4.5, false)) {
            if (!strike(p, e, SkillPower.leap(SkillPower.attack(p)) * active(p, "fissure_leap"), false)) continue;
            if (!main(p)) com.sincrown.sin.SinResonanceManager.skill(p, e, SinType.WRATH);
            if (e.isAlive()) s.brand(p, e, 2);
            elite |= SinTargets.isElite(e);
        }
        if (elite) s.grant(p, 12 * active(p, "fissure_leap"), false);
        CrossSkills.ignite(p, p.position());
        if (knows(p, "scorch_trail")) trail(p, p.position());
        s.refresh(p);
        ring(p, 4.5, false);
        ModSounds.wrath(p, ModSounds.DETONATE);
    }

    // The fall event can precede the next tick. Never move a player back across a teleport or into a wall.
    private static boolean limitLeap(ServerPlayer p, WrathState s) {
        var offset = p.position().subtract(s.launch).multiply(1, 0, 1);
        if (p.isPassenger() || p.getAbilities().flying || p.isFallFlying() || now(p) - s.airborne > 120
                || offset.lengthSqr() > 144) {
            s.launch = null;
            return false;
        }
        if (offset.lengthSqr() > 81) {
            var edge = s.launch.add(offset.normalize().scale(9));
            var box = p.getBoundingBox().expandTowards(edge.x - p.getX(), 0, edge.z - p.getZ());
            if (!p.level().noCollision(p, box)) {
                s.launch = null;
                return false;
            }
            p.teleportTo(edge.x, p.getY(), edge.z);
            p.setDeltaMovement(0, Math.min(0, p.getDeltaMovement().y), 0);
            p.hurtMarked = true;
        }
        return true;
    }

    private static void travel(ServerPlayer p, WrathState s, long time) {
        if (s.launch == null || !limitLeap(p, s)) return;
        if (knows(p, "scorch_trail")) trail(p, p.position());
        if (time > s.airborne && (p.onGround() || p.isInWaterOrBubble() || p.isInLava())) land(p);
    }

    private static void trail(ServerPlayer p, Vec3 point) {
        var s = of(p);
        var hit = p.level().clip(new ClipContext(point.add(0, .35, 0), point.subtract(0, 6, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        if (hit.getType() != HitResult.Type.BLOCK) return;
        var feet = hit.getLocation();
        if (!s.trails.isEmpty() && s.trails.getLast().feet().distanceToSqr(feet) < .36) return;
        s.trails.add(new Trail(feet, now(p) + 80));
    }

    private static void scorch(ServerPlayer p, WrathState s, long time) {
        if (p.onGround() && p.isSprinting() && p.getHealth() < p.getMaxHealth() * .5f && time >= s.nextTrail) {
            trail(p, p.position());
            s.nextTrail = time + 2;
        }
        s.onTrail = false;
        s.trails.removeIf(t -> t.until() <= time);
        if (s.trails.isEmpty()) return;
        var victims = new HashSet<LivingEntity>();
        for (var t : s.trails) {
            var v = t.feet();
            if (time % 5 == 0) CrossSkills.ignite(p, v);
            var area = AABB.ofSize(v, 1.6, 1.2, 1.6);
            if (area.contains(p.position())) s.onTrail = true;
            if (time % 5 == 0) p.serverLevel().sendParticles(ParticleTypes.SMALL_FLAME, v.x, v.y + .1, v.z,
                    2, .22, .05, .22, .005);
            if (time >= s.nextScorch) victims.addAll(p.serverLevel().getEntitiesOfClass(LivingEntity.class, area,
                    e -> e.isAlive() && SinTargets.canTarget(p, e)));
        }
        if (time < s.nextScorch) return;
        s.nextScorch = time + 10;
        for (var e : victims) {
            e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 14));
            e.igniteForSeconds(2);
            strike(p, e, SkillPower.scorch(SkillPower.attack(p)) * passive(p, "scorch_trail"), false);
        }
    }

    private static void tick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !present(p) && !main(p) && !hasBranch(p)) return;
        if (!ready(p)) {
            clear(p);
            return;
        }
        var s = of(p);
        long time = now(p);
        s.expire(p, time);
        if (s.counter != 0 && s.counter <= time) {
            s.counter = 0;
            if (!s.retaliated) for (var ally : p.serverLevel().players()) {
                if (!teammate(p, ally, 8)) continue;
                of(ally).rally = time + 100;
                of(ally).refresh(ally);
                sparks(ally);
            }
        }
        if (s.incarnate != 0 && s.incarnate <= time) {
            s.incarnate = 0;
            if (s.drained > 0) s.grant(p, Math.min(16, s.drained), false);
            s.drained = 0;
            sparks(p);
        }
        travel(p, s, time);
        if (knows(p, "scorch_trail")) scorch(p, s, time);
        if (!main(p) && !hasBranch(p) && s.launch == null && s.surge <= time && s.counter <= time && s.brands.isEmpty()
                && s.rally <= time && s.shield(time) == 0) clear(p);
        else s.refresh(p);
    }
}
