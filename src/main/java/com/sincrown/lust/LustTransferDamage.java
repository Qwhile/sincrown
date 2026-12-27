package com.sincrown.lust;

import com.sincrown.SinCrown;
import com.sincrown.sin.SinDamage;
import com.sincrown.sin.SinResonanceManager;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;

/** Settled hits use the normal hurt pipeline (including boss phases), never the weapon/proc path. */
public final class LustTransferDamage extends SinResonanceManager.ReactionDamage {
    private final ServerPlayer caster;
    private static final ResourceKey<DamageType> TRANSFER = key("transfer"), STING = key("sting"),
            STRIKE = key("strike"), PIERCE = key("pierce");
    private static ResourceKey<DamageType> key(String name) {
        return ResourceKey.create(Registries.DAMAGE_TYPE, SinCrown.id("lust_" + name));
    }

    private LustTransferDamage(ServerPlayer p, LivingEntity target, ResourceKey<DamageType> key) {
        // A friendly link is a cost, not a PvP attack. Keep attribution on mobs for boss contribution.
        super(p.registryAccess().holderOrThrow(key), key == STING || key == TRANSFER && target instanceof ServerPlayer ? null : p, true);
        caster = p;
    }

    @Override public net.minecraft.network.chat.Component getLocalizedDeathMessage(LivingEntity victim) {
        if (is(TRANSFER)) return net.minecraft.network.chat.Component.translatable("death.attack.sincrown.lust_transfer",
                victim.getDisplayName(), caster.getDisplayName());
        return super.getLocalizedDeathMessage(victim);
    }

    public static float hit(ServerPlayer p, LivingEntity target, float amount, boolean pierce, boolean finaleEligible) {
        return apply(p, target, amount, pierce ? PIERCE : STRIKE, finaleEligible);
    }
    static float transfer(ServerPlayer p, LivingEntity target, float amount) {
        return apply(p, target, amount, TRANSFER, false);
    }
    static void backlash(ServerPlayer p, float amount) {
        apply(p, p, Math.min(p.getHealth() - 1, amount), STING, false);
    }

    private static float apply(ServerPlayer p, LivingEntity target, float amount, ResourceKey<DamageType> key, boolean finale) {
        if (!p.server.isSameThread() || !SinDamage.positive(amount) || !target.isAlive() || target.level() != p.level()) return 0;
        var source = new LustTransferDamage(p, target, key);
        if (key == STRIKE || key == PIERCE) {
            var s = LustState.of(p);
            var m = s.get(target);
            if (m != null) amount *= 1 + s.vulnerability(m, s.active() && com.sincrown.sin.SinTargets.isBoss(target)
                    && s.marks().size() == 1);
        }
        float hp = target.getHealth(), absorption = target.getAbsorptionAmount();
        if (target instanceof EnderDragon dragon) dragon.hurt(dragon.head, source, amount);
        else target.hurt(source, amount);
        float loss = Math.max(0, hp - target.getHealth()) + Math.max(0, absorption - target.getAbsorptionAmount());
        // Transfer deaths settle after crediting this hit to pain. Other casters settle on their next tick.
        if (!target.isAlive() && key != TRANSFER && key != STING) {
            var state = LustState.of(p);
            state.death(state.raw(target), finale);
        }
        return loss;
    }
}
