package com.sincrown.envy;

import static com.sincrown.envy.EnvyState.*;
import static com.sincrown.registry.EnvyItems.*;
import static com.sincrown.sin.SinType.ENVY;

import com.sincrown.SinCrown;
import com.sincrown.data.SinData;
import com.sincrown.network.EnvyHudPayload;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.SinEngine;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.*;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public final class EnvyCombat {
    public static final ResourceKey<DamageType> SHADOW = ResourceKey.create(Registries.DAMAGE_TYPE, SinCrown.id("reflection"));
    private static final TagKey<EntityType<?>> ELITE = TagKey.create(Registries.ENTITY_TYPE, SinCrown.id("elites"));

    public static void register() {
        EnvyState.register();
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(EnvyCombat::incoming);
        bus.addListener(EventPriority.LOWEST, FacelessMimic::limitDamage);
        bus.addListener(EnvyCombat::hit);
        bus.addListener(EnvyCombat::tick);
        // Vanilla mutates the old MobEffectInstance in place on refresh. Relinquish ownership
        // when a stronger or longer external source replaces a borrowed boon.
        bus.addListener((MobEffectEvent.Added e) -> {
            var old = e.getOldEffectInstance();
            var next = e.getEffectInstance();
            if (old != null && e.getEntity() instanceof ServerPlayer p
                    && (next.getAmplifier() > old.getAmplifier() || next.isInfiniteDuration()
                    || next.getDuration() > old.getDuration())) of(p).borrowed.removeIf(effect -> effect == old);
        });
        bus.addListener(EventPriority.LOWEST, EnvyCombat::defeat);
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) EnvyBenefits.clear(p);
        });
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                var state = of(p);
                state.echoes.clear();
                state.lastHud = null;
                state.mirror = state.bounty = null;
                state.mirrorUntil = state.bountyUntil = 0;
            }
        });
    }

    static long now(ServerPlayer p) { return p.server.overworld().getGameTime(); }

    static boolean knows(ServerPlayer p, String id) {
        var d = p.getData(SinData.PLAYER);
        return d.main().orElse(null) == ENVY && d.paths().get(ENVY).unlocked().containsKey(id);
    }

    static boolean hostile(ServerPlayer p, LivingEntity e) {
        return e instanceof Mob mob && e.level() == p.level() && e.isAlive() && !p.isAlliedTo(e)
                && !e.isAlliedTo(p) && !(e instanceof ShadowMirror) && !(e instanceof TamableAnimal pet && pet.isTame())
                && (e instanceof Enemy || mob.getTarget() == p || e.getType().is(ELITE) || e == p.getLastHurtMob());
    }

    private static List<LivingEntity> nearby(ServerPlayer p, LivingEntity center, double radius) {
        return p.serverLevel().getEntitiesOfClass(LivingEntity.class, center.getBoundingBox().inflate(radius),
                m -> center != m && hostile(p, m) && center.distanceToSqr(m) <= radius*radius && center.hasLineOfSight(m));
    }

    private static LivingEntity aim(ServerPlayer p, double reach) {
        var start = p.getEyePosition();
        var end = p.pick(reach, 1, false).getLocation();
        var hit = ProjectileUtil.getEntityHitResult(p, start, end,
                p.getBoundingBox().expandTowards(end.subtract(start)).inflate(1),
                e -> e instanceof LivingEntity && e.isPickable() && e.isAlive() && !e.isSpectator()
                        && !e.isInvisibleTo(p) && !(e instanceof ShadowMirror), start.distanceToSqr(end));
        return hit == null ? null : (LivingEntity)hit.getEntity();
    }

    private static double power(LivingEntity e) {
        return e.getMaxHealth() + 2*e.getArmorValue() + (e.getAttribute(Attributes.ATTACK_DAMAGE) == null
                ? 0 : 3 * e.getAttributeValue(Attributes.ATTACK_DAMAGE));
    }

    static boolean shadow(ServerPlayer p, LivingEntity target, float amount) {
        if (!hostile(p, target) || !p.isAlive() || p.isSpectator()) return false;
        float before = target.getHealth();
        var source = new DamageSource(p.registryAccess().holderOrThrow(SHADOW), p);
        if (target instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon dragon)
            dragon.hurt(dragon.head, source, amount);
        else target.hurt(source, amount);
        return before > target.getHealth();
    }

    private static void incoming(LivingIncomingDamageEvent event) {
        var victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel)) return;
        if (victim instanceof ServerPlayer p && of(p).evade > now(p)
                && event.getSource().getEntity() instanceof LivingEntity) {
            event.setCanceled(true);
            return;
        }
        if (!(event.getSource().getEntity() instanceof ServerPlayer p) || !(victim instanceof Mob)
                || p.isAlliedTo(victim) || victim instanceof ShadowMirror) return;
        long now = now(p);
        float damage = event.getAmount();
        if (victim.getType().is(ELITE) && equipped(p, MARK)) damage *= 1.12f;
        if (meter(p).danger > now && knows(p, "envy_awakening")) damage *= equipped(p, MASK) ? 1.5f : 1.3f;
        if (of(p).edgeUntil > now && event.getSource().is(DamageTypes.PLAYER_ATTACK) && p.getRandom().nextFloat() < .15f) {
            damage *= 1.5f;
            p.crit(victim);
        }
        event.setAmount(damage);
    }

    private static void hit(LivingDamageEvent.Post event) {
        LivingEntity victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel level)) return;
        if (victim instanceof ServerPlayer hurt) {
            var state = of(hurt);
            state.shield = Math.max(0, state.shield - event.getReduction(DamageContainer.Reduction.ABSORPTION));
            if (event.getNewDamage() > 0 && hurt.isAlive() && event.getSource().getEntity() instanceof Mob mob)
                EnvyBenefits.transfer(hurt, mob);
        }
        boolean dealtDamage = event.getNewDamage() > 0;
        if ((!dealtDamage && event.getReduction(DamageContainer.Reduction.ABSORPTION) <= 0)
                || !(event.getSource().getEntity() instanceof ServerPlayer p)
                || !p.isAlive() || p.isSpectator() || p.level() != level || p.isAlliedTo(victim)
                || !(victim instanceof Mob) || victim instanceof ShadowMirror) return;
        if (dealtDamage && victim instanceof RiftEnemy rift) rift.participate(p);
        if (victim instanceof FacelessMimic boss) boss.contribute(p, event.getNewDamage());
        if (victim instanceof EnvyMirror glass && glass.master() != null) glass.master().contribute(p, 0);
        if (victim instanceof HostileEcho echo && echo.master() != null) echo.master().contribute(p, 0);
        if (event.getSource().is(SHADOW) || !victim.isAlive() || victim instanceof TamableAnimal pet && pet.isTame()) return;
        var s = of(p);
        long time = now(p);
        if (equipped(p, MARK) && meter(p).authority <= time) {
            meter(p).authority = time + 360;
            EnvyBenefits.drain(p, victim, true, dealtDamage);
        }
        if (!dealtDamage) return;
        var target = victim.getData(TARGET);
        if (target.lastAttacker != null && time - target.lastHit <= 100
                && level.getPlayerByUUID(target.lastAttacker) instanceof ServerPlayer ally && ally != p) {
            EnvyBenefits.rival(p, ally);
            EnvyBenefits.rival(ally, p);
        }
        target.lastAttacker = p.getUUID();
        target.lastHit = time;
        boolean melee = event.getSource().is(DamageTypes.PLAYER_ATTACK);
        boolean blade = melee && p.getMainHandItem().is(BLADE.get());
        if (melee && (blade || knows(p, "hatred"))) mark(p, victim);
        if (!knows(p, "envy_awakening")) return;
        if (time >= s.nextDrain) {
            s.nextDrain = time + 80;
            EnvyBenefits.drain(p, victim, false, true);
        }
        if (knows(p, "strip_armor") && time >= s.nextStrip) {
            s.nextStrip = time + 20;
            EnvyBenefits.strip(p, victim);
        }
        if (melee && time >= s.nextEcho) {
            s.nextEcho = time + 5;
            var mirror = mirror(p);
            if (mirror != null) mirror.slash(victim);
            if (s.ultimate > time) {
                float damage = Math.clamp(event.getNewDamage() * .45f, 2, 12);
                s.echoes.add(new Echo(victim.getUUID(), time+2, damage, false));
                s.echoes.add(new Echo(victim.getUUID(), time+5, damage, true));
            }
        }
        if (s.bounty == null && time >= s.nextRoll) {
            s.nextRoll = time + 40;
            if (p.getRandom().nextFloat() < .09f) nearby(p, p, 18).stream()
                    .filter(m -> m.getMaxHealth() >= Math.max(24, p.getMaxHealth()))
                    .max(Comparator.comparingDouble(LivingEntity::getMaxHealth)).ifPresent(m -> {
                        s.bounty = m.getUUID();
                        s.bountyUntil = time + 400;
                        p.displayClientMessage(Component.translatable("envy.sincrown.bounty", m.getDisplayName()), true);
                        ModSounds.envy(p, ModSounds.RIVAL);
                    });
        }
    }

    private static void defeat(LivingDeathEvent event) {
        var victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel) || !(victim instanceof Mob) || victim instanceof ShadowMirror) return;
        if (victim instanceof RiftEnemy rift) rift.reward();
        if (victim instanceof EnvyMirror || victim instanceof HostileEcho) return;
        if (!(event.getSource().getEntity() instanceof ServerPlayer p) || p.isSpectator() || p.isAlliedTo(victim)
                || p.getData(SinData.PLAYER).main().orElse(null) != ENVY || victim instanceof TamableAnimal pet && pet.isTame()) return;
        int hp = Math.max(0, (int)(victim.getMaxHealth() - p.getMaxHealth()));
        int armor = Math.max(0, victim.getArmorValue() + (victim.hasData(TARGET) ? victim.getData(TARGET).stripped : 0) - p.getArmorValue());
        boolean elite = victim.getType().is(ELITE);
        if (!(victim instanceof Enemy) && !elite && hp + armor == 0) return;
        int reward = 10 + Math.min(120, hp + armor * 3) + (elite ? 25 : 0);
        if (!elite && hp == 0 && victim.getMaxHealth() <= 24) {
            reward = meter(p).diminish(victim.getType().getDescriptionId(), reward, now(p));
        }
        var s = of(p);
        if (victim.getUUID().equals(s.bounty) && now(p) < s.bountyUntil) {
            reward += 100;
            s.bounty = null;
            s.bountyUntil = 0;
            ModSounds.envy(p, ModSounds.ULTIMATE);
            p.displayClientMessage(Component.translatable("envy.sincrown.claimed"), true);
        }
        SinEngine.karma(p, ENVY, reward, true);
    }

    private static void mark(ServerPlayer p, LivingEntity target) {
        int layers = Math.min(5, stacks(p, target)+1);
        target.getData(TARGET).marks.put(p.getUUID(), new Mark(layers, now(p)+200));
        EnvyFx.ring(target, .43, target.getBbHeight()+.2, EnvyFx.JADE, layers*2);
    }

    static void splash(ServerPlayer p, LivingEntity center, double radius, float damage) {
        for (var target : nearby(p, center, radius)) {
            if (shadow(p, target, damage) && target.isAlive()) mark(p, target);
            EnvyFx.arc(center, target);
        }
        EnvyFx.shatter(center);
        ModSounds.envy(center, ModSounds.SHATTER);
    }

    static void refund(ServerPlayer p, int ticks, String only) {
        SinEngine.update(p, d -> d.update(ENVY, d.paths().get(ENVY).refund(now(p), ticks, only)));
    }

    private static LivingEntity marked(ServerPlayer p) {
        var aimed = aim(p, 12);
        if (hostile(p, aimed) && stacks(p, aimed) > 0) return aimed;
        return nearby(p, p, 12).stream().filter(m -> stacks(p, m) > 0)
                .min(Comparator.comparingDouble(p::distanceToSqr)).orElse(null);
    }

    private static void shatter(ServerPlayer p, LivingEntity center, ItemStack blade) {
        int count = stacks(p, center);
        center.getData(TARGET).marks.remove(p.getUUID());
        int energy = blade.getOrDefault(ENERGY.get(), 0);
        float damage = 3 + count * 2 + (energy == 100 ? 8 : 0);
        boolean hit = shadow(p, center, damage);
        splash(p, center, 5, damage*.65f);
        if (hit && !blade.isEmpty()) {
            blade.set(ENERGY.get(), Math.min(100, (energy == 100 ? 0 : energy) + count * 5));
            EnvyBenefits.shield(p, Math.min(4, count));
            EnvyBenefits.stolen(p, center, 14, true);
        }
        boolean full = count == 5 && knows(p, "catharsis");
        EnvyBenefits.vent(p, full);
        if (full) {
            p.heal(5);
            refund(p, 40, null);
        }
    }

    public static boolean blade(ServerPlayer p, ItemStack stack) {
        if (p.isSpectator() || !p.isAlive() || !stack.is(BLADE.get()) || p.getCooldowns().isOnCooldown(stack.getItem())) return false;
        var target = marked(p);
        if (target == null) {
            p.displayClientMessage(Component.translatable("envy.sincrown.need_mark"), true);
            return false;
        }
        p.getCooldowns().addCooldown(stack.getItem(), 40);
        shatter(p, target, stack);
        return true;
    }

    private static ShadowMirror mirror(ServerPlayer p) {
        var s = of(p);
        return s.mirror != null && now(p) < s.mirrorUntil && p.serverLevel().getEntity(s.mirror) instanceof ShadowMirror m
                && m.isAlive() && m.owner() == p ? m : null;
    }

    public static boolean hasMirror(ServerPlayer p) { return mirror(p) != null; }

    public static boolean swap(ServerPlayer p) {
        var mirror = mirror(p);
        if (mirror == null || !mirror.swap(p)) return false;
        of(p).evade = now(p) + 10;
        EnvyBenefits.vent(p, false);
        return true;
    }

    public static Runnable prepare(ServerPlayer p, String action) {
        var castTarget = aim(p, 12);
        var target = hostile(p, castTarget) ? castTarget : nearby(p, p, 8).stream()
                .min(Comparator.comparingDouble(p::distanceToSqr)).orElse(null);
        Runnable effect = switch (action) {
            case "chain_shatter" -> {
                var marked = marked(p);
                yield marked == null ? null : () -> shatter(p, marked, ItemStack.EMPTY);
            }
            case "envy_phantom" -> ShadowMirror.prepare(p);
            case "pilfer_boon" -> target == null ? null : () -> EnvyBenefits.pilfer(p, target);
            case "omniscient_mimicry" -> {
                var strongest = nearby(p, p, 16).stream().max(Comparator.comparingDouble(EnvyCombat::power)).orElse(null);
                yield strongest == null ? null : () -> EnvyBenefits.mimic(p, strongest);
            }
            default -> null;
        };
        if (effect == null) return null;
        return () -> {
            boolean venting = meter(p).danger > now(p);
            if (target != null) EnvyBenefits.transfer(p, target);
            effect.run();
            if (venting) EnvyBenefits.vent(p, false);
        };
    }

    private static void tick(EntityTickEvent.Post event) {
        if (!(event.getEntity().level() instanceof ServerLevel level)) return;
        if (event.getEntity() instanceof LivingEntity mob && mob.hasData(TARGET))
            EnvyBenefits.targetTick(mob, level.getGameTime());
        if (!(event.getEntity() instanceof ServerPlayer p) || !p.isAlive() || p.isSpectator()) return;
        var s = of(p);
        long time = now(p);
        EnvyBenefits.expire(p);
        if (s.bounty != null) {
            if (time >= s.bountyUntil || !(level.getEntity(s.bounty) instanceof LivingEntity bounty) || !bounty.isAlive()) {
                s.bounty = null;
                s.bountyUntil = 0;
            } else if (time % 6 == 0) EnvyFx.ring(bounty, .85, bounty.getBbHeight()+.45, EnvyFx.ABYSS, 12);
        }
        if (s.mirror != null && level.getEntity(s.mirror) == null) {
            s.mirror = null;
            s.mirrorUntil = 0;
        }
        if (s.ultimate > time && time % 6 == 0) EnvyFx.ring(p, .88, 1, EnvyFx.JADE, 8);
        for (var it = s.echoes.iterator(); it.hasNext();) {
            Echo echo = it.next();
            if (echo.due() > time) continue;
            it.remove();
            if (level.getEntity(echo.victim()) instanceof LivingEntity target && (hostile(p, target)
                    || (echo.refract() && target.isDeadOrDying()))
                    && p.distanceToSqr(target) <= 256 && p.hasLineOfSight(target)) {
                shadow(p, target, echo.damage());
                EnvyFx.arc(p, target);
                if (echo.refract()) splash(p, target, 5, echo.damage());
            }
        }
        if (time % 4 != 0) return;
        boolean eye = knows(p, "peering_eye");
        boolean copy = knows(p, "rivalry") && time >= s.nextCopy;
        boolean mask = eye && equipped(p, MASK);
        LivingEntity target = eye || copy || p.getMainHandItem().is(BLADE.get()) ? aim(p, mask ? 24 : 12) : null;
        if (copy && target instanceof ServerPlayer ally && p.isAlliedTo(ally)) EnvyBenefits.rival(p, ally);
        var effects = eye && target != null ? target.getActiveEffects().stream()
                .filter(e -> e.getEffect().value().isBeneficial()).limit(mask ? 6 : 3)
                .map(e -> e.getEffect().value().getDescriptionId()).toList() : List.<String>of();
        var m = meter(p);
        var packet = new EnvyHudPayload(m.heat, m.danger, s.ultimate, s.mirrorUntil, s.bountyUntil, s.edgeUntil,
                target == null ? -1 : target.getId(), target == null ? 0 : stacks(p, target), mask, effects);
        if (!packet.equals(s.lastHud)) {
            PacketDistributor.sendToPlayer(p, packet);
            s.lastHud = packet;
        }
    }
}
