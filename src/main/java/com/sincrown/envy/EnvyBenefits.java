package com.sincrown.envy;

import com.sincrown.sin.SinTargets;
import com.sincrown.sin.SkillPower;
import com.sincrown.sin.ProcFeed;
import static com.sincrown.envy.EnvyCombat.*;
import static com.sincrown.envy.EnvyEssence.Trigger.*;
import static com.sincrown.envy.EnvyState.*;
import static com.sincrown.registry.EnvyItems.*;

import com.sincrown.SinCrown;
import com.sincrown.wrath.WrathEcho;
import com.sincrown.gluttony.GluttonyEcho;
import com.sincrown.sloth.SlothEcho;
import com.sincrown.lust.LustEcho;
import com.sincrown.pride.PrideEcho;
import com.sincrown.wrath.WrathState;
import com.sincrown.greed.*;
import com.sincrown.registry.GreedItems;
import com.sincrown.sin.SinResonanceManager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.SinEngine;
import com.sincrown.sin.SinType;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

final class EnvyBenefits {
    // Use separate transient modifiers so expiration cannot erase a potion or another mod's modifiers.
    static void attribute(LivingEntity entity, Holder<Attribute> attr, String key, double amount) {
        var instance = entity.getAttribute(attr);
        if (instance == null) return;
        var id = SinCrown.id(key);
        if (amount == 0) instance.removeModifier(id);
        else if (instance.getModifier(id) == null || instance.getModifier(id).amount() != amount)
            instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, attr == Attributes.ATTACK_SPEED || attr == Attributes.MOVEMENT_SPEED
                ? AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL : AttributeModifier.Operation.ADD_VALUE));
    }

    static void updateGuard(ServerPlayer p, float delta) {
        var s = of(p);
        float total = s.shield + (s.essence == null ? 0 : s.essence.remaining);
        float value = p.getAbsorptionAmount() + delta;
        attribute(p, Attributes.MAX_ABSORPTION, "borrowed_guard", total);
        p.setAbsorptionAmount(value);
    }

    static void grantEssenceGuard(ServerPlayer p, float amount) {
        var s = of(p);
        float overflow = Math.min(s.shield, Math.max(0, s.shield + amount - guardCap(p)));
        s.shield -= overflow;
        updateGuard(p, amount - overflow);
    }

    private static int guardCap(ServerPlayer p) {
        return 64 + com.sincrown.data.SinWorldData.get(p.server).tier(p) - 1;
    }

    static void shield(ServerPlayer p, float amount) {
        if (com.sincrown.pride.Pride.aegis(p, amount)) return;
        var s = of(p);
        float reserve = s.essence == null ? 0 : s.essence.remaining;
        float extra = Math.clamp(guardCap(p) - reserve - s.shield, 0, amount);
        s.shield += extra;
        updateGuard(p, extra);
        s.shieldUntil = now(p) + 160;
    }

    // Vanilla has already subtracted the absorbed damage. Attribute only our share to the two timers.
    static void absorbed(ServerPlayer p, float spent) {
        if (spent <= 0) return;
        var s = of(p);
        if (s.essence != null) {
            float used = Math.min(s.essence.remaining, spent);
            s.essence.remaining -= used;
            spent -= used;
        } else if (s.shield == 0) return;
        s.shield = Math.max(0, s.shield - spent);
        updateGuard(p, 0);
    }

    static void stolen(ServerPlayer p, LivingEntity victim, int heat, boolean dealtDamage) {
        if (knows(p, "envy_awakening")) {
            if (dealtDamage && SinTargets.rewards(p, victim)) SinEngine.karma(p, SinType.ENVY, equipped(p, MASK) ? 6 : 4, true);
            heat(p, heat);
        }
        EnvyFx.arc(victim, p);
        ModSounds.envy(p, ModSounds.STEAL);
    }

    static void heat(ServerPlayer p, int heat) {
        var m = meter(p);
        m.heat = Math.min(100, m.heat + heat);
        if (m.heat == 100 && m.danger == 0) {
            m.danger = now(p) + 120;
            com.sincrown.sin.CombatHud.cast(p, "overload");
            ModSounds.envy(p, ModSounds.WARN);
            p.displayClientMessage(Component.translatable("envy.sincrown.warn"), true);
        }
    }

    static void vent(ServerPlayer p, boolean full) {
        var m = meter(p);
        if (m.danger > 0 && m.danger <= now(p)) { expire(p); return; }
        if (m.danger == 0 && !full) return;
        m.heat = 0;
        m.danger = 0;
        EnvyFx.ring(p, 1.3, .7, EnvyFx.JADE, 20);
        ModSounds.envy(p, ModSounds.BURST);
    }

    static void gold(ServerPlayer p, LivingEntity victim, boolean full) {
        if (!knows(p, "envy_awakening") || !GreedItems.equipped(p, GreedItems.MARK)) return;
        if (of(p).nextGold <= now(p)) {
            of(p).nextGold = now(p) + 80;
            GreedCombat.drop(p, victim, new ItemStack(Items.GOLD_NUGGET));
            SinResonanceManager.proc(p, victim, SinType.GREED);
        }
        if (full) GreedCombat.drop(p, victim, new ItemStack(GreedItems.COIN.get()));
    }

    private static String skill(ServerPlayer p, LivingEntity source) {
        if (PrideEcho.source(source)) return PrideEcho.SKILLS.get(of(p).prideRotation);
        if (LustEcho.source(source)) return LustEcho.SKILLS.get(of(p).lustRotation);
        if (SlothEcho.source(source)) return SlothEcho.SKILLS.get(of(p).slothRotation);
        if (GluttonyEcho.source(source)) return GluttonyEcho.SKILLS.get(of(p).feastRotation);
        if (WrathEcho.source(source)) return WrathEcho.SKILLS.get(of(p).wrathRotation);
        if (source instanceof GreedEcho echo) return echo.echoSkill(equipped(p, MASK) && of(p).recentPlunder > now(p));
        if (source instanceof ServerPlayer other) {
            for (String id : List.of("plunder_hand", "midas_touch", "hoard_vortex"))
                if (GreedState.knows(other, id)) return id;
        }
        return "";
    }

    private static void copy(ServerPlayer p, LivingEntity source) {
        String id = skill(p, source);
        if (id.isEmpty()) return;
        of(p).stolenSkill = id;
        of(p).stolenSkillUntil = now(p) + 240;
        if (PrideEcho.source(source)) {
            of(p).prideRotation ^= 1;
        } else if (LustEcho.source(source)) {
            of(p).lustRotation = (of(p).lustRotation + 1) % LustEcho.SKILLS.size();
        } else if (SlothEcho.source(source)) {
            of(p).slothRotation = (of(p).slothRotation + 1) % SlothEcho.SKILLS.size();
        } else if (GluttonyEcho.source(source)) {
            of(p).feastRotation = (of(p).feastRotation + 1) % GluttonyEcho.SKILLS.size();
        } else if (WrathEcho.source(source)) {
            of(p).wrathRotation = (of(p).wrathRotation + 1) % WrathEcho.SKILLS.size();
        } else if (source instanceof ServerPlayer other && hostile(p, other)) {
            SinEngine.update(other, d -> d.update(SinType.GREED, d.paths().get(SinType.GREED).delay(id, now(p) + 40)));
        }
    }

    static Runnable borrow(ServerPlayer p, LivingEntity aim) {
        if (!knows(p, "rivalry")) return null;
        var s = of(p);
        var source = aim instanceof ServerPlayer ally && p.isAlliedTo(ally) ? ally
                : s.rival != null && s.copyUntil > now(p) ? p.serverLevel().getPlayerByUUID(s.rival) : null;
        if (!(source instanceof ServerPlayer ally) || ally == p || !ally.isAlive() || ally.isSpectator()
                || !p.isAlliedTo(ally) || p.distanceToSqr(ally) > 144 || skill(p, ally).isEmpty()) return null;
        return () -> {
            copy(p, ally);
            if (PrideEcho.source(ally)) {
                s.alliedCrown = PrideEcho.sample(ally);
                s.alliedCrownUntil = now(p)+240;
            }
            if (WrathEcho.source(ally)) WrathState.lend(ally);
            if (SlothEcho.source(ally) || LustEcho.source(ally)) shield(ally, 6);
            if (GluttonyEcho.source(ally)) com.sincrown.gluttony.GluttonyState.shield(ally, 6);
            EnvyFx.arc(ally, p);
            ModSounds.envy(p, ModSounds.RIVAL);
        };
    }

    static void pilfer(ServerPlayer p, LivingEntity victim) {
        if (!cross(p)) {
            EnvyEssence.take(p, victim, PILFER);
            copy(p, victim);
        }
        float scale = active(p, "pilfer_boon");
        boolean taken = false;
        gold(p, victim, false);
        boolean copyEffect = !PrideEcho.source(victim) && !LustEcho.source(victim) && !SlothEcho.source(victim) && !GluttonyEcho.source(victim)
                && (cross(p) || !WrathEcho.source(victim));
        if (copyEffect) for (var effect : List.copyOf(victim.getActiveEffects())) {
            if (!effect.getEffect().value().isBeneficial() || p.hasEffect(effect.getEffect())) continue;
            int cap = Math.round((equipped(p, MASK) ? 320 : 240) * scale);
            int duration = effect.isInfiniteDuration() ? cap : Math.min(cap, effect.getDuration());
            var copy = new MobEffectInstance(effect.getEffect(), duration, effect.getAmplifier());
            if (!net.neoforged.neoforge.common.CommonHooks.canMobEffectBeApplied(p, copy, p) || !victim.removeEffect(effect.getEffect())) continue;
            if (p.addEffect(copy, p)) {
                of(p).borrowed.add(copy);
                taken = true;
            } else victim.addEffect(effect);
            break;
        }
        if (!taken && cross(p)) shield(p, 3);
        stolen(p, victim, 28, shadow(p, victim, SkillPower.pilfer(SkillPower.attack(p), equipped(p, MASK)) * scale));
        SinResonanceManager.skill(p, victim, SinType.ENVY);
    }

    static void drain(ServerPlayer p, LivingEntity victim, boolean authority, boolean dealtDamage) {
        if (authority) SinResonanceManager.imprint(p, victim, SinType.ENVY);
        float taken = Math.min(victim.getAbsorptionAmount(), (equipped(p, MASK) ? 4 : 2) * (authority ? (float)com.sincrown.data.SinWorldData.get(p.server).markMultiplier(p) : 1));
        if (taken > 0) {
            victim.setAbsorptionAmount(victim.getAbsorptionAmount() - taken);
            shield(p, taken);
            if (authority && GreedState.knows(p, "greed_awakening")) {
                GreedState.shield(p, taken);
                SinResonanceManager.proc(p, victim, SinType.ENVY);
            }
        } else EnvyEssence.take(p, victim, PASSIVE);
        stolen(p, victim, authority ? 20 : 14, dealtDamage);
    }

    static void strip(ServerPlayer p, LivingEntity victim) {
        if (victim instanceof com.sincrown.treasury.GildedSovereign boss) boss.fracture(p);
        if (victim instanceof com.sincrown.fissure.BloodFurnaceBehemoth boss) boss.fracture(p);
        com.sincrown.banquet.BanquetLink.intercept(p, victim);
        com.sincrown.slumber.DreamLink.intercept(p, victim);
        var t = victim.getData(TARGET);
        float scale = passive(p, "strip_armor");
        if (t.stripped >= 12 * scale) { t.stripUntil = now(p) + 160; return; }
        if (victim.getArmorValue() > 0 && victim.getAttribute(Attributes.ARMOR) != null) {
            t.stripped = Math.min(12 * scale, t.stripped + 2 * scale);
            attribute(victim, Attributes.ARMOR, "envy_strip", -t.stripped);
            shield(p, (equipped(p, MASK) ? 3 : 2) * scale);
            t.stripUntil = now(p) + 160;
            t.stripOwner = p.getUUID();
            ProcFeed.emit(p, "strip", t.stripped);
            SinResonanceManager.track(p, victim);
            com.sincrown.sin.CombatHud.hit(p, victim, "strip", 2 * scale, 0x2AD69F);
            if (victim instanceof com.sincrown.treasury.VaultWarden guard) guard.checkArmor();
            if (victim instanceof FacelessMimic boss) boss.stripped();
        } else if (cross(p)) shield(p, 2 * scale);
        else EnvyEssence.take(p, victim, PASSIVE);
        stolen(p, victim, 18, true);
    }

    static void transfer(ServerPlayer p, LivingEntity victim) {
        var s = of(p);
        if (s.nextTransfer > now(p) || !knows(p, "misfortune") || !hostile(p, victim)) return;
        for (var effect : List.copyOf(p.getActiveEffects())) {
            if (effect.getEffect().value().getCategory() != MobEffectCategory.HARMFUL) continue;
            if (!p.removeEffect(effect.getEffect())) continue;
            ProcFeed.emit(p, "transfer", 1);
            s.nextTransfer = now(p) + (cross(p) ? 160 : 80);
            var moved = cross(p) ? new MobEffectInstance(effect.getEffect(), effect.isInfiniteDuration() ? 100
                    : Math.max(1, effect.getDuration() / 2), effect.getAmplifier()) : new MobEffectInstance(effect);
            if (!victim.addEffect(moved, p)) {
                if (cross(p)) shield(p, 2 * passive(p, "misfortune"));
                else EnvyEssence.take(p, victim, PASSIVE);
                stolen(p, victim, 18, false);
            } else {
                EnvyFx.arc(p, victim);
                ModSounds.envy(victim, ModSounds.STEAL);
            }
            return;
        }
    }

    static void mimic(ServerPlayer p, LivingEntity victim) {
        EnvyEssence.take(p, victim, MIMICRY);
        copy(p, victim);
        stolen(p, victim, 36, shadow(p, victim, SkillPower.mimic(SkillPower.attack(p))));
        SinResonanceManager.skill(p, victim, SinType.ENVY);
        com.sincrown.sin.CrossSkills.crown(p, SinType.ENVY, of(p).ultimate);
        EnvyFx.ring(p, 3.5, .2, EnvyFx.RAGE, 36);
        ModSounds.envy(p, ModSounds.ULTIMATE);
    }

    static void rival(ServerPlayer p, ServerPlayer ally) {
        if (p == ally || !knows(p, "rivalry") || !ally.isAlive() || ally.isSpectator()
                || p.level() != ally.level() || p.distanceToSqr(ally) > 256 || of(p).nextCopy > now(p)) return;
        var s = of(p);
        if (cross(p)) {
            if (!p.isAlliedTo(ally) || !ally.isAlliedTo(p)) return;
            float factor = passive(p, "rivalry");
            s.copyUntil = now(p) + 240;
            s.nextCopy = now(p) + 360;
            attribute(p, Attributes.ATTACK_DAMAGE, "rivalry", 2 * factor);
            ProcFeed.emit(p, "rival", 2 * factor);
            shield(p, 4 * factor);
            EnvyFx.arc(ally, p);
            return;
        }
        s.copyUntil = of(ally).edgeUntil = now(p) + 240;
        s.nextCopy = now(p) + 360;
        if (p.isAlliedTo(ally) && (WrathEcho.source(ally) || GluttonyEcho.source(ally)
                || SlothEcho.source(ally) || LustEcho.source(ally) || PrideEcho.source(ally)))
            s.rival = ally.getUUID();
        if (p.isAlliedTo(ally) && GreedState.knows(ally, "greed_awakening")) {
            s.rival = ally.getUUID();
            var points = GreedState.effective(ally);
            for (var stat : GreedStat.values()) {
                int i = stat.ordinal();
                s.rivalryPoints[i] = Math.min(5, points[i] * .3);
                stat.mirror(p, s.rivalryPoints[i], true);
            }
            GreedState.bolster(ally, 4, 6);
        }
        var weapon = ally.getMainHandItem();
        double attack = weapon.getAttributeModifiers().modifiers().stream()
                .filter(entry -> entry.attribute().equals(Attributes.ATTACK_DAMAGE) && entry.slot().test(EquipmentSlot.MAINHAND))
                .mapToDouble(entry -> entry.modifier().amount()).sum();
        int enchantments = weapon.getTagEnchantments().entrySet().stream()
                .mapToInt(entry -> entry.getIntValue()).sum();
        double copied = Math.clamp(.35 * attack + .25 * enchantments, 1, 20);
        attribute(p, Attributes.ATTACK_DAMAGE, "rivalry", copied);
        ProcFeed.emit(p, "rival", (float)copied);
        attribute(ally, Attributes.ATTACK_SPEED, "observed_edge", .15);
        EnvyFx.arc(ally, p);
        ModSounds.envy(ally, ModSounds.RIVAL);
        ally.displayClientMessage(Component.translatable("envy.sincrown.edge"), true);
        p.displayClientMessage(Component.translatable("envy.sincrown.copy", ally.getDisplayName()), true);
    }

    static void targetTick(LivingEntity victim, long now) {
        var t = victim.getData(TARGET);
        EnvyEssence.expire(victim, t, now);
        if (t.stripUntil != 0 && now >= t.stripUntil) {
            attribute(victim, Attributes.ARMOR, "envy_strip", 0);
            t.stripped = 0;
            t.stripUntil = 0;
        }
        if (victim.tickCount % 20 == 0) {
            t.marks.values().removeIf(m -> now >= m.expires());
            if (t.marks.isEmpty() && t.loans.isEmpty() && t.stripped == 0 && now - t.lastHit > 120) victim.removeData(TARGET);
        }
    }

    private static void cleanup(ServerPlayer p, long time, boolean purge) {
        var s = of(p);
        if (s.shieldUntil != 0 && s.shieldUntil <= time) {
            float remaining = s.shield;
            s.shield = s.shieldUntil = 0;
            updateGuard(p, -remaining);
        }
        if (s.essence != null && s.essence.until <= time) EnvyEssence.release(p);
        if (s.stolenSkillUntil <= time) {
            s.stolenSkill = "";
            s.stolenSkillUntil = 0;
        }
        if (s.essence != null && p.tickCount % 4 == 0) EnvyEssence.markBonus(p);
        if (s.copyUntil != 0 && s.copyUntil <= time) {
            attribute(p, Attributes.ATTACK_DAMAGE, "rivalry", 0);
            s.copyUntil = 0;
            s.rival = null;
            java.util.Arrays.fill(s.rivalryPoints, 0);
            for (var stat : GreedStat.values()) stat.mirror(p, 0, true);
            if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
        }
        s.borrowed.removeIf(effect -> p.getEffect(effect.getEffect()) != effect);
        if (purge) {
            for (var effect : s.borrowed) p.removeEffect(effect.getEffect());
            s.borrowed.clear();
            s.recentPlunder = 0;
            GreedCombat.cancelEcho(p);
        }
    }

    static void clear(ServerPlayer p) {
        EnvyEssence.detach(p);
        cleanup(p, Long.MAX_VALUE, true);
        attribute(p, Attributes.ATTACK_SPEED, "observed_edge", 0);
        of(p).edgeUntil = 0;
    }

    static void expire(ServerPlayer p) {
        var s = of(p);
        var m = meter(p);
        long time = now(p);
        boolean burn = m.danger != 0 && time >= m.danger;
        if (s.edgeUntil != 0 && time >= s.edgeUntil) {
            attribute(p, Attributes.ATTACK_SPEED, "observed_edge", 0);
            s.edgeUntil = 0;
        }
        cleanup(p, time, false);
        if (!burn) return;
        m.danger = 0;
        m.heat = 0;
        EnvyFx.shatter(p);
        ModSounds.envy(p, ModSounds.BURST);
        p.hurt(new net.minecraft.world.damagesource.DamageSource(p.registryAccess().holderOrThrow(SHADOW)), 3);
        p.displayClientMessage(Component.translatable("envy.sincrown.burn"), true);
    }
}
