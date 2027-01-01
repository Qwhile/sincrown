package com.sincrown.wrath;

import com.sincrown.sin.SkillPower;
import com.sincrown.sin.ProcFeed;
import com.sincrown.sin.SinDamage;
import com.sincrown.sin.SinTargets;
import com.mojang.serialization.Codec;
import com.sincrown.SinCrown;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.data.SinData;
import com.sincrown.greed.GreedCombat;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.SinEngine;
import com.sincrown.sin.CrossSkills;
import com.sincrown.sin.SinType;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.*;

import static com.sincrown.registry.WrathItems.*;
import static com.sincrown.wrath.WrathState.*;
import static com.sincrown.wrath.WrathCombat.*;

final class WrathDamage {
    private static final ResourceKey<DamageType> FLAME = ResourceKey.create(Registries.DAMAGE_TYPE, SinCrown.id("wrath_flame"));
    private static final Supplier<AttachmentType<Integer>> VERDICT = SinData.TYPES.register("wrath_verdict",
            () -> AttachmentType.builder(() -> 0).serialize(Codec.intRange(0, 10)).build());

    static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.HIGHEST, WrathDamage::fire);
        bus.addListener(WrathDamage::attack);
        bus.addListener(EventPriority.LOWEST, WrathDamage::guard);
        bus.addListener(EventPriority.LOWEST, WrathDamage::block);
        bus.addListener(WrathDamage::hit);
        bus.addListener(EventPriority.LOWEST, WrathDamage::defeat);
    }

    static boolean strike(ServerPlayer p, LivingEntity e, float amount, boolean piercing) {
        return strike(p, e, amount, piercing, false);
    }

    static boolean strike(ServerPlayer p, LivingEntity e, float amount, boolean piercing, boolean cleave) {
        if (!SinDamage.positive(amount) || !SinTargets.canTarget(p, e)) return false;
        var source = cleave ? new CrossSkills.Impact(p, FLAME, "blood_cleave")
                : new DamageSource(p.registryAccess().holderOrThrow(piercing ? PIERCE : FLAME), p);
        return e instanceof EnderDragon d ? d.hurt(d.head, source, amount) : e.hurt(source, amount);
    }

    private static void fire(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && event.getSource().is(DamageTypes.ON_FIRE) && boiling(p))
            event.setCanceled(true);
    }

    private static void attack(LivingIncomingDamageEvent event) {
        var src = event.getSource();
        var e = event.getEntity();
        if (src instanceof com.sincrown.sin.SinResonanceManager.ReactionDamage) return;
        if (!(src.getEntity() instanceof ServerPlayer p) || !SinTargets.canTarget(p, e)) return;
        float amount = event.getAmount();
        amount *= 1 + power(p).attack();
        if (knows(p, "execution_verdict") && e.getHealth() < e.getMaxHealth() * .35f) {
            float bonus = branchValue(p, "execution_verdict", .40f, .18f);
            amount *= 1 + bonus;
            ProcFeed.emit(p, "verdict", bonus * 100);
        }
        event.setAmount(amount);
        if (src.is(DamageTypeTags.BYPASSES_ARMOR) || !knows(p, "hemorrhage_edge")) return;
        var b = of(p).brands.get(e);
        if (main(p) && (b == null || b.count(now(p)) == 0 && b.molten <= now(p))) return;
        var toughness = e.getAttribute(Attributes.ARMOR_TOUGHNESS);
        if (e.getAttribute(Attributes.ARMOR) == null || toughness == null) return;
        float armorFactor = 1 - .35f * passive(p, "hemorrhage_edge");
        // Re-evaluate the armor curve with partial penetration without mutating anyone's attributes.
        event.addReductionModifier(DamageContainer.Reduction.ARMOR, (damage, reduction) -> {
            float raw = damage.getNewDamage();
            float adjusted = raw - CombatRules.getDamageAfterAbsorb(e, raw, src, e.getArmorValue() * armorFactor,
                    (float)toughness.getValue());
            return Float.isFinite(adjusted) ? Math.clamp(adjusted, 0, Math.max(0, reduction)) : reduction;
        });
    }

    private static void block(LivingShieldBlockEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && event.getBlocked() && event.getBlockedDamage() > 0
                && p.getUseItem().is(Items.SHIELD) && knows(p, "undying_ember")) {
            if (!main(p) && of(p).nextBlock > now(p)) return;
            of(p).nextBlock = now(p) + 60;
            of(p).grant(p, passive(p, "undying_ember"), false);
            sparks(p);
        }
    }

    private static boolean enemy(ServerPlayer p, LivingEntity attacker) {
        return attacker instanceof ServerPlayer other ? !other.isCreative() && SinTargets.canTarget(other, p)
                : SinTargets.rewards(p, attacker);
    }

    private static void wounded(ServerPlayer p, DamageSource source, float incoming, float damage, boolean shared) {
        if (p.level().isClientSide || !p.server.isSameThread() || incoming < 1 || !knows(p, "wrath_awakening")
                || !(source.getEntity() instanceof LivingEntity attacker)
                || !enemy(p, attacker)) return;
        float effective = Math.max(damage, incoming * .35f);
        float missing = Math.clamp((p.getMaxHealth() - p.getHealth()) / p.getMaxHealth(), 0f, .8f);
        float factor = 1 + .6f * missing / .8f;
        int points = Math.clamp(Math.round(effective * 1.5f * factor), shared ? 3 : 2, shared ? 8 : 14);
        boolean ordinary = !(attacker instanceof ServerPlayer) && !SinTargets.isElite(attacker);
        int paid = ordinary ? attacker.getData(PAID).getOrDefault(p.getUUID(), 0) : 0;
        int award = p.getData(WOUNDS).claim(now(p), points, 28 - paid);
        if (award == 0) return;
        if (ordinary) attacker.getData(PAID).put(p.getUUID(), paid + award);
        SinEngine.karma(p, SinType.WRATH, award, true);
    }

    private static float share(ServerPlayer ally, DamageSource source, float damage, long time) {
        for (var p : ally.serverLevel().players()) {
            if (!teammate(ally, p, 12) || !knows(p, "blood_oath") || of(p).nextOath > time) continue;
            var s = of(p);
            s.nextOath = time + 60;
            float portion = damage * branchValue(p, "blood_oath", .25f, .12f);
            float multiplier = 1 - power(p).guard();
            float taken = portion * multiplier;
            float carried = Math.min(portion, (p.getHealth() - 1) / multiplier);
            wounded(p, source, carried, carried, true);
            p.setHealth(Math.max(1, p.getHealth() - taken));
            flashpoint(p);
            float half = branchValue(p, "blood_oath", 3, 1.5f);
            s.grant(p, half, false);
            of(ally).grant(ally, half, false);
            sparks(ally);
            return damage - portion;
        }
        return damage;
    }

    private static void guard(LivingDamageEvent.Pre event) {
        if (event.getSource() instanceof com.sincrown.lust.LustTransferDamage) return;
        if (!(event.getEntity() instanceof ServerPlayer p) || !p.isAlive() || p.isSpectator() || event.getNewDamage() <= 0
                || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        long time = now(p);
        wounded(p, event.getSource(), event.getOriginalDamage(), event.getNewDamage(), false);
        float damage = event.getNewDamage() * incomingFactor(p);
        if (event.getSource().getEntity() instanceof LivingEntity source)
            damage *= 1 - com.sincrown.envy.EnvyCombat.guard(p, source);
        if (!main(p) && knows(p, "relentless_fury") && event.getOriginalDamage() >= 6
                && event.getSource().getEntity() instanceof LivingEntity attacker && enemy(p, attacker)
                && time >= of(p).nextHeavy && !p.getData(com.sincrown.data.SinData.PLAYER).carries(SinType.WRATH)) {
            of(p).nextHeavy = time + 120;
            of(p).enrage(p);
        }
        var s = of(p);
        if (s.counter > time) {
            if (!s.retaliated) {
                s.retaliated = true;
                counter(p, event.getSource().getEntity() instanceof LivingEntity attacker && enemy(p, attacker));
            }
        }
        if (com.sincrown.lust.LustCombat.beforeShields(p, event.getSource())) {
            damage = com.sincrown.sloth.SlothDamage.reduce(p, event.getSource(), damage, event.getNewDamage());
            damage *= 1 - com.sincrown.gluttony.GluttonyState.reduction(p);
            float shields = s.shield(time) + com.sincrown.sloth.SlothState.shield(p)
                    + com.sincrown.gluttony.GluttonyState.shield(p) + com.sincrown.greed.GreedState.goldShield(p);
            damage = com.sincrown.lust.LustCombat.redirect(p, event.getSource(), damage, shields);
            damage = com.sincrown.greed.GreedState.absorbDeferred(p, damage);
            damage = com.sincrown.sloth.SlothDamage.absorb(p, damage);
            damage = com.sincrown.gluttony.GluttonyState.absorb(p, damage);
        } else {
            damage = com.sincrown.sloth.SlothDamage.guard(p, event.getSource(), damage, event.getNewDamage());
            damage = com.sincrown.gluttony.GluttonyState.guard(p, damage);
        }
        damage = com.sincrown.lust.LustCombat.absorb(p, damage);
        damage = s.absorb(damage, time);
        if (damage > 0) damage = share(p, event.getSource(), damage, time);
        // Vanilla consumes absorption just after this event. Do not spend a save on yellow hearts.
        float loss = Math.max(0, damage - p.getAbsorptionAmount());
        if (loss > 0 && p.getHealth() - loss <= 1 && s.incarnate > time && !s.saved) {
            explode(p);
            damage = p.getAbsorptionAmount();
        } else if (loss >= p.getHealth() && s.undying <= time && knows(p, "undying_ember")) {
            s.undying = time + (main(p) ? 900 : 1800);
            s.anchored = time + 40;
            ProcFeed.emit(p, "undying", 2);
            p.setHealth(2);
            s.grant(p, branchValue(p, "undying_ember", 8, 3.5f), false);
            s.refresh(p);
            damage = p.getAbsorptionAmount();
            sparks(p);
            ModSounds.wrath(p, ModSounds.EMBER);
        } else if (loss >= p.getHealth() && com.sincrown.envy.EnvyCombat.reflect(p)) {
            damage = 0;
        }
        event.setNewDamage(damage);
    }

    static void flashpoint(ServerPlayer p) {
        if (p.getHealth() <= 1 && of(p).incarnate > now(p) && !of(p).saved) explode(p);
    }

    private static void explode(ServerPlayer p) {
        var s = of(p);
        s.saved = true;
        p.setHealth(2);
        s.grant(p, 6, false);
        for (var e : nearby(p, 5, false))
            e.knockback(1.6, p.getX() - e.getX(), p.getZ() - e.getZ());
        ring(p, 5, false);
        ModSounds.wrath(p, ModSounds.EMBER);
    }

    static void drain(ServerPlayer p, float dealt) {
        if (!SinDamage.positive(dealt) || !p.isAlive() || p.isSpectator()) return;
        var s = of(p);
        long time = now(p);
        if (time < s.nextDrain) return;
        if (!main(p)) {
            if (p.getHealth() >= p.getMaxHealth() * .5f || !knows(p, "hemorrhage_edge")) return;
            s.nextDrain = time + 40;
            leech(p, dealt * .16f * passive(p, "hemorrhage_edge"));
            return;
        }
        boolean peak = s.incarnate > time;
        if (!peak && !knows(p, "wrath_awakening")) return;
        boolean furnace = knows(p, "blood_furnace");
        boolean edge = knows(p, "hemorrhage_edge");
        float rate = drainRate(missingFraction(p.getHealth(), p.getMaxHealth()), furnace, edge, peak);
        float cap = peak ? 12 : edge ? 8 : 6;
        s.nextDrain = time + (peak ? 8 : 20);
        leech(p, Math.min(cap, dealt * rate));
    }

    private static void verdict(ServerPlayer p) {
        long time = now(p);
        SinEngine.update(p, d -> {
            var path = d.paths().get(SinType.WRATH);
            for (var entry : path.cooldowns().entrySet()) {
                long remaining = entry.getValue() - time;
                if (remaining > 0) path = path.refund(time, Math.round(remaining * branchValue(p, "execution_verdict", .3f, .13f)), entry.getKey());
            }
            return d.update(SinType.WRATH, main(p) ? path.withKarma(path.karma() + SinCrownConfig.karmaGain(2)) : path);
        });
        p.heal((p.getMaxHealth() - p.getHealth()) * branchValue(p, "execution_verdict", .15f, .06f));
    }

    private static void defeat(LivingDeathEvent event) {
        if (event.getSource() instanceof com.sincrown.lust.LustTransferDamage) return;
        var e = event.getEntity();
        if (!(event.getSource().getEntity() instanceof ServerPlayer p) || p.isSpectator()
                || !SinTargets.rewards(p, e)) return;
        if (!SinTargets.isBoss(e) && knows(p, "execution_verdict")) verdict(p);
    }

    private static void hit(LivingDamageEvent.Post event) {
        var e = event.getEntity();
        float dealt = event.getNewDamage();
        if (event.getSource() instanceof com.sincrown.sin.SinResonanceManager.ReactionDamage
                || !(event.getSource().getEntity() instanceof ServerPlayer p)
                || !SinTargets.eligible(p, e)) return;
        // Passive thorns must not defeat the inactivity check in an unattended mob pit.
        if ((e instanceof ServerPlayer || SinTargets.rewards(p, e)) && !event.getSource().is(DamageTypes.THORNS) && knows(p, "wrath_awakening")
                && (dealt > 0 || event.getReduction(DamageContainer.Reduction.ABSORPTION) > 0))
            p.getData(WOUNDS).fight(now(p));
        if (dealt <= 0 || e instanceof ServerPlayer) return;
        if (SinTargets.isBoss(e) && knows(p, "execution_verdict")) {
            int band = Math.clamp((int)Math.floor(10 * (1 - e.getHealth() / e.getMaxHealth()) + .00001), 0, 10);
            int prior = Math.max(e.getData(VERDICT),
                    (int)Math.floor(10 * (1 - (e.getHealth() + dealt) / e.getMaxHealth()) + .00001));
            if (band > prior) {
                e.setData(VERDICT, band);
                for (int i = prior; i < band; i++) verdict(p);
            }
        }
        if (!SinDamage.weapon(event.getSource())) {
            // The cleave loop sums direct hits only; health deltas would also include nested reactions.
            if (event.getSource().is(FLAME) && event.getSource() instanceof CrossSkills.Impact)
                of(p).directCleave = dealt;
            else if (event.getSource() instanceof SinDamage.VaultHit || event.getSource().is(com.sincrown.envy.EnvyCombat.SHADOW)
                    || event.getSource().is(FLAME)) drain(p, dealt);
            return;
        }
        var stack = p.getMainHandItem();
        if (SinTargets.rewards(p, e) && stack.is(AXE.get())) stack.set(ENERGY.get(), Math.min(100, stack.getOrDefault(ENERGY.get(), 0) + 5));
        if (!main(p) && !knows(p, "hemorrhage_edge") && !knows(p, "relentless_fury")) return;
        var s = of(p);
        long time = now(p);
        drain(p, dealt);
        if (s.incarnate > time) {
            ring(p, 5, true);
            for (var other : nearby(p, 5, true)) if (other != e)
                strike(p, other, 8 + .55f * SkillPower.attack(p), false);
        }
        float bonus = 0;
        if (s.frenzy > time && knows(p, "relentless_fury")) {
            if (!main(p)) {
                bonus = 2 * s.primed * passive(p, "relentless_fury");
            } else if (time >= s.nextFuryHit) {
                // One proc per attacker, even for multi-projectile or sweeping hits.
                s.nextFuryHit = time + 14;
                bonus = s.fury * SkillPower.furyPerStack(SkillPower.attack(p), s.incarnate > time);
            }
        }
        s.primed = 0;
        if (time >= s.nextHit && knows(p, "wrath_awakening")) {
            s.nextHit = time + 80;
            if (e.isAlive()) s.brand(p, e, 1);
            GreedCombat.drop(p, e, new ItemStack(CINDER.get()));
            sparks(e);
            bonus += 2;
        }
        if (bonus > 0) strike(p, e, bonus, true);
    }
}
