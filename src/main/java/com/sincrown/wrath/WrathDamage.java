package com.sincrown.wrath;

import com.mojang.serialization.Codec;
import com.sincrown.SinCrown;
import com.sincrown.data.SinData;
import com.sincrown.greed.GreedCombat;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.SinEngine;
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
        if (!e.isAlive()) return false;
        var source = new DamageSource(p.registryAccess().holderOrThrow(piercing ? PIERCE : FLAME), p);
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
        if (!(src.getEntity() instanceof ServerPlayer p) || p == e || !p.isAlive() || p.isSpectator()
                || p.level() != e.level() || p.isAlliedTo(e)) return;
        float amount = event.getAmount();
        if (src.is(DamageTypes.PLAYER_ATTACK) || src.is(FLAME) || src.is(PIERCE))
            amount *= 1 + power(p).attack();
        if (knows(p, "execution_verdict") && e.getHealth() < e.getMaxHealth() * .35f) amount *= 1.3f;
        event.setAmount(amount);
        if (src.is(DamageTypeTags.BYPASSES_ARMOR) || !knows(p, "hemorrhage_edge")) return;
        var b = of(p).brands.get(e);
        if (b == null || b.count(now(p)) == 0 && b.molten <= now(p)) return;
        // Re-evaluate the armor curve at 80% armor without mutating anyone's attributes.
        event.addReductionModifier(DamageContainer.Reduction.ARMOR, (damage, reduction) -> {
            float raw = damage.getNewDamage();
            return Math.min(reduction, raw - CombatRules.getDamageAfterAbsorb(e, raw, src, e.getArmorValue() * .8f,
                    (float)e.getAttributeValue(Attributes.ARMOR_TOUGHNESS)));
        });
    }

    private static void block(LivingShieldBlockEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && event.getBlocked() && event.getBlockedDamage() > 0
                && p.getUseItem().is(Items.SHIELD) && knows(p, "undying_ember")) {
            of(p).grant(p, 1, false);
            sparks(p);
        }
    }

    private static float share(ServerPlayer ally, float damage, long time) {
        for (var p : ally.serverLevel().players()) {
            if (!teammate(ally, p, 12) || !knows(p, "blood_oath") || of(p).nextOath > time) continue;
            var s = of(p);
            s.nextOath = time + 60;
            float taken = damage * .25f * (1 - power(p).guard());
            p.setHealth(Math.max(1, p.getHealth() - taken));
            flashpoint(p);
            s.grant(p, 3, false);
            of(ally).grant(ally, 3, false);
            sparks(ally);
            return damage * .75f;
        }
        return damage;
    }

    private static void guard(LivingDamageEvent.Pre event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !p.isAlive() || p.isSpectator() || event.getNewDamage() <= 0
                || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        long time = now(p);
        float damage = event.getNewDamage() * (1 - power(p).guard())
                * (1 - com.sincrown.envy.EnvyCombat.borrowedPower(p).guard());
        if (!main(p) && !present(p)) {
            event.setNewDamage(share(p, damage, time));
            return;
        }
        var s = of(p);
        if (s.counter > time) {
            damage *= .5f;
            if (!s.retaliated) {
                s.retaliated = true;
                counter(p);
            }
        }
        damage = s.absorb(damage, time);
        if (damage > 0) damage = share(p, damage, time);
        // Vanilla consumes absorption just after this event. Do not spend a save on yellow hearts.
        float loss = Math.max(0, damage - p.getAbsorptionAmount());
        if (loss > 0 && p.getHealth() - loss <= 1 && s.incarnate > time && !s.saved) {
            explode(p);
            damage = p.getAbsorptionAmount();
        } else if (loss >= p.getHealth() && s.undying <= time && knows(p, "undying_ember")) {
            s.undying = time + 900;
            s.anchored = time + 40;
            p.setHealth(2);
            s.grant(p, 8, false);
            s.refresh(p);
            damage = p.getAbsorptionAmount();
            sparks(p);
            ModSounds.wrath(p, ModSounds.EMBER);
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
        var s = of(p);
        if (s.nextDrain <= now(p) && p.getHealth() < p.getMaxHealth() * .5f && knows(p, "hemorrhage_edge")) {
            s.nextDrain = now(p) + 20;
            p.heal(Math.min(3, dealt * .1f));
        }
    }

    private static void verdict(ServerPlayer p) {
        long time = now(p);
        SinEngine.update(p, d -> {
            var path = d.paths().get(SinType.WRATH);
            for (var entry : path.cooldowns().entrySet()) {
                long remaining = entry.getValue() - time;
                if (remaining > 0) path = path.refund(time, Math.round(remaining * .3f), entry.getKey());
            }
            return d.update(SinType.WRATH, path.withKarma((long)path.karma() + 4));
        });
        p.heal((p.getMaxHealth() - p.getHealth()) * .15f);
    }

    private static void defeat(LivingDeathEvent event) {
        var e = event.getEntity();
        if (!(event.getSource().getEntity() instanceof ServerPlayer p) || !main(p) || p.isSpectator()
                || !GreedCombat.hostile(p, e)) return;
        int reward = GreedCombat.elite(e) || boss(e) ? 12 : Math.clamp((int)(e.getMaxHealth() + e.getArmorValue()) / 10, 2, 6);
        SinEngine.karma(p, SinType.WRATH, reward, true);
        if (!boss(e) && knows(p, "execution_verdict")) verdict(p);
    }

    private static void hit(LivingDamageEvent.Post event) {
        var e = event.getEntity();
        float dealt = event.getNewDamage();
        if (event.getSource() instanceof com.sincrown.sin.SinResonanceManager.ReactionDamage || dealt <= 0 || !(event.getSource().getEntity() instanceof ServerPlayer p) || e.level() != p.level()
                || !p.isAlive() || p.isSpectator() || !GreedCombat.hostile(p, e)) return;
        if (boss(e) && knows(p, "execution_verdict")) {
            int band = Math.clamp((int)Math.floor(10 * (1 - e.getHealth() / e.getMaxHealth()) + .00001), 0, 10);
            int prior = Math.max(e.getData(VERDICT),
                    (int)Math.floor(10 * (1 - (e.getHealth() + dealt) / e.getMaxHealth()) + .00001));
            if (band > prior) {
                e.setData(VERDICT, band);
                for (int i = prior; i < band; i++) verdict(p);
            }
        }
        if (!event.getSource().is(DamageTypes.PLAYER_ATTACK)) return;
        var stack = p.getMainHandItem();
        if (stack.is(AXE.get())) stack.set(ENERGY.get(), Math.min(100, stack.getOrDefault(ENERGY.get(), 0) + 5));
        if (!main(p)) return;
        var s = of(p);
        long time = now(p);
        drain(p, dealt);
        if (s.incarnate > time) {
            p.heal(dealt * .12f);
            ring(p, 5, true);
            for (var other : nearby(p, 5, true)) strike(p, other, 4, false);
        }
        int bonus = s.frenzy > time ? 2 * s.primed : 0;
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
