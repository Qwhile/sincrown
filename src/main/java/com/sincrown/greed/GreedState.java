package com.sincrown.greed;

import com.sincrown.data.PathProgress;
import com.sincrown.data.SinData;
import com.sincrown.network.GreedHudPayload;
import com.sincrown.registry.GreedItems;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.SinEngine;
import com.sincrown.sin.SinType;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.network.PacketDistributor;

public final class GreedState {
    private static final Supplier<AttachmentType<GreedVault>> VAULT = SinData.TYPES.register("greed_vault",
            () -> AttachmentType.builder(GreedVault::new).serialize(GreedVault.CODEC).copyOnDeath().build());
    private static final Supplier<AttachmentType<GreedState>> STATE = SinData.TYPES.register("greed_state",
            () -> AttachmentType.builder(GreedState::new).build());

    int seized, target = -1, rating, probe;
    long nextHit, nextReaper, nextOre, nextDividend, nextBounty, bountyUntil, vortex, crown, shieldUntil, edge;
    long taxUntil;
    final double[] drain = new double[GreedStat.values().length];
    boolean bountyBonus;
    UUID bounty;
    float bountyHealth, shield;
    final List<ItemStack> windfall = new ArrayList<>();
    GreedHudPayload last;

    static void register() {} // Force registration before the attachment registry freezes.
    static GreedState of(ServerPlayer p) { return p.getData(STATE); }
    public static GreedVault vault(ServerPlayer p) { return p.getData(VAULT); }
    static long now(ServerPlayer p) { return p.server.overworld().getGameTime(); }
    public static boolean knows(ServerPlayer p, String id) {
        var d = p.getData(SinData.PLAYER);
        return d.main().orElse(null) == SinType.GREED && d.paths().get(SinType.GREED).unlocked().containsKey(id);
    }
    static boolean awake(ServerPlayer p) {
        return p.isAlive() && !p.isRemoved() && !p.isSpectator() && knows(p, "greed_awakening");
    }
    static boolean rich(ServerPlayer p) { return awake(p) && vault(p).rushUntil > now(p); }
    static boolean monocle(ServerPlayer p) { return GreedItems.equipped(p, GreedItems.MONOCLE); }

    public static void setSeizedWealth(ServerPlayer p, int amount) {
        if (!p.server.isSameThread()) return;
        of(p).seized = Math.max(0, amount);
        refresh(p);
    }

    private static int seized(ServerPlayer p) {
        var s = of(p);
        return (int)Math.min(Integer.MAX_VALUE, (long)s.seized + (s.taxUntil > now(p) ? 80 : 0));
    }

    public static int seizedWealth(ServerPlayer p) {
        return p.server.isSameThread() ? of(p).seized : 0;
    }

    public static void tax(ServerPlayer p) {
        if (!p.server.isSameThread() || !awake(p)) return;
        of(p).taxUntil = now(p) + 60;
        refresh(p);
    }

    public static void bolster(ServerPlayer p, int shield, int fever) {
        if (!p.server.isSameThread()) return;
        shield(p, shield);
        reward(p, 0, fever);
        refresh(p);
    }

    public static float goldShield(ServerPlayer p) {
        return p.server.isSameThread() && of(p).shieldUntil > now(p) ? of(p).shield : 0;
    }

    /** Current funded build, before any Envy drains. Never expose the mutable plan. */
    public static double[] effective(ServerPlayer p) {
        double[] points = new double[GreedStat.values().length];
        if (!p.server.isSameThread() || !awake(p)) return points;
        var v = vault(p);
        int available = budget(p);
        double factor = GreedHudPayload.multiplier(v.rushUntil, of(p).crown, now(p));
        for (int i = 0; i < points.length; i++) points[i] = GreedVault.active(v.allocation, available, i) * factor;
        return points;
    }

    /** Strongest live loan per stat, owned and expired by EnvyEssence. */
    public static void suppress(ServerPlayer p, double[] points) {
        if (!p.server.isSameThread() || points.length != GreedStat.values().length) return;
        var s = of(p);
        double[] original = effective(p);
        for (var stat : GreedStat.values()) {
            int i = stat.ordinal();
            s.drain[i] = Double.isFinite(points[i]) ? Math.clamp(points[i], 0, 6) : 0;
            stat.drain(p, s.drain[i], original[i]);
        }
    }

    static int budget(ServerPlayer p) {
        return GreedVault.budget(vault(p).total(p) - seized(p), monocle(p));
    }

    static boolean allocate(ServerPlayer p, int index, int count) {
        if (!awake(p) || index < 0 || index >= GreedStat.values().length || (count != 1 && count != 5)) return false;
        var plan = vault(p).allocation;
        if (budget(p) - GreedVault.used(plan) < count || plan.get(index) + count > GreedStat.values()[index].cap) return false;
        plan.set(index, plan.get(index) + count);
        refresh(p);
        ModSounds.greed(p, ModSounds.ALLOCATE);
        return true;
    }

    static void reward(ServerPlayer p, int karma, int heat) {
        if (!awake(p)) return;
        if (karma > 0) SinEngine.karma(p, SinType.GREED, karma, true);
        var v = vault(p);
        if (v.rushUntil != 0) return;
        v.fever = Math.min(100, v.fever + heat);
        if (v.fever == 100) {
            v.rushUntil = now(p) + (monocle(p) ? 160 : 120);
            ModSounds.greed(p, ModSounds.FEVER);
            p.displayClientMessage(Component.translatable("vault.sincrown.rush"), true);
            refresh(p);
        }
    }

    public static void shield(ServerPlayer p, float amount) {
        if (!p.server.isSameThread() || !Float.isFinite(amount) || amount <= 0) return;
        var s = of(p);
        s.shield = Math.min(24, amount + (s.shieldUntil > now(p) ? s.shield : 0));
        s.shieldUntil = now(p) + 120;
    }

    static void settle(ServerPlayer p) {
        if (!rich(p)) return;
        var v = vault(p);
        v.fever = 0;
        v.rushUntil = 0;
        shield(p, 6);
        ModSounds.greed(p, ModSounds.ALLOCATE);
        refresh(p);
    }

    static void checkPressure(ServerPlayer p) {
        if (!p.hasData(VAULT)) return;
        var v = vault(p);
        if (v.rushUntil == 0 || v.rushUntil > now(p)) return;
        v.rushUntil = 0;
        v.fever = 0;
        of(p).shield = 0;
        of(p).shieldUntil = 0;
        refresh(p);
        if (p.getHealth() > 1) p.hurt(p.damageSources().magic(), Math.min(3, p.getHealth() - 1));
        p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60));
        ModSounds.greed(p, ModSounds.PRESSURE);
        p.displayClientMessage(Component.translatable("vault.sincrown.pressure"), true);
    }

    public static void refresh(ServerPlayer p) {
        boolean awakened = awake(p);
        boolean gifted = !awakened && p.isAlive() && !p.isSpectator() && knows(p, PathProgress.SOVEREIGNTY);
        if (!awakened && !gifted) {
            if (p.hasData(STATE) && of(p).last != null) clear(p);
            return;
        }
        var s = of(p);
        if (gifted && s.last != null && !s.last.plan().isEmpty()) {
            clear(p);
            s = of(p);
        }
        var v = vault(p);
        var hud = new GreedHudPayload(v.total(p), seized(p), monocle(p), awakened ? List.copyOf(v.allocation) : List.of(), v.auto,
                v.fever, v.rushUntil, s.crown, s.bountyUntil, s.target, s.rating, s.shield, s.shieldUntil);
        if (awakened) for (var stat : GreedStat.values()) {
            int active = GreedVault.active(hud.plan(), hud.budget(), stat.ordinal());
            double points = active * hud.multiplier(now(p));
            stat.apply(p, points);
            stat.drain(p, s.drain[stat.ordinal()], points);
        }
        if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
        if (!hud.equals(s.last)) {
            PacketDistributor.sendToPlayer(p, hud);
            s.last = hud;
        }
    }

    static void clear(ServerPlayer p) {
        for (var stat : GreedStat.values()) {
            stat.apply(p, 0);
            stat.drain(p, 0, 0);
        }
        if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
        p.removeData(STATE);
    }
}
