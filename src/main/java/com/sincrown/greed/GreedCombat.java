package com.sincrown.greed;

import com.sincrown.sin.SkillPower;
import com.sincrown.sin.ProcFeed;
import com.sincrown.sin.SinDamage;
import com.sincrown.sin.SinTargets;
import com.mojang.serialization.Codec;
import com.sincrown.SinCrown;
import com.sincrown.sin.CrossSkills;
import com.sincrown.registry.EnvyItems;
import com.sincrown.sin.SinResonanceManager;
import com.sincrown.sin.SinType;
import com.sincrown.treasury.VaultWarden;
import com.sincrown.data.PathProgress;
import com.sincrown.data.SinData;
import com.sincrown.registry.ModSounds;
import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.*;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import static com.sincrown.greed.GreedState.*;
import static com.sincrown.registry.GreedItems.*;

public final class GreedCombat {
    static final DustParticleOptions GOLD = new DustParticleOptions(Vec3.fromRGB24(0xEDBF38).toVector3f(), 1.2f);
    static final Supplier<AttachmentType<Boolean>> FRESH_LOOT = SinData.TYPES.register("fresh_loot",
            () -> AttachmentType.builder(() -> false).build());
    private static final ResourceLocation STRIP = SinCrown.id("greed_fracture");
    // Monotonic per victim, including across chunk unloads and healing.
    private static final Supplier<AttachmentType<Integer>> LOOTED = SinData.TYPES.register("greed_looted",
            () -> AttachmentType.builder(() -> -1).serialize(Codec.INT).build());
    private static final Supplier<AttachmentType<Shell>> SHELL = SinData.TYPES.register("greed_shell",
            () -> AttachmentType.builder(Shell::new).build());
    private static final class Shell {
        long until, breach;
        boolean gold;
        java.util.UUID caster, owner;
    }

    public static void register() {
        GreedState.register();
        GreedEconomy.register();
        GreedMining.register();
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(GreedCombat::incoming);
        bus.addListener(GreedCombat::hit);
        bus.addListener(EventPriority.LOWEST, GreedCombat::drops);
        bus.addListener(GreedCombat::tick);
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                clear(p);
                GreedEconomy.aura(p, false);
            }
        });
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                of(p).taxUntil = 0;
                of(p).last = null;
                of(p).bounty = null;
                of(p).bountyUntil = 0;
                refresh(p);
            }
        });
    }

    public static boolean elite(LivingEntity mob) { return SinTargets.isElite(mob); }

    public static boolean hostile(ServerPlayer p, LivingEntity e) {
        return SinTargets.canTarget(p, e);
    }

    static List<LivingEntity> enemies(ServerPlayer p, LivingEntity center, int radius) {
        return p.serverLevel().getEntitiesOfClass(LivingEntity.class, center.getBoundingBox().inflate(radius),
                m -> m != center && m.isAlive() && hostile(p, m) && center.distanceToSqr(m) <= radius * radius);
    }

    private static LivingEntity aim(ServerPlayer p, double reach) {
        var from = p.getEyePosition();
        var to = p.pick(reach, 1, false).getLocation();
        var hit = ProjectileUtil.getEntityHitResult(p, from, to, p.getBoundingBox().expandTowards(to.subtract(from)).inflate(1),
                e -> (e instanceof LivingEntity || e instanceof EnderDragonPart) && e.isAlive()
                        && e.isPickable() && !e.isInvisibleTo(p) && !e.isSpectator(),
                from.distanceToSqr(to));
        if (hit == null) return null;
        return hit.getEntity() instanceof EnderDragonPart part ? part.parentMob : (LivingEntity)hit.getEntity();
    }

    public static void ring(LivingEntity e, double r, int count) {
        for (int i = 0; i < count; i++) {
            double a = i * Math.PI * 2 / count + e.tickCount * .14;
            ((ServerLevel)e.level()).sendParticles(GOLD, e.getX() + r * Math.cos(a), e.getY(.3),
                    e.getZ() + r * Math.sin(a), 1, 0, .05, 0, 0);
        }
    }

    static boolean strike(ServerPlayer p, LivingEntity e, float amount) {
        if (!SinTargets.canTarget(p, e) || !SinDamage.positive(amount)) return false;
        var source = new SinDamage.VaultHit(p);
        return e instanceof EnderDragon d ? d.hurt(d.head, source, amount) : e.hurt(source, amount);
    }

    static void fresh(ItemEntity item) {
        if (item.level() instanceof ServerLevel && item.getOwner() == null) item.setData(FRESH_LOOT, true);
    }

    public static boolean isFresh(ItemEntity item) {
        return item.hasData(FRESH_LOOT) && item.getData(FRESH_LOOT);
    }

    public static void partialPickup(net.minecraft.world.entity.player.Player player, ItemEntity item, int taken) {
        if (player instanceof ServerPlayer p && isFresh(item))
            GreedEconomy.collected(p, item, item.getItem(), taken);
    }

    public static void drop(ServerPlayer p, LivingEntity e, ItemStack item) {
        if (p != e && !SinTargets.rewards(p, e)) return;
        var loot = new ItemEntity(p.serverLevel(), e.getX(), e.getY(.6), e.getZ(), item);
        fresh(loot);
        loot.setTarget(p.getUUID());
        p.serverLevel().addFreshEntity(loot);
        p.serverLevel().sendParticles(ParticleTypes.GLOW, e.getX(), e.getY(.6), e.getZ(), 8, .25, .3, .25, .03);
    }

    private static ItemStack treasure(ServerPlayer p, boolean high) {
        int roll = p.getRandom().nextInt(100);
        if (high || rich(p)) roll = 55 + roll * 45 / 100;
        return new ItemStack(roll < 55 ? Items.GOLD_NUGGET : roll < 75 ? Items.GOLD_INGOT : roll < 88 ? Items.EMERALD : COIN.get());
    }

    public static void untrack(ServerPlayer p, LivingEntity target) {
        if (!target.hasData(SHELL)) return;
        var s = target.getData(SHELL);
        if (p.getUUID().equals(s.caster)) s.gold = false;
        if (p.getUUID().equals(s.owner)) {
            var armor = target.getAttribute(Attributes.ARMOR);
            if (armor != null) armor.removeModifier(STRIP);
            s.breach = 0;
            if (!s.gold) target.removeData(SHELL);
        }
    }

    private static void fracture(ServerPlayer caster, LivingEntity target, boolean gold) {
        var shell = target.getData(SHELL);
        SinResonanceManager.track(caster, target);
        shell.owner = caster.getUUID();
        float scale = active(caster, gold ? "midas_touch" : "plunder_hand");
        int duration = Math.round(100 * scale);
        shell.until = target.level().getGameTime() + duration;
        shell.gold |= gold;
        if (gold) shell.caster = caster.getUUID();
        if (gold && target instanceof VaultWarden guard) guard.fracture();
        if (elite(target) || !gold || !target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, duration, 1))) {
            var armor = target.getAttribute(Attributes.ARMOR);
            if (armor != null) {
                armor.addOrUpdateTransientModifier(new AttributeModifier(STRIP, -8 * scale, AttributeModifier.Operation.ADD_VALUE));
                ProcFeed.emit(caster, "breach", 8 * scale);
                com.sincrown.sin.CombatHud.hit(caster, target, "strip", 8 * scale, 0xFFCA42);
            }
        }
        ring(target, .7, 16);
    }

    private static boolean envyBonus(ServerPlayer p, LivingEntity e) {
        return e.getHealth() > p.getHealth() && awake(p) && EnvyItems.equipped(p, EnvyItems.MARK);
    }

    private static void incoming(LivingIncomingDamageEvent event) {
        var e = event.getEntity();
        if (!(e.level() instanceof ServerLevel level)) return;
        if (SinResonanceManager.settled(event.getSource())) return;
        if (e.hasData(SHELL) && e.getData(SHELL).breach > level.getGameTime()) event.setAmount(event.getAmount() * 1.12f);
        if (event.getSource() instanceof SinResonanceManager.ReactionDamage) return;
        float damage = event.getAmount();
        if (e instanceof ServerPlayer p && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            var s = of(p);
            if (s.shieldUntil > now(p) && s.shield > 0 && !com.sincrown.lust.LustCombat.beforeShields(p, event.getSource())) {
                float blocked = Math.min(damage, s.shield);
                spend(p, blocked);
                damage -= blocked;
                if (damage <= 0) { event.setCanceled(true); return; }
            }
        }
        if (e.hasData(SHELL) && e.getData(SHELL).gold && e.getData(SHELL).until > level.getGameTime()) damage *= 1.2f;
        if (event.getSource().getEntity() instanceof ServerPlayer p && hostile(p, e)) {
            var s = of(p);
            if (!event.getSource().is(net.minecraft.world.damagesource.DamageTypes.PLAYER_ATTACK)) damage *= affinity(p);
            if (equipped(p, MARK)) {
                if (elite(e)) damage *= 1 + .12f * (float)com.sincrown.data.SinWorldData.get(p.server).markMultiplier(p);
                damage *= edgeFactor(p);
            }
            if (e.getUUID().equals(s.bounty) && s.bountyUntil > now(p)) {
                damage *= 1 + .15f * passive(p, "walking_vault");
                if (envyBonus(p, e)) {
                    damage *= 1.15f;
                    s.bountyBonus = true;
                }
            }
        }
        if (damage != event.getAmount()) event.setAmount(damage);
    }
    private static void hit(LivingDamageEvent.Post event) {
        var e = event.getEntity();
        boolean shieldHit = event.getSource() instanceof CrossSkills.Impact
                && event.getReduction(DamageContainer.Reduction.ABSORPTION) > 0;
        if (event.getSource() instanceof SinResonanceManager.ReactionDamage || event.getNewDamage() <= 0 && !shieldHit
                || !(event.getSource().getEntity() instanceof ServerPlayer p)
                || !SinTargets.eligible(p, e)) return;
        if (e instanceof com.sincrown.treasury.GildedSovereign boss) boss.contribute(p);
        var s = of(p);
        long time = now(p);
        if (e.hasData(SHELL) && e.getData(SHELL).gold && e.getData(SHELL).until > time) {
            e.getData(SHELL).gold = false;
            float before = e.getHealth();
            if (!(event.getSource() instanceof CrossSkills.Impact impact
                    && CrossSkills.shatter(p, e, impact, e.getData(SHELL).caster)))
            {
                SinResonanceManager.pierce(p, e, SkillPower.midas(SkillPower.attack(p)) * active(p, "midas_touch"), SinType.GREED);
                drop(p, e, new ItemStack(elite(e) || rich(p) ? Items.GOLD_INGOT : Items.GOLD_NUGGET, 2));
            }
            if (p.getUUID().equals(e.getData(SHELL).caster)) CrossSkills.cashOut(p);
            float extra = Math.max(0, before - e.getHealth());
            ProcFeed.emit(p, "shell", extra);
            com.sincrown.sin.CombatHud.hit(p, e, "shell", extra, 0xFFCA42);
            heat(p, 8);
            ModSounds.greed(p, ModSounds.COIN);
        }
        if (!event.getSource().is(com.sincrown.envy.EnvyCombat.SHADOW) && equipped(p, MARK) && vault(p).authority <= time) {
            forceMark(p,e);
        }
        if (e.getUUID().equals(s.bounty) && s.bountyUntil > time && elite(e)
                && s.bountyHealth - e.getHealth() >= .2f * e.getMaxHealth()) claim(p, e);
        if (!SinDamage.weapon(event.getSource())) return;
        var blade = p.getMainHandItem();
        if (SinTargets.rewards(p, e) && blade.is(REAPER.get()) && time >= s.nextReaper) {
            s.nextReaper = time + 20;
            blade.set(ENERGY.get(), Math.min(100, blade.getOrDefault(ENERGY.get(), 0) + 4));
            drop(p, e, new ItemStack(Items.GOLD_NUGGET));
            heat(p, 5);
        }
        boolean crowned = s.crown > time && knows(p, PathProgress.SOVEREIGNTY);
        if (!awake(p) && !crowned) return;
        if (time >= s.nextHit) {
            s.nextHit = time + (crowned ? 12 : 80);
            drop(p, e, new ItemStack(p.getRandom().nextFloat() < (rich(p) ? .65f : .18f) ? COIN.get() : Items.GOLD_NUGGET));
            shield(p, 2);
            heat(p, 12);
            ModSounds.greed(p, ModSounds.COIN);
        }
        if (crowned) {
            ring(e, 2, 16);
            SinResonanceManager.pierce(p, e, SkillPower.goldenWave(budget(p)), SinType.GREED);
            for (var other : enemies(p, e, 4)) if (e.hasLineOfSight(other)) strike(p, other, 8 + SkillPower.attack(p) * .65f);
        }
    }

    private static void drops(LivingDropsEvent event) {
        var e = event.getEntity();
        if (!(e.level() instanceof ServerLevel)) return;
        if (e instanceof Enemy || e instanceof Mob mob && !(mob instanceof com.sincrown.envy.ShadowMirror)
                && (elite(mob) || mob.getTarget() instanceof ServerPlayer target && SinTargets.rewards(target, mob))) {
            event.getDrops().forEach(GreedCombat::fresh);
        }
        if (!(event.getSource().getEntity() instanceof ServerPlayer p)) return;
        if (e instanceof Villager && knows(p, "merchant_tycoon")) {
            for (int i = 0; i < 2; i++) {
                var stack = GreedTreasure.roll(p.getRandom());
                if (stack.isEmpty()) continue;
                var loot = new ItemEntity(p.serverLevel(), e.getX(), e.getY(.5), e.getZ(), stack);
                fresh(loot);
                loot.setTarget(p.getUUID());
                event.getDrops().add(loot);
            }
        }
        if (!SinTargets.rewards(p, e)) return;
        GreedEconomy.dividends(p, false);
        if (e.getUUID().equals(of(p).bounty) && of(p).bountyUntil > now(p)) claim(p, e);
        if (!knows(p, "bountiful_reap")) return;
        if (cross(p)) {
            if (p.getRandom().nextFloat() < .27f * passive(p, "bountiful_reap")) {
                ProcFeed.emit(p, "reap", 1);
                var item = new ItemEntity(p.serverLevel(), e.getX(), e.getY(.5), e.getZ(), new ItemStack(Items.GOLD_NUGGET));
                fresh(item);
                item.setTarget(p.getUUID());
                event.getDrops().add(item);
            }
            return;
        }
        float chance = .27f + budget(p) * .01f + Math.min(.2f, e.getMaxHealth() / 300) + (rich(p) ? .45f : 0);
        if (elite(e) || p.getRandom().nextFloat() < chance) {
            ProcFeed.emit(p, "reap", 1);
            var loot = new ItemEntity(p.serverLevel(), e.getX(), e.getY(.5), e.getZ(), treasure(p, elite(e)));
            fresh(loot);
            loot.setTarget(p.getUUID());
            event.getDrops().add(loot);
            heat(p, 9);
        }
    }

    private static void claim(ServerPlayer p, LivingEntity e) {
        var s = of(p);
        if (s.bountyBonus && EnvyItems.equipped(p, EnvyItems.MARK)) drop(p, e, new ItemStack(Items.GOLD_NUGGET));
        s.bountyBonus = false;
        s.bounty = null;
        s.bountyUntil = 0;
        if (cross(p)) {
            drop(p, e, new ItemStack(Items.GOLD_NUGGET, 3));
            ModSounds.greed(p, ModSounds.COIN);
            return;
        }
        drop(p, e, new ItemStack(Items.GOLD_INGOT, 3));
        drop(p, e, new ItemStack(Items.EMERALD, 2));
        heat(p, 20);
        ModSounds.greed(p, ModSounds.LEDGER);
    }

    private static int band(LivingEntity e) {
        return elite(e) ? Math.clamp((int)Math.floor((1 - e.getHealth() / (double)e.getMaxHealth()) / .15 + .00001), 0, 6) : 0;
    }

    private static Runnable plunder(ServerPlayer p, LivingEntity e, boolean echo) {
        if (!SinTargets.canTarget(p, e) || (!(e instanceof ServerPlayer) && band(e) <= e.getData(LOOTED))) return null;
        int band = band(e);
        return () -> {
            boolean bonus = envyBonus(p, e);
            float scale = echo ? 1 : active(p, "plunder_hand");
            float damage = SkillPower.plunder(SkillPower.attack(p)) * (bonus ? 1.15f : 1) * scale;
            if (echo) {
                if (!com.sincrown.envy.EnvyCombat.shadow(p, e, damage)) return;
            } else if (!strike(p, e, damage)) return;
            if (!echo && cross(p)) SinResonanceManager.skill(p, e, SinType.GREED);
            if (bonus) drop(p, e, new ItemStack(Items.GOLD_NUGGET));
            if (!(e instanceof ServerPlayer)) e.setData(LOOTED, band);
            if (elite(e) || echo) {
                if (e.isAlive()) fracture(p, e, false);
                if (elite(e)) e.getData(SHELL).breach = now(p) + Math.round(80 * scale);
                shield(p, 4 * scale);
            }
            drop(p, e, echo || cross(p) ? new ItemStack(Items.GOLD_NUGGET, 2) : treasure(p, elite(e)));
            heat(p, 20);
            ModSounds.greed(p, ModSounds.LEDGER);
        };
    }

    public static Runnable prepare(ServerPlayer p, String key) {
        if (!knows(p, key)) return null;
        Runnable action = switch (key) {
            case PathProgress.SOVEREIGNTY -> () -> {
                var s = of(p);
                s.crown = now(p) + 240;
                s.nextHit = 0;
                CrossSkills.crown(p, SinType.GREED, s.crown);
                ring(p, 3, 32);
                ModSounds.greed(p, ModSounds.SOVEREIGNTY);
            };
            default -> shared(p, key, false);
        };
        if (action == null) return null;
        return () -> {
            boolean vent = rich(p);
            action.run();
            if (vent) settle(p);
            refresh(p);
        };
    }

    public static Runnable echo(ServerPlayer p, String key) {
        if (!p.server.isSameThread() || !p.isAlive() || p.isSpectator() || p.getData(SinData.PLAYER).main().orElse(null) != SinType.ENVY)
            return null;
        return shared(p, key, true);
    }

    public static void cancelEcho(ServerPlayer p) {
        if (!knows(p, "hoard_vortex")) of(p).vortex = 0;
    }

    private static Runnable shared(ServerPlayer p, String key, boolean echo) {
        return switch (key) {
            case "plunder_hand" -> plunder(p, aim(p, 6), echo);
            case "midas_touch" -> {
                var target = aim(p, 8);
                if (target == null) yield GreedMining.wave(p);
                if (!SinTargets.canTarget(p, target)) yield null;
                yield () -> {
                    // Leave the next ally's hit eligible to break the freshly applied shell.
                    int immunity = target.invulnerableTime;
                    strike(p, target, SkillPower.midas(SkillPower.attack(p)) * (echo ? 1 : active(p, key)));
                    target.invulnerableTime = immunity;
                    if (target.isAlive()) fracture(p, target, true);
                    SinResonanceManager.skill(p, target, SinType.GREED);
                    if (target instanceof com.sincrown.treasury.GildedSovereign boss) boss.fracture(p);
                    if (target instanceof com.sincrown.fissure.BloodFurnaceBehemoth boss) boss.fracture(p);
                    com.sincrown.banquet.BanquetLink.intercept(p, target);
                    com.sincrown.slumber.DreamLink.intercept(p, target);
                    if (target instanceof com.sincrown.fissure.BloodLink link) link.brittle(p);
                    heat(p, 14);
                    ModSounds.greed(p, ModSounds.MIDAS);
                };
            }
            case "hoard_vortex" -> () -> {
                of(p).vortex = now(p) + (echo ? 60 : Math.round(80 * active(p, key)));
                of(p).windfall.clear();
                CrossSkills.vortex(p);
                heat(p, 16);
                ModSounds.greed(p, ModSounds.VORTEX);
            };
            default -> null;
        };
    }

    public static boolean reap(ServerPlayer p, ItemStack stack) {
        int energy = stack.getOrDefault(ENERGY.get(), 0);
        if (!p.isAlive() || p.isSpectator() || !stack.is(REAPER.get()) || energy < 20 || p.getCooldowns().isOnCooldown(REAPER.get())) return false;
        if (!p.serverLevel().addFreshEntity(new GildedSlash(p, SkillPower.plunder(SkillPower.attack(p)), rich(p)))) return false;
        stack.set(ENERGY.get(), energy - 20);
        p.getCooldowns().addCooldown(REAPER.get(), 40);
        settle(p);
        ModSounds.reaper(p);
        return true;
    }

    static void reapHit(ServerPlayer p, LivingEntity target, float damage, boolean rush) {
        if (strike(p, target, damage) && SinTargets.rewards(p, target))
            drop(p, target, treasure(p, rush || elite(target)));
    }

    private static void track(ServerPlayer p, GreedState s, long time) {
        if (s.bounty != null) {
            if (time >= s.bountyUntil || !(p.serverLevel().getEntity(s.bounty) instanceof LivingEntity e) || !e.isAlive()) {
                s.bounty = null;
                s.bountyUntil = 0;
            } else if (time % 10 == 0) ring(e, e.getBbWidth() * .7 + .35, 10);
        }
        if (time < s.nextBounty || !knows(p, "walking_vault")) return;
        s.nextBounty = time + (cross(p) ? 800 : 500);
        enemies(p, p, 18).stream().filter(e -> SinTargets.rewards(p, e)).max(Comparator.comparingInt((LivingEntity m) -> SinTargets.isBoss(m) ? 2 : elite(m) ? 1 : 0)
                .thenComparingDouble(m -> m.getMaxHealth() + m.getArmorValue() * 2)).ifPresent(e -> {
                    s.bountyBonus = false;
                    s.bounty = e.getUUID();
                    s.bountyHealth = e.getHealth();
                    s.bountyUntil = time + 400;
                    ring(e, .9, 16);
                });
    }

    static void appraise(ServerPlayer p) {
        var s = of(p);
        var target = aim(p, monocle(p) ? 28 : 16);
        int id = target == null ? -1 : target.getId();
        int rating = target == null ? 0 : elite(target) ? 3 : target.getMaxHealth() + target.getArmorValue()*2 >= 35 ? 2 : 1;
        if (s.target == id && s.rating == rating) return;
        s.target = id;
        s.rating = rating;
        refresh(p);
    }

    private static void tick(EntityTickEvent.Post event) {
        if (!(event.getEntity().level() instanceof ServerLevel level)) return;
        if (event.getEntity() instanceof LivingEntity e && e.hasData(SHELL) && e.getData(SHELL).until <= level.getGameTime()) {
            var armor = e.getAttribute(Attributes.ARMOR);
            if (armor != null) armor.removeModifier(STRIP);
            e.removeData(SHELL);
        }
        if (!(event.getEntity() instanceof ServerPlayer p) || !p.isAlive()) return;
        long time = now(p);
        if (p.tickCount % 20 == 0) GreedEconomy.updateAura(p);
        checkPressure(p);
        if (of(p).shield > 0 && of(p).shieldUntil <= time) spend(p, 64);
        if (of(p).taxUntil != 0 && time >= of(p).taxUntil) {
            of(p).taxUntil = 0;
            refresh(p);
        }
        if (cross(p) && !p.isSpectator()) {
            if (of(p).vortex != 0 || knows(p, "treasure_sense")) GreedEconomy.magnet(p, of(p), time);
            if (knows(p, "walking_vault")) track(p, of(p), time);
        }
        if (!p.isSpectator() && knows(p, "treasure_sense")) {
            if (p.tickCount % 3 == 0) appraise(p);
            if (p.tickCount % 10 == 0) GreedMining.probe(p);
        } else if (of(p).target != -1) {
            of(p).target = -1;
            of(p).rating = 0;
            refresh(p);
        }
        if (p.isSpectator() || !awake(p) && !knows(p, PathProgress.SOVEREIGNTY)) {
            if (p.tickCount % 10 == 0) refresh(p);
            return;
        }
        var s = of(p);
        track(p, s, time);
        GreedEconomy.magnet(p, s, time);
        if (p.tickCount % 10 == 0) {
            var v = vault(p);
            if (v.auto && knows(p, "scrap_alchemy") && p.tickCount % 60 == 0 && p.containerMenu == p.inventoryMenu)
                GreedEconomy.refine(p);
            refresh(p);
        }
    }

    public static void forceMark(ServerPlayer p, LivingEntity e) {
        vault(p).authority = e == null ? 0 : now(p) + 360;
        if (e != null) SinResonanceManager.proc(p, e, SinType.GREED);
        of(p).edge = now(p) + 100;
        shield(p, 4 * (float)com.sincrown.data.SinWorldData.get(p.server).markMultiplier(p));
        if (e != null) drop(p, e, new ItemStack(Items.GOLD_NUGGET));
        ModSounds.greed(p, ModSounds.COIN);
    }
}
