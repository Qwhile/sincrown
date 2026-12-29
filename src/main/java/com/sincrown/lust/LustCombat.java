package com.sincrown.lust;

import com.mojang.serialization.Codec;
import com.sincrown.data.SinData;
import com.sincrown.registry.LustItems;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.*;
import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.*;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

public final class LustCombat {
    private LustCombat() {}
    private static final Supplier<AttachmentType<Long>> OATH = SinData.TYPES.register("lust_oath",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).copyOnDeath().build());

    public static void register() {
        LustState.register();
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.HIGHEST, LustCombat::incoming);
        bus.addListener(EventPriority.HIGHEST, LustCombat::weapon);
        bus.addListener((PlayerTickEvent.Post e) -> {
            if (e.getEntity() instanceof ServerPlayer p && (LustState.existing(p) != null
                    || p.getData(SinData.PLAYER).main().orElse(null) == SinType.LUST)) LustState.of(p).tick();
        });
        bus.addListener((PlayerEvent.StartTracking e) -> {
            if (e.getEntity() instanceof ServerPlayer viewer && e.getTarget() instanceof ServerPlayer caster
                    && LustState.existing(caster) != null) LustState.of(caster).track(viewer);
        });
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) LustState.clear(p); });
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) LustState.clear(p); });
        bus.addListener(EventPriority.LOWEST, (LivingDeathEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) LustState.clear(p);
            if (e.getSource() instanceof LustTransferDamage || !(e.getEntity().level() instanceof net.minecraft.server.level.ServerLevel level)) return;
            for (var caster : level.players()) {
                var s = LustState.existing(caster);
                if (s != null) s.death(s.raw(e.getEntity()), false);
            }
        });
    }

    private static void incoming(LivingIncomingDamageEvent event) {
        var src = event.getSource();
        var victim = event.getEntity();
        if (src instanceof LustTransferDamage) return;
        if (victim instanceof ServerPlayer player) {
            var state = LustState.existing(player);
            if (state != null && state.immuneEnd > state.now() && !src.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
                event.setCanceled(true);
                return;
            }
        }
        if (!(src.getEntity() instanceof ServerPlayer p) || src instanceof SinResonanceManager.ReactionDamage) return;
        var s = LustState.existing(p);
        if (s == null) return;
        var m = s.get(victim);
        if (m == null || m.shallow) return;
        boolean solo = s.marks().size() == 1;
        float bonus = s.awake() ? (solo ? .30f : .15f) * s.power() : 0;
        float vulnerability = s.vulnerability(m, solo);
        event.setAmount(event.getAmount() * (1 + bonus) * (1 + vulnerability));
    }

    private static void weapon(LivingDamageEvent.Post event) {
        var src = event.getSource();
        if (src instanceof SinResonanceManager.ReactionDamage || src.is(DamageTypes.THORNS)
                || !(src.getEntity() instanceof ServerPlayer p) || !p.isAlive() || p.isSpectator()) return;
        float amount = event.getNewDamage() + event.getReduction(DamageContainer.Reduction.ABSORPTION);
        var target = event.getEntity();
        if (!SinDamage.positive(amount) || target == p) return;
        if (LustState.existing(p) == null && !LustItems.mark(p)) return;
        var s = LustState.of(p);
        // An ordinary spell can activate the relic, but only a direct weapon hit charges or splashes.
        boolean melee = SinDamage.weapon(src) && src.getDirectEntity() == p;
        if (melee && s.raw(target) != null) {
            LustItems.recharge(p);
            var mark = s.get(target);
            if (mark != null && !mark.shallow) mark.add(amount * .25f);
        }
        s.shallow(target);
        if (!melee || s.dashEnd <= s.now()) return;
        s.dashEnd = 0;
        var marks = s.marks();
        float thread = s.passive("unbroken_thread");
        if (marks.size() == 1 && marks.getFirst().target() == target) {
            LustTransferDamage.hit(p, target, amount * .35f * thread, true, false);
            return;
        }
        for (var m : marks) if (m.target() != target)
            LustTransferDamage.hit(p, m.target(), amount * .30f * thread, true, false);
    }

    private static boolean excluded(ServerPlayer p, DamageSource src) {
        return src instanceof LustTransferDamage || src.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || src.is(DamageTypes.FELL_OUT_OF_WORLD) || src.is(DamageTypes.DROWN) || src.is(DamageTypes.IN_WALL)
                || src.is(DamageTypes.THORNS) || src.getEntity() == p || src.getDirectEntity() == p;
    }
    public static boolean beforeShields(ServerPlayer p, DamageSource src) {
        if (com.sincrown.pride.Pride.awake(p)) return true;
        var s = LustState.existing(p);
        return s != null && !excluded(p, src) && !s.marks().isEmpty();
    }

    /** Called once from WrathDamage.Pre, after every reduction and before any independent shield. */
    public static float redirect(ServerPlayer p, DamageSource src, float damage, float otherShields) {
        var s = LustState.existing(p);
        if (s == null || !SinDamage.positive(damage) || excluded(p, src)) return damage;
        var marks = s.marks();
        if (marks.isEmpty()) return damage;
        float portion = damage * s.rate(marks);
        if (damage - portion >= p.getHealth() + p.getAbsorptionAmount() + otherShields + s.shield()
                && s.passive("scapegoat_oath") > 0 && p.getData(OATH) <= s.now() && LustState.scale() > 0) {
            var chosen = marks.stream().max(Comparator.comparingDouble(m -> m.target().getHealth())).orElseThrow();
            p.setData(OATH, s.now() + (s.main() ? 900 : 1800));
            s.breakLink(chosen);
            float actual = LustTransferDamage.transfer(p, chosen.target(), damage);
            chosen.pulse(actual);
            s.broadcast(marks);
            p.setHealth(Math.min(4, p.getMaxHealth()));
            for (var enemy : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(5),
                    e -> SinTargets.canTarget(p, e) && p.distanceToSqr(e) <= 25))
                enemy.knockback(1.6, p.getX() - enemy.getX(), p.getZ() - enemy.getZ());
            ModSounds.lust(p, "oath");
            return 0;
        }
        if (portion <= 0) return damage;
        distribute(p, s, marks, portion);
        return damage - portion;
    }
    public static float absorb(ServerPlayer p, float amount) {
        var state = LustState.existing(p);
        return state == null ? amount : state.absorb(amount);
    }

    private static void distribute(ServerPlayer p, LustState s, List<CharmMark> marks, float portion) {
        int n = marks.size();
        CharmMark focus = marks.stream().filter(m -> m.focused > s.now()).findFirst().orElse(null);
        boolean mirrored = s.active();
        // Snapshot before any transfer awards karma. Allies always use the original split.
        boolean amplify = !mirrored || (n == 1 && SinTargets.isBoss(marks.getFirst().target()));
        float multiplier = amplify && s.main() && s.awake()
                ? (n == 1 ? 2.2f : 1.5f) * (float) KarmaScaling.primary(p, SinType.LUST) : 1;
        for (var m : marks) {
            var target = m.target();
            float share = 1;
            if (!mirrored && n > 1) {
                share = focus == null ? 1f / n : m == focus ? .70f : .30f / (n - 1);
            }
            if (!(target instanceof ServerPlayer ally && p.isAlliedTo(ally))) share *= multiplier;
            float actual = LustTransferDamage.transfer(p, target, portion * share);
            if (actual <= 0) continue;
            m.pulse(actual);
            if (!m.shallow) {
                m.add(mirrored && n == 1 && SinTargets.isBoss(target) ? actual * 1.5f : actual);
                s.transferred(target, actual);
                s.leech(target, actual);
            }
            if (!target.isAlive()) s.death(m, true);
        }
        s.broadcast(marks);
        ModSounds.lust(p, "transfer");
    }
}
