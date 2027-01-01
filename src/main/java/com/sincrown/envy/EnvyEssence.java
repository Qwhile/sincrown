package com.sincrown.envy;

import com.sincrown.sin.ProcFeed;
import com.sincrown.sin.SinTargets;
import static com.sincrown.envy.EnvyBenefits.attribute;
import static com.sincrown.envy.EnvyState.*;
import static com.sincrown.registry.EnvyItems.*;
import static net.minecraft.world.entity.ai.attributes.Attributes.*;

import com.sincrown.SinCrown;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.data.SinWorldData;
import com.sincrown.wrath.WrathEcho;
import com.sincrown.gluttony.GluttonyEcho;
import com.sincrown.sloth.SlothEcho;
import com.sincrown.lust.LustEcho;
import com.sincrown.pride.PrideEcho;
import com.sincrown.garden.GardenMob;
import com.sincrown.slumber.SlumberMob;
import com.sincrown.wrath.WrathState;
import com.sincrown.greed.*;
import com.sincrown.registry.GreedItems;
import java.util.List;
import java.util.Arrays;
import java.lang.ref.WeakReference;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;

/** One short-lived stat transfer per player. No changes to base values or saved modifiers. */
final class EnvyEssence {
    private static final String KEY = "envy_essence";
    private record Share(double attack, double defense, double hp, int maxAttack, int maxArmor, int maxToughness, int maxGuard) {}
    private static final Share NORMAL = new Share(.40, .35, .16, 16, 12, 6, 18);
    private static final Share MASKED = new Share(.50, .45, .22, 22, 16, 8, 25);
    private static final Share ULTIMATE = new Share(.65, .60, .32, 32, 22, 12, 64);
    private final WeakReference<LivingEntity> source;
    private final WeakReference<ServerPlayer> borrower;
    final double[] greed = new double[GreedStat.values().length];
    final WrathState.Power power;
    final GluttonyEcho.FeastPower feast;
    long until;
    final double attack, toughness;
    final double armor;
    final float life;

    static double scale(ServerPlayer p) {
        return SinCrownConfig.ENVY_ESSENCE.get() * com.sincrown.sin.KarmaScaling.primary(p, com.sincrown.sin.SinType.ENVY);
    }
    float remaining;

    static double limit(int bonus, boolean masked, boolean ultimate) {
        return (ultimate ? ULTIMATE : masked ? MASKED : NORMAL).maxAttack + bonus * (ultimate ? 2 : masked ? 1.5 : 1);
    }

    private EnvyEssence(ServerPlayer p, LivingEntity victim, long until, boolean masked, boolean ultimate, boolean borrow) {
        this.source = new WeakReference<>(victim);
        this.borrower = new WeakReference<>(p);
        this.until = until;
        feast = borrow && GluttonyEcho.source(victim) ? GluttonyEcho.sample(victim) : null;
        power = !borrow ? WrathState.NONE : PrideEcho.source(victim) ? PrideEcho.sample(victim)
                : LustEcho.source(victim) ? LustEcho.sample(victim)
                : SlothEcho.source(victim) ? SlothEcho.sample(victim) : WrathEcho.sample(victim);
        var share = ultimate ? ULTIMATE : masked ? MASKED : NORMAL;
        double baseAttack = original(victim, ATTACK_DAMAGE);
        // Ranged mobs and ritual mirrors may have no attack attribute at all.
        double hit = baseAttack > 0 ? baseAttack * share.attack : masked ? 3 : 2;
        int bonus = SinWorldData.get(p.server).tier(p) - 1;
        double scale = scale(p) * SinWorldData.get(p.server).markMultiplier(p);
        attack = feast != null ? feast.attack() : Math.clamp(tenths(hit), ultimate ? 3 : 0.1, limit(bonus, masked, ultimate)) * scale;
        armor = feast != null ? feast.armor() : scale * Math.clamp(Math.round(original(victim, ARMOR) * share.defense),
                ultimate ? 4 : 0, share.maxArmor + bonus);
        toughness = feast != null ? 0 : scale * Math.min(tenths(original(victim, ARMOR_TOUGHNESS) * share.defense), share.maxToughness + bonus * .5);
        life = feast != null ? (float)feast.health() : (float)(scale * Math.clamp(Math.round(original(victim, MAX_HEALTH) * share.hp), 1, share.maxGuard + bonus));
        remaining = life;
        if (feast != null || !EnvyCombat.knows(p, "envy_awakening")) return;
        if (victim instanceof ServerPlayer rival) {
            double[] funded = GreedState.effective(rival);
            for (int i = 0; i < greed.length; i++) greed[i] = Math.min(6, funded[i] * (ultimate ? .5 : masked ? .4 : .3));
        } else if (victim instanceof GreedEcho echo) {
            for (var stat : GreedStat.values()) greed[stat.ordinal()] = echo.points(stat, ultimate ? 4 : masked ? 3 : 2);
        }
    }

    private static double tenths(double value) { return Math.round(value * 10) / 10.0; }

    /** Sample the real gear, potion and tier modifiers before our own drain, even for the fourth thief. */
    static double original(LivingEntity entity, Holder<Attribute> type) {
        var stat = entity.getAttribute(type);
        if (stat == null) return 0;
        var key = SinCrown.id(drainKey(entity));
        var strip = SinCrown.id("envy_strip");
        if (!(entity instanceof ServerPlayer) && !stat.hasModifier(key) && !stat.hasModifier(strip)) return Double.isFinite(stat.getValue()) ? stat.getValue() : 0;
        var copy = new AttributeInstance(type, ignored -> {});
        copy.replaceFrom(stat);
        copy.removeModifier(key);
        copy.removeModifier(strip);
        if (entity instanceof ServerPlayer) {
            copy.removeModifier(SinCrown.id(KEY));
            for (var bonus : GreedStat.values()) {
                copy.removeModifier(SinCrown.id("envy_greed_drain_" + bonus.key()));
                copy.removeModifier(SinCrown.id("envy_greed_stat_" + bonus.key()));
                copy.removeModifier(SinCrown.id("rival_greed_stat_" + bonus.key()));
            }
        }
        return Double.isFinite(copy.getValue()) ? copy.getValue() : 0;
    }

    private static String drainKey(LivingEntity victim) {
        // A player may simultaneously hold a positive essence and be someone else's target.
        return victim instanceof ServerPlayer ? "envy_essence_drain" : KEY;
    }

    enum Trigger { PASSIVE, PILFER, MIMICRY }

    static void take(ServerPlayer p, LivingEntity victim, Trigger trigger) {
        // A lethal hit can still settle the essence of its already selected mob.
        if (!p.server.isSameThread() || !SinTargets.eligible(p, victim)
                || victim instanceof ServerPlayer && !victim.isAlive()) return;
        var s = of(p);
        long time = EnvyCombat.now(p);
        boolean ultimate = trigger == Trigger.MIMICRY;
        boolean masked = equipped(p, MASK);
        // A stray hit must not replace a selected target or refill its entire health share.
        if (!ultimate && (s.ultimate > time || (trigger == Trigger.PASSIVE && s.essence != null && s.essence.until > time))) {
            EnvyBenefits.shield(p, masked ? 2 : 1);
            return;
        }
        // Replacing a loan on the same victim is one change of ceiling, not a heal followed by a drain.
        release(p, victim);
        boolean extended = ultimate || GluttonyEcho.source(victim) || SlothEcho.source(victim) || LustEcho.source(victim) || PrideEcho.source(victim);
        var loan = new EnvyEssence(p, victim, time + (extended ? 240 : 200), masked, ultimate,
                trigger != Trigger.PASSIVE && EnvyCombat.knows(p, "envy_awakening"));
        if (trigger != Trigger.PASSIVE) s.alliedCrownUntil = 0;
        s.essence = loan;
        ProcFeed.emit(p, "essence", (float)loan.attack, loan.life);
        com.sincrown.sin.CombatHud.hit(p, victim, "steal", (float)loan.attack, 0x2AD69F);
        for (var stat : GreedStat.values()) stat.mirror(p, loan.greed[stat.ordinal()], false);
        markBonus(p);
        if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
        if (ultimate) s.ultimate = loan.until;
        attribute(p, ATTACK_DAMAGE, KEY, loan.attack);
        attribute(p, ARMOR, KEY, loan.armor);
        attribute(p, ARMOR_TOUGHNESS, KEY, loan.toughness);
        if (com.sincrown.pride.Pride.aegis(p,loan.life)) loan.remaining = 0;
        else EnvyBenefits.grantEssenceGuard(p, loan.life);
        if (!SinTargets.isBoss(victim) && !(victim instanceof ServerPlayer
                && (WrathEcho.source(victim) || GluttonyEcho.source(victim) || SlothEcho.source(victim) || LustEcho.source(victim) || PrideEcho.source(victim)))) {
            var t = victim.getData(TARGET);
            t.loans.put(p.getUUID(), loan);
            weaken(victim, t);
        }
    }

    static void markBonus(ServerPlayer p) {
        boolean active = of(p).essence != null && GreedItems.equipped(p, GreedItems.MARK);
        attribute(p, LUCK, "greed_boon", active ? 1 : 0);
        attribute(p, MOVEMENT_SPEED, "greed_boon", active ? .1 : 0);
    }

    static List<Double> summary(EnvyState s) {
        var totals = s.rivalryPoints.clone();
        if (s.essence != null) for (int i = 0; i < totals.length; i++) totals[i] += s.essence.greed[i];
        return Arrays.stream(totals).sum() == 0 ? List.of() : Arrays.stream(totals).boxed().toList();
    }

    static void detach(ServerPlayer victim) {
        if (!victim.hasData(TARGET)) return;
        var t = victim.getData(TARGET);
        for (var loan : List.copyOf(t.loans.values())) {
            var thief = loan.borrower.get();
            if (thief != null && of(thief).essence == loan) release(thief);
        }
        t.loans.clear();
        weaken(victim, t);
        attribute(victim, ARMOR, "envy_strip", 0);
        victim.removeData(TARGET);
    }

    static void release(ServerPlayer p) {
        release(p, null);
    }

    private static void release(ServerPlayer p, LivingEntity replacement) {
        var s = of(p);
        var loan = s.essence;
        if (loan == null) return;
        s.essence = null;
        for (var stat : GreedStat.values()) stat.mirror(p, 0, false);
        markBonus(p);
        if (replacement == null && p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
        s.ultimate = 0;
        s.echoes.clear();
        attribute(p, ATTACK_DAMAGE, KEY, 0);
        attribute(p, ARMOR, KEY, 0);
        attribute(p, ARMOR_TOUGHNESS, KEY, 0);
        EnvyBenefits.updateGuard(p, -loan.remaining);
        var victim = loan.source.get();
        if (victim != null && victim != replacement && victim.isAlive() && victim.hasData(TARGET)) {
            var t = victim.getData(TARGET);
            if (t.loans.remove(p.getUUID(), loan)) weaken(victim, t);
        }
    }

    static void expire(LivingEntity victim, Target t, long time) {
        if (!t.loans.isEmpty() && t.loans.values().removeIf(loan -> loan.until <= time)) weaken(victim, t);
    }

    // Allies receive full independent bonuses, but only the strongest drain per stat affects the mob.
    private static void weaken(LivingEntity victim, Target t) {
        if (victim instanceof WrathEcho || victim instanceof GluttonyEcho || victim instanceof SlumberMob || victim instanceof GardenMob) return;
        double attack = 0, toughness = 0;
        double armor = 0, life = 0;
        double[] drain = new double[GreedStat.values().length];
        for (var loan : t.loans.values()) {
            for (int i = 0; i < drain.length; i++) drain[i] = Math.max(drain[i], loan.greed[i]);
            attack = Math.max(attack, loan.attack);
            armor = Math.max(armor, loan.armor);
            toughness = Math.max(toughness, loan.toughness);
            life = Math.max(life, loan.life);
        }
        var key = drainKey(victim);
        attribute(victim, ATTACK_DAMAGE, key, -Math.min(attack, original(victim, ATTACK_DAMAGE)));
        attribute(victim, ARMOR, key, -Math.min(armor, original(victim, ARMOR)));
        attribute(victim, ARMOR_TOUGHNESS, key, -Math.min(toughness, original(victim, ARMOR_TOUGHNESS)));
        // Restore only HP actually displaced by the temporary ceiling, never damage taken in combat.
        float previousMax = victim.getMaxHealth();
        float previousHp = victim.getHealth();
        if (victim instanceof ServerPlayer player) GreedState.suppress(player, drain);
        attribute(victim, MAX_HEALTH, key, -Math.min(life, Math.max(0, original(victim, MAX_HEALTH) - drain[GreedStat.LIFE.ordinal()] * 3 - 1)));
        if (!victim.isAlive()) return;
        float returned = Math.min(t.displaced, Math.max(0, victim.getMaxHealth() - previousMax));
        victim.setHealth(previousHp + returned);
        t.displaced = t.loans.isEmpty() ? 0 : t.displaced - returned + Math.max(0, previousHp - victim.getMaxHealth());
    }
}
