package com.sincrown.envy;

import com.sincrown.sin.SkillPower;
import com.sincrown.sin.ProcFeed;
import com.sincrown.sin.SinDamage;
import com.sincrown.sin.SinTargets;
import static com.sincrown.envy.EnvyState.*;
import static com.sincrown.envy.EnvyEssence.original;
import static com.sincrown.registry.EnvyItems.*;
import static com.sincrown.sin.SinType.ENVY;

import com.sincrown.SinCrown;
import com.sincrown.wrath.WrathEcho;
import com.sincrown.gluttony.GluttonyEcho;
import com.sincrown.sloth.SlothEcho;
import com.sincrown.lust.LustEcho;
import com.sincrown.pride.PrideEcho;
import com.sincrown.wrath.WrathState;
import com.sincrown.wrath.WrathCombat;
import com.sincrown.greed.GreedCombat;
import com.sincrown.sin.SinResonanceManager;
import com.sincrown.sin.CrossSkills;
import com.sincrown.sin.SinType;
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
                EnvyBenefits.clear(p);
                state.lastHud = null;
                state.mirror = state.bounty = null;
                state.mirrorUntil = state.bountyUntil = 0;
            }
        });
    }

    static long now(ServerPlayer p) { return p.server.overworld().getGameTime(); }

    static boolean knows(ServerPlayer p, String id) {
        var d = p.getData(SinData.PLAYER);
        return d.hasSkill(ENVY, id);
    }
    static boolean cross(ServerPlayer p) { return p.getData(SinData.PLAYER).main().orElse(null) != ENVY; }
    static float passive(ServerPlayer p, String id) { return p.getData(SinData.PLAYER).passive(ENVY, id); }
    static float active(ServerPlayer p, String id) { return p.getData(SinData.PLAYER).active(ENVY, id); }

    public static boolean stronger(ServerPlayer p, LivingEntity victim) {
        return original(victim, Attributes.MAX_HEALTH) > original(p, Attributes.MAX_HEALTH)
                || original(victim, Attributes.ARMOR) > original(p, Attributes.ARMOR)
                || SinTargets.isElite(victim) || power(victim) > power(p);
    }

    public static float pressure(ServerPlayer p, LivingEntity victim) {
        return Math.min(1.05f, (float)(advantage(p, victim) * com.sincrown.sin.KarmaScaling.primary(p, ENVY)));
    }

    public static float guard(ServerPlayer p, LivingEntity attacker) {
        double base = advantage(p, attacker);
        if (base == 0) return 0;
        float baseGuard = (float) (SinTargets.isBoss(attacker) ? Math.max(.12, base * (.28 / .60)) : base * (.28 / .60));
        return Math.min(.45f, (float) (baseGuard * com.sincrown.sin.KarmaScaling.defense(p, ENVY)));
    }

    private static double advantage(ServerPlayer p, LivingEntity victim) {
        if (!knows(p, "envy_awakening") || !hostile(p, victim)) return 0;
        double gap = Math.max(original(victim, Attributes.MAX_HEALTH) / Math.max(1, original(p, Attributes.MAX_HEALTH)),
                power(victim) / Math.max(1, power(p))) - 1;
        double armorGap = (original(victim, Attributes.ARMOR) - original(p, Attributes.ARMOR))
                / Math.max(1, original(p, Attributes.ARMOR));
        double min = SinTargets.isBoss(victim) ? .25 : SinTargets.isElite(victim) ? .10 : 0;
        return Math.clamp(Math.max(gap, armorGap) * .60, min, .60);
    }

    static boolean hostile(ServerPlayer p, LivingEntity e) {
        return SinTargets.canTarget(p, e);
    }

    static List<LivingEntity> nearby(ServerPlayer p, LivingEntity center, double radius) {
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

    public static long overloadUntil(ServerPlayer p) { return meter(p).danger; }
    public static long ultimateUntil(ServerPlayer p) { return of(p).ultimate; }
    public static long essenceUntil(ServerPlayer p) { return of(p).essence == null ? 0 : of(p).essence.until; }
    public static float overloadFactor(ServerPlayer p) {
        return meter(p).danger > now(p) && knows(p, "envy_awakening") ? equipped(p, MASK) ? 1.5f : 1.3f : 1;
    }
    public static float cap(ServerPlayer p, boolean ultimate) {
        int bonus = com.sincrown.data.SinWorldData.get(p.server).tier(p) - 1;
        return (float)(EnvyEssence.limit(bonus, equipped(p, MASK), ultimate)
                * EnvyEssence.scale(p));
    }

    private static double power(LivingEntity e) {
        return original(e, Attributes.MAX_HEALTH) + 2 * original(e, Attributes.ARMOR)
                + original(e, Attributes.ARMOR_TOUGHNESS) + 3 * original(e, Attributes.ATTACK_DAMAGE);
    }

    public static boolean shadow(ServerPlayer p, LivingEntity target, float amount) {
        return shadow(p, target, amount, false);
    }

    private static boolean shadow(ServerPlayer p, LivingEntity target, float amount, boolean shatter) {
        if (!SinDamage.positive(amount) || !hostile(p, target) || !p.isAlive() || p.isSpectator()) return false;
        float before = target.getHealth();
        var source = shatter ? new CrossSkills.Impact(p, SHADOW, "chain_shatter")
                : new DamageSource(p.registryAccess().holderOrThrow(SHADOW), p);
        if (target instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon dragon)
            dragon.hurt(dragon.head, source, amount);
        else target.hurt(source, amount);
        return before > target.getHealth();
    }

    private static void incoming(LivingIncomingDamageEvent event) {
        if (event.getSource() instanceof com.sincrown.lust.LustTransferDamage) return;
        var victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel)) return;
        if (victim instanceof ServerPlayer p && of(p).evade > now(p)
                && event.getSource().getEntity() instanceof LivingEntity) {
            event.setCanceled(true);
            return;
        }
        if (!(event.getSource().getEntity() instanceof ServerPlayer p) || event.getSource() instanceof SinResonanceManager.ReactionDamage) return;
        if (victim instanceof ServerPlayer && p != victim && (p.isAlliedTo(victim) || victim.isAlliedTo(p))) {
            event.setCanceled(true);
            return;
        }
        if (!SinTargets.canTarget(p, victim)) return;
        long now = now(p);
        float damage = event.getAmount() * (1 + borrowedPower(p).attack());
        if (SinTargets.isElite(victim) && equipped(p, MARK)) damage *= 1 + .12f * (float)com.sincrown.data.SinWorldData.get(p.server).markMultiplier(p);
        float bonus = pressure(p, victim);
        damage *= overloadFactor(p) * (1 + bonus);
        if (bonus > 0) ProcFeed.emit(p, "pressure", bonus * 100, guard(p, victim) * 100);
        if (of(p).edgeUntil > now && SinDamage.weapon(event.getSource()) && p.getRandom().nextFloat() < .15f) {
            damage *= 1.5f;
            p.crit(victim);
        }
        event.setAmount(damage);
    }

    private static void hit(LivingDamageEvent.Post event) {
        LivingEntity victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel level)) return;
        if (victim instanceof ServerPlayer hurt && !(event.getSource() instanceof com.sincrown.lust.LustTransferDamage)) {
            EnvyBenefits.absorbed(hurt, event.getReduction(DamageContainer.Reduction.ABSORPTION));
            if (event.getNewDamage() > 0 && hurt.isAlive() && event.getSource().getEntity() instanceof LivingEntity mob)
                EnvyBenefits.transfer(hurt, mob);
        }
        boolean dealtDamage = event.getNewDamage() > 0;
        if ((!dealtDamage && event.getReduction(DamageContainer.Reduction.ABSORPTION) <= 0)
                || !(event.getSource().getEntity() instanceof ServerPlayer p)
                || !SinTargets.eligible(p, victim)) return;
        if (dealtDamage && victim instanceof RiftEnemy rift) rift.participate(p);
        if (victim instanceof FacelessMimic boss) boss.contribute(p, event.getNewDamage());
        if (victim instanceof com.sincrown.treasury.GildedSovereign boss) boss.contribute(p);
        if (victim instanceof EnvyMirror glass && glass.master() != null) glass.master().contribute(p, 0);
        if (victim instanceof HostileEcho echo && echo.master() != null) echo.master().contribute(p, 0);
        if (of(p).essence != null && of(p).essence.until > now(p) && now(p) >= of(p).nextExtend
                && !(event.getSource() instanceof SinResonanceManager.ReactionDamage) && pressure(p, victim) > 0) {
            of(p).essence.until += 40;
            of(p).nextExtend = now(p) + 80;
        }
        if (event.getSource().is(SHADOW) || event.getSource() instanceof SinResonanceManager.ReactionDamage
                || !victim.isAlive()) return;
        var s = of(p);
        long time = now(p);
        if (equipped(p, MARK) && meter(p).authority <= time) {
            forceMark(p, victim, dealtDamage);
        }
        if (!dealtDamage) return;
        var target = victim.getData(TARGET);
        if (target.lastAttacker != null && time - target.lastHit <= 100
                && level.getPlayerByUUID(target.lastAttacker) instanceof ServerPlayer ally && ally != p) {
            EnvyBenefits.rival(p, ally);
            EnvyBenefits.rival(ally, p);
        }
        SinResonanceManager.track(p, victim);
        target.lastAttacker = p.getUUID();
        target.lastHit = time;
        boolean primary = SinDamage.weapon(event.getSource());
        boolean blade = primary && p.getMainHandItem().is(BLADE.get());
        if (primary && (blade || knows(p, "hatred"))) mark(p, victim);
        if (knows(p, "envy_awakening") && time >= s.nextDrain) {
            s.nextDrain = time + 80;
            EnvyBenefits.drain(p, victim, false, true);
        }
        if (knows(p, "strip_armor") && time >= s.nextStrip) {
            s.nextStrip = time + (cross(p) ? 40 : 20);
            EnvyBenefits.strip(p, victim);
        }
        if (primary && time >= s.nextEcho) {
            s.nextEcho = time + 8;
            var mirror = mirror(p);
            if (mirror != null) mirror.slash(victim);
            if (s.ultimate > time) {
                float damage = SkillPower.echo(event.getNewDamage());
                s.echoes.add(new Echo(victim.getUUID(), time+2, damage, true, false));
                s.echoes.add(new Echo(victim.getUUID(), time+5, damage, true, true));
            }
        }
        if (knows(p, "envy_awakening") && s.bounty == null && time >= s.nextRoll) {
            s.nextRoll = time + 40;
            if (p.getRandom().nextFloat() < .09f) nearby(p, p, 18).stream()
                    .filter(m -> SinTargets.rewards(p, m) && original(m, Attributes.MAX_HEALTH) >= Math.max(24, p.getMaxHealth()))
                    .max(Comparator.comparingDouble(m -> original(m, Attributes.MAX_HEALTH))).ifPresent(m -> {
                        s.bounty = m.getUUID();
                        s.bountyUntil = time + 400;
                        p.displayClientMessage(Component.translatable("envy.sincrown.bounty", m.getDisplayName()), true);
                        ModSounds.envy(p, ModSounds.RIVAL);
                    });
        }
    }

    private static void defeat(LivingDeathEvent event) {
        var victim = event.getEntity();
        if (victim instanceof ServerPlayer player) EnvyBenefits.clear(player);
        if (!(victim.level() instanceof ServerLevel) || !(victim instanceof Mob) || victim instanceof ShadowMirror) return;
        if (victim instanceof RiftEnemy rift) rift.reward();
        if (victim instanceof EnvyMirror || victim instanceof HostileEcho) return;
        if (!(event.getSource().getEntity() instanceof ServerPlayer p) || p.isSpectator() || p.isAlliedTo(victim)
                || p.getData(SinData.PLAYER).main().orElse(null) != ENVY || !SinTargets.rewards(p, victim)) return;
        double maxHealth = original(victim, Attributes.MAX_HEALTH);
        int hp = Math.max(0, (int)(maxHealth - original(p, Attributes.MAX_HEALTH)));
        int armor = Math.max(0, (int)original(victim, Attributes.ARMOR) - (int)original(p, Attributes.ARMOR));
        boolean elite = SinTargets.isElite(victim);
        if (!(victim instanceof Enemy) && !elite && hp + armor == 0) return;
        int reward = 10 + Math.min(60, hp + armor * 2) + (elite ? 20 : 0);
        if (!elite && hp == 0 && maxHealth <= 24) {
            reward = meter(p).diminish(victim.getType().getDescriptionId(), reward, now(p));
        }
        var s = of(p);
        if (victim.getUUID().equals(s.bounty) && now(p) < s.bountyUntil) {
            reward += 50;
            s.bounty = null;
            s.bountyUntil = 0;
            ModSounds.envy(p, ModSounds.ULTIMATE);
            p.displayClientMessage(Component.translatable("envy.sincrown.claimed"), true);
        }
        SinEngine.karma(p, ENVY, reward, true);
    }

    private static void mark(ServerPlayer p, LivingEntity target) {
        SinResonanceManager.track(p, target);
        int layers = Math.min(cross(p) && knows(p, "hatred") ? 3 : 5, stacks(p, target)+1);
        target.getData(TARGET).marks.put(p.getUUID(), new Mark(layers, now(p)+200));
        EnvyFx.ring(target, .43, target.getBbHeight()+.2, EnvyFx.JADE, layers*2);
    }

    static void splash(ServerPlayer p, LivingEntity center, double radius, float damage) {
        splash(p, center, radius, damage, false);
    }

    private static void splash(ServerPlayer p, LivingEntity center, double radius, float damage, boolean shatter) {
        splash(p, center, radius, damage, shatter, false);
    }

    private static void splash(ServerPlayer p, LivingEntity center, double radius, float damage, boolean shatter, boolean settled) {
        for (var target : nearby(p, center, radius)) {
            boolean hit = settled ? SinResonanceManager.echo(p, target, damage) : shadow(p, target, damage, shatter);
            if (hit && target.isAlive()) {
                mark(p, target);
                if (shatter) SinResonanceManager.skill(p, target, ENVY);
            }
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
        float damage = SkillPower.shatter(SkillPower.attack(p), count, energy == 100);
        if (blade.isEmpty()) damage *= active(p, "chain_shatter");
        com.sincrown.sin.CombatHud.hit(p, center, "beam", 0, 0x2AD69F);
        boolean hit = shadow(p, center, damage, blade.isEmpty());
        splash(p, center, 5, damage*.65f, blade.isEmpty());
        if (hit && !blade.isEmpty()) {
            blade.set(ENERGY.get(), Math.min(100, (energy == 100 ? 0 : energy) + count * 5));
            EnvyBenefits.shield(p, Math.min(4, count));
            EnvyBenefits.stolen(p, center, 14, true);
        }
        EnvyBenefits.gold(p, center, count == 5);
        if (hit && blade.isEmpty()) SinResonanceManager.skill(p, center, ENVY);
        boolean full = count >= (cross(p) ? 3 : 5) && knows(p, "catharsis");
        if (!cross(p)) EnvyBenefits.vent(p, full);
        if (full) {
            float factor = passive(p, "catharsis");
            p.heal(5 * factor);
            refund(p, Math.round(40 * factor), null);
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

    public static ShadowMirror mirror(ServerPlayer p) {
        var s = of(p);
        return s.mirror != null && now(p) < s.mirrorUntil && p.serverLevel().getEntity(s.mirror) instanceof ShadowMirror m
                && m.isAlive() && m.owner() == p ? m : null;
    }

    public static boolean reflect(ServerPlayer p) {
        var s = of(p);
        if (!knows(p, "last_reflection") || s.nextReflection > now(p)) return false;
        float scale = passive(p, "last_reflection");
        s.nextReflection = now(p) + (cross(p) ? 1800 : 900);
        s.evade = now(p) + Math.round(20 * scale);
        if (s.mirror != null) s.mirrorUntil = now(p);
        EnvyBenefits.shield(p, 6 * scale);
        ProcFeed.emit(p, "save", 6 * scale);
        return true;
    }

    public static boolean hasMirror(ServerPlayer p) { return mirror(p) != null; }

    public static boolean swap(ServerPlayer p) {
        var mirror = mirror(p);
        if (mirror == null || !mirror.swap(p)) return false;
        of(p).evade = now(p) + 10;
        EnvyBenefits.vent(p, false);
        return true;
    }

    public static void untrack(ServerPlayer p, LivingEntity e) {
        if (!e.hasData(TARGET)) return;
        var target = e.getData(TARGET);
        target.marks.remove(p.getUUID());
        if (p.getUUID().equals(target.lastAttacker)) target.lastAttacker = null;
        if (p.getUUID().equals(target.stripOwner)) {
            EnvyBenefits.attribute(e, Attributes.ARMOR, "envy_strip", 0);
            target.stripped = target.stripUntil = 0;
            target.stripOwner = null;
        }
    }

    public static void clearPath(ServerPlayer p) {
        var mirror = mirror(p);
        if (mirror != null) mirror.discard();
        EnvyBenefits.clear(p);
        EnvyState.reset(p);
    }

    public static void jadeRing(LivingEntity target) {
        EnvyFx.ring(target, .9, target.getBbHeight() * .65, EnvyFx.JADE, 18);
    }

    public static void ward(ServerPlayer p, int points) {
        if (p.server.isSameThread()) EnvyBenefits.shield(p, points);
    }

    public static void resonate(ServerPlayer p, boolean solo) {
        var m = meter(p);
        m.heat = Math.max(0, m.heat - (solo ? 8 : 15));
        if (m.heat < 100) m.danger = 0;
        EnvyBenefits.shield(p, solo ? 2 : 4);
    }

    public static void igniteMirror(ServerPlayer p, LivingEntity target) {
        if (target.hasData(TARGET)) target.getData(TARGET).marks.remove(p.getUUID());
        EnvyBenefits.heat(p, 15);
        EnvyBenefits.shield(p, 4);
    }

    public static WrathState.Power borrowedPower(ServerPlayer p) {
        var state = of(p);
        if (state.alliedCrownUntil > now(p)) return state.alliedCrown;
        var loan = state.essence;
        return loan != null && loan.until > now(p) ? loan.power : WrathState.NONE;
    }

    public static void banquet(ServerPlayer p) {
        EnvyBenefits.heat(p, 15);
        var loan = of(p).essence;
        if (loan != null && loan.until > now(p)) loan.until += 40;
        p.heal(3);
    }

    public static boolean suppressed(LivingEntity e) {
        return e.hasData(TARGET) && e.getData(TARGET).loans.values().stream()
                .anyMatch(loan -> (loan.power != WrathState.NONE || loan.feast != null) && loan.until > e.level().getGameTime());
    }

    public static boolean ownsEcho(ServerPlayer p, String action) {
        return knows(p, "pilfer_boon") && hasStolenSkill(p) && of(p).stolenSkill.equals(action);
    }

    public static boolean hasStolenGreed(ServerPlayer p) {
        return hasStolenSkill(p) && !WrathEcho.SKILLS.contains(of(p).stolenSkill)
                && !GluttonyEcho.SKILLS.contains(of(p).stolenSkill) && !SlothEcho.SKILLS.contains(of(p).stolenSkill)
                && !PrideEcho.SKILLS.contains(of(p).stolenSkill) && !LustEcho.SKILLS.contains(of(p).stolenSkill);
    }

    public static boolean hasStolenSkill(ServerPlayer p) {
        return of(p).stolenSkillUntil > now(p) && !of(p).stolenSkill.isEmpty();
    }

    public static boolean castStolenSkill(ServerPlayer p) {
        if (!p.server.isSameThread()) return false;
        EnvyBenefits.expire(p);
        if (!p.isAlive() || p.isRemoved() || p.isSpectator() || !hasStolenSkill(p) || !knows(p, "pilfer_boon")) return false;
        var s = of(p);
        String key = s.stolenSkill;
        Runnable effect = SlothEcho.SKILLS.contains(key) ? SlothReflection.prepare(p, key)
                : PrideEcho.SKILLS.contains(key) ? PrideReflection.prepare(p, key)
                : LustEcho.SKILLS.contains(key) ? LustReflection.prepare(p, key)
                : GluttonyEcho.SKILLS.contains(key) ? () -> com.sincrown.gluttony.GluttonyCombat.echo(p, key)
                : WrathEcho.SKILLS.contains(key) ? WrathCombat.echo(p, s.stolenSkill)
                : GreedCombat.echo(p, s.stolenSkill);
        if (effect == null) return false;
        if (s.stolenSkill.equals("plunder_hand")) s.recentPlunder = now(p) + 240;
        com.sincrown.sin.CombatHud.cast(p, s.stolenSkill);
        s.stolenSkill = "";
        s.stolenSkillUntil = 0;
        boolean vent = meter(p).danger > now(p);
        com.sincrown.sin.CrownEffects.cast(p, effect);
        EnvyBenefits.heat(p, 15);
        if (vent) EnvyBenefits.vent(p, false);
        return true;
    }

    public static Runnable prepare(ServerPlayer p, String action) {
        if (!knows(p, action)) return null;
        var castTarget = aim(p, 12);
        var target = hostile(p, castTarget) ? castTarget : nearby(p, p, 8).stream()
                .min(Comparator.comparingDouble(p::distanceToSqr)).orElse(null);
        Runnable effect = switch (action) {
            case "chain_shatter" -> {
                var marked = marked(p);
                yield marked == null ? null : () -> shatter(p, marked, ItemStack.EMPTY);
            }
            case "envy_phantom" -> ShadowMirror.prepare(p);
            case "pilfer_boon" -> {
                var borrow = cross(p) ? null : EnvyBenefits.borrow(p, castTarget);
                yield target == null || borrow != null && castTarget instanceof ServerPlayer && p.isAlliedTo(castTarget)
                        ? borrow : () -> EnvyBenefits.pilfer(p, target);
            }
            case "omniscient_mimicry" -> {
                if (!cross(p) && castTarget instanceof ServerPlayer ally && p.isAlliedTo(ally) && PrideEcho.source(ally)) {
                    var consent = EnvyBenefits.borrow(p, ally);
                    if (consent != null) yield consent;
                }
                var strongest = hostile(p, castTarget) && (castTarget instanceof ServerPlayer || castTarget instanceof com.sincrown.greed.GreedEcho || castTarget instanceof WrathEcho
                        || castTarget instanceof GluttonyEcho || SlothEcho.source(castTarget) || LustEcho.source(castTarget) || PrideEcho.source(castTarget))
                        ? castTarget : nearby(p, p, 16).stream().max(Comparator.comparingDouble(EnvyCombat::power)).orElse(null);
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
                    && p.distanceToSqr(target) <= 4096 && p.hasLineOfSight(target)) {
                if (echo.settled()) SinResonanceManager.echo(p, target, echo.damage());
                else if (shadow(p, target, echo.damage()) && cross(p)) SinResonanceManager.skill(p, target, ENVY);
                EnvyFx.arc(p, target);
                if (echo.refract()) splash(p, target, 5, echo.damage(), false, true);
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
        var loan = s.essence;
        var essence = loan == null ? EnvyHudPayload.Essence.NONE : new EnvyHudPayload.Essence(
                loan.until, loan.attack, loan.armor, loan.toughness, loan.remaining);
        var packet = new EnvyHudPayload(m.heat, m.danger, s.ultimate, s.mirrorUntil, s.bountyUntil, s.edgeUntil,
                target == null ? -1 : target.getId(), target == null ? 0 : stacks(p, target), mask, effects, essence,
                s.stolenSkill, s.stolenSkillUntil, EnvyEssence.summary(s));
        if (!packet.equals(s.lastHud)) {
            PacketDistributor.sendToPlayer(p, packet);
            s.lastHud = packet;
        }
    }

    public static void forceMark(ServerPlayer p, LivingEntity victim, boolean dealtDamage) {
        if (victim == null) { meter(p).authority = 0; return; }
        meter(p).authority = now(p) + 360;
        EnvyBenefits.drain(p, victim, true, dealtDamage);
    }
}
