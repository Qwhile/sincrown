package com.sincrown.gluttony;

import com.sincrown.data.SinData;
import com.sincrown.fissure.BoilingBlood;
import com.sincrown.registry.GluttonyItems;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.*;
import java.util.*;
import java.util.function.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.*;
import static com.sincrown.gluttony.GluttonyState.*;
import static com.sincrown.sin.SinType.GLUTTONY;

public final class GluttonyCombat {
    public record AcidPool(UUID owner, Vec3 center, long until, float damage) {}
    private record Orb(UUID owner, Vec3 center, long until, boolean fruit, boolean rich, float factor) {}
    private static final Supplier<AttachmentType<List<AcidPool>>> POOLS = SinData.TYPES.register("maw_acid_pools",
            () -> AttachmentType.<List<AcidPool>>builder(() -> new ArrayList<>()).build());
    private static final Supplier<AttachmentType<List<Orb>>> ORBS = SinData.TYPES.register("maw_orbs",
            () -> AttachmentType.<List<Orb>>builder(() -> new ArrayList<>()).build());
    private static final List<ToIntBiFunction<ServerPlayer, Double>> INTERCEPTORS = new ArrayList<>();
    public static void addInterceptor(ToIntBiFunction<ServerPlayer, Double> hook) { INTERCEPTORS.add(hook); }
    public static void register() {
        GluttonyState.register();
        GluttonyDamage.register();
        GluttonyMassImpact.register();
        addInterceptor(BoilingBlood::intercept);
        var bus = NeoForge.EVENT_BUS;
        bus.addListener((PlayerTickEvent.Post e) -> {
            if (e.getEntity() instanceof ServerPlayer p && p.isAlive() && !p.isSpectator()) GluttonyState.tick(p);
        });
        bus.addListener((LevelTickEvent.Post e) -> {
            if (e.getLevel() instanceof ServerLevel level) tickFields(level);
        });
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) GluttonyState.clear(p);
        });
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) GluttonyState.clear(p);
        });
    }
    static void clear(ServerPlayer p) {
        for (var level : p.server.getAllLevels()) {
            if (level.hasData(POOLS)) level.getData(POOLS).removeIf(a -> p.getUUID().equals(a.owner));
            if (level.hasData(ORBS)) level.getData(ORBS).removeIf(a -> p.getUUID().equals(a.owner));
        }
    }
    public static List<AcidPool> pools(ServerLevel level, Vec3 point, double radius) {
        if (!level.hasData(POOLS)) return List.of();
        return level.getData(POOLS).stream().filter(a -> a.until > level.getGameTime()
                && point.distanceToSqr(a.center) <= radius*radius).toList();
    }
    public static boolean consume(ServerLevel level, AcidPool pool) { return level.getData(POOLS).remove(pool); }
    static List<LivingEntity> enemies(ServerPlayer p, Vec3 center, double radius) {
        return p.serverLevel().getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius),
                e -> e.isAlive() && SinTargets.canTarget(p,e) && e.position().distanceToSqr(center) <= radius*radius);
    }
    private static boolean facing(ServerPlayer p, Vec3 point) {
        return p.getLookAngle().multiply(1,0,1).normalize().dot(point.subtract(p.position()).multiply(1,0,1).normalize()) >= .42;
    }
    public static Runnable prepare(ServerPlayer p, String key) {
        if (key.equals("eclipse_maw")) return () -> {
            eclipse(p);
            ModSounds.maw(p, ModSounds.ECLIPSE);
            pulse(p);
        };
        if (key.equals("acid_belch") && main(p) && mass(p) < 20) return null;
        return () -> cast(p, key, targetScale(p), p.getData(SinData.PLAYER).active(GLUTTONY,key), false);
    }
    public static void echo(ServerPlayer p, String key) { cast(p, key, 1.3f, 1, true); }
    private static void cast(ServerPlayer p, String key, float scale, float factor, boolean echo) {
        float atk = SkillPower.attack(p), reach = SkillPower.reachMult(scale);
        switch (key) {
            case "devour_bite" -> {
                boolean meat = false, rich = false;
                float amount = SkillPower.bite(atk, scale, Math.max(0, p.getMaxHealth()-20))*factor;
                for (var e : enemies(p, p.position(), 4.8*reach)) {
                    if (!facing(p,e.position()) || !p.hasLineOfSight(e)) continue;
                    if (!GluttonyDamage.strike(p,e,amount,false,true,true)) continue;
                    com.sincrown.sin.CrossSkills.jaws(p,e);
                    GluttonyDamage.bite(e);
                    meat |= SinTargets.rewards(p, e);
                    rich |= SinTargets.isElite(e);
                }
                if (meat) {
                    // The bite cushions the first feeding cycle before Bulk takes over.
                    if (!echo && awake(p) && shield(p)<6) shield(p, 6-shield(p));
                    if (awake(p) && !echo) GluttonyFood.meat(p,rich); else p.heal(3*factor);
                    if (rich && !echo) GluttonyFood.award(p,8);
                }
                ModSounds.maw(p,ModSounds.MAW_BITE);
            }
            case "titan_stomp" -> {
                double r = 4.5*reach;
                for (var e : enemies(p,p.position(),r)) {
                    if (e instanceof com.sincrown.banquet.MawAttendant attendant) attendant.choke();
                    if (GluttonyDamage.strike(p,e,SkillPower.stomp(atk,scale)*factor,false,true))
                        com.sincrown.sin.CrossSkills.jaws(p,e);
                    if (!SinTargets.isBoss(e)) e.push(0,.5,0);
                }
                int count = swallow(p,r,factor);
                if (!echo) {
                    if (count > 0) refund(p,20*Math.min(4,count),key);
                    GluttonyFood.purify(p);
                }
                ModSounds.maw(p,ModSounds.STOMP);
            }
            case "acid_belch" -> {
                double r = 6*reach;
                boolean perfect = !echo && relieve(p, factor);
                if (!perfect && !echo) gain(p,-20);
                for (var e : enemies(p,p.position(),r)) if (facing(p,e.position()) && p.hasLineOfSight(e))
                    GluttonyDamage.strike(p,e,SkillPower.belch(atk,scale)*factor,true,true);
                Vec3 dir = p.getLookAngle().multiply(1,0,1).normalize();
                Vec3 center = p.position().add(dir.scale(r*.6));
                p.serverLevel().getData(POOLS).add(new AcidPool(p.getUUID(),center,now(p)+80,(3+.15f*atk)*factor));
                if (!echo) fruit(p,center);
                ModSounds.maw(p,ModSounds.BELCH);
            }
            default -> throw new IllegalArgumentException(key);
        }
        p.serverLevel().sendParticles(ParticleTypes.FALLING_HONEY,p.getX(),p.getY(.45),p.getZ(),40,reach,.4,reach,.1);
    }
    private static boolean relieve(ServerPlayer p, float factor) {
        boolean perfect = frenzy(p);
        float mult = (perfect ? 2 : 1)*factor;
        shield(p,5*mult);
        p.heal(3*mult);
        if (perfect) {
            of(p).feast = 0;
            surge(p);
            for (var pool : pools(p.serverLevel(),p.position(),10)) {
                if (!facing(p,pool.center) || !p.getUUID().equals(pool.owner) || !consume(p.serverLevel(),pool)) continue;
                for (var e : enemies(p,pool.center,4)) GluttonyDamage.strike(p,e,pool.damage*4,true,false);
            }
            ModSounds.maw(p,ModSounds.RELEASE);
        }
        return perfect;
    }
    public static boolean cleave(ServerPlayer p, ItemStack stack) {
        int charge = stack.getOrDefault(GluttonyItems.ENERGY.get(),0);
        if (charge < 20 || p.getCooldowns().isOnCooldown(stack.getItem())) return false;
        stack.set(GluttonyItems.ENERGY.get(),charge-20);
        p.getCooldowns().addCooldown(stack.getItem(),20);
        float scale = main(p) ? targetScale(p) : 1;
        for (var e : enemies(p,p.position(),4.8*SkillPower.reachMult(scale))) if (facing(p,e.position()) && p.hasLineOfSight(e))
            GluttonyDamage.strike(p,e,(12+SkillPower.attack(p))*SkillPower.sizeMult(scale),false,true);
        if (relieve(p,1)) fruit(p,p.position());
        ModSounds.maw(p,ModSounds.MAW_BITE);
        return true;
    }
    static void ember(ServerPlayer p, Vec3 pos, boolean rich) {
        p.serverLevel().getData(ORBS).add(new Orb(p.getUUID(),pos,now(p)+120,false,rich,1));
    }
    public static void starHoney(ServerLevel level, Vec3 pos) {
        level.getData(ORBS).add(new Orb(null,pos,level.getGameTime()+120,false,true,1));
    }
    private static void fruit(ServerPlayer p, Vec3 pos) {
        float f = passive(p,"shared_banquet");
        if (f <= 0) return;
        int count = p.getRandom().nextInt(2)+1;
        for (int i=0;i<count;i++) p.serverLevel().getData(ORBS).add(new Orb(p.getUUID(),pos.add(i,0,0),now(p)+240,true,false,f));
    }
    private static boolean team(ServerPlayer p, ServerPlayer q) { return p == q || p.isAlliedTo(q); }
    private static boolean pickup(ServerPlayer p, Orb orb) {
        if (!p.isAlive() || p.isSpectator()) return false;
        if (!orb.fruit) {
            if (!awake(p) || orb.owner != null && !p.getUUID().equals(orb.owner)) return false;
            GluttonyFood.meat(p,orb.rich);
        } else {
            var source = p.serverLevel().getPlayerByUUID(orb.owner);
            if (!(source instanceof ServerPlayer owner) || !team(owner,p)) return false;
            p.heal(6*orb.factor);
            GluttonyFood.replenish(p,Math.round(6*orb.factor));
            shield(p,5*orb.factor);
            of(p).fruit = now(p)+120;
        }
        return true;
    }
    private static void tickFields(ServerLevel level) {
        long time = level.getGameTime();
        if (level.hasData(ORBS)) level.getData(ORBS).removeIf(o -> {
            if (o.until <= time) return true;
            var v = o.center;
            if (time%3 == 0) level.sendParticles(o.fruit ? ParticleTypes.END_ROD : ParticleTypes.FLAME,v.x,v.y+.5,v.z,3,.12,.15,.12,.01);
            return level.players().stream().anyMatch(p -> p.position().distanceToSqr(v) <= 2.25 && pickup(p,o));
        });
        if (!level.hasData(POOLS)) return;
        level.getData(POOLS).removeIf(a -> a.until <= time);
        if (time%4 != 0) return;
        for (var a : List.copyOf(level.getData(POOLS))) {
            if (!(level.getPlayerByUUID(a.owner) instanceof ServerPlayer p)) continue;
            var v = a.center;
            level.sendParticles(ParticleTypes.LANDING_HONEY,v.x,v.y+.1,v.z,25,1.3,.03,1.3,0);
            for (var e : enemies(p,v,3.2)) {
                e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,12,1));
                GluttonyDamage.corrode(e,12);
                if (time%20 == 0) GluttonyDamage.strike(p,e,a.damage,true,false);
            }
        }
    }
    public static int swallow(ServerPlayer p, double radius, float factor) {
        var level = p.serverLevel();
        int count = 0;
        for (var shot : level.getEntitiesOfClass(Projectile.class,p.getBoundingBox().inflate(radius))) {
            if (shot.onGround() || shot.getDeltaMovement().lengthSqr() < 1e-6 || shot.distanceToSqr(p) > radius*radius
                    || !(shot.getOwner() instanceof LivingEntity enemy) || !SinTargets.canTarget(p,enemy)) continue;
            shot.discard();
            count++;
        }
        for (var hook : INTERCEPTORS) count += hook.applyAsInt(p,radius);
        level.getData(ORBS).removeIf(o -> !o.fruit && p.position().distanceToSqr(o.center) <= radius*radius && pickup(p,o));
        if (count > 0) {
            gain(p,8*count);
            shield(p,3*count*factor);
            GluttonyFood.digest(p);
        }
        return count;
    }
    static void pulse(ServerPlayer p) {
        swallow(p,8,1);
        for (var e : enemies(p,p.position(),8)) if (!SinTargets.isBoss(e)) {
            var v = p.position().subtract(e.position()).normalize().scale(1.1);
            e.push(v.x,.18,v.z);
        }
    }
    static void finish(ServerPlayer p) {
        float burst = SkillPower.stomp(SkillPower.attack(p),scale(p,true))*1.6f;
        for (var e : enemies(p,p.position(),7)) GluttonyDamage.strike(p,e,burst,true,false);
        for (var q : p.serverLevel().players()) if (team(p,q)) shield(q,16);
        p.serverLevel().sendParticles(ParticleTypes.TOTEM_OF_UNDYING,p.getX(),p.getY(),p.getZ(),128,3,.8,3,.2);
        ModSounds.maw(p,ModSounds.BURST_MAW);
    }
}
