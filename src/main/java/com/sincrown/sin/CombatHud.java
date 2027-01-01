package com.sincrown.sin;

import com.sincrown.SinCrown;
import com.sincrown.registry.EnvyItems;
import com.sincrown.registry.GreedItems;
import com.sincrown.gluttony.GluttonyState;
import com.sincrown.registry.WrathItems;
import com.sincrown.skill.SkillTrees;
import com.sincrown.data.SinData;
import com.sincrown.envy.EnvyCombat;
import com.sincrown.greed.GreedState;
import com.sincrown.network.PlayerStatsHudPayload;
import com.sincrown.network.PlayerStatsHudPayload.Field;
import com.sincrown.network.SkillFeedbackS2CPayload;
import com.sincrown.wrath.WrathCombat;
import com.sincrown.wrath.WrathState;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.EnumMap;
import java.util.function.Supplier;
import static com.sincrown.network.PlayerStatsHudPayload.Field.*;

/** Only game-thread snapshots are authoritative. No combat state is reconstructed from client equipment. */
public final class CombatHud {
    private static final Supplier<AttachmentType<CombatHud>> STATE = SinData.TYPES.register("live_stats",
            () -> AttachmentType.builder(CombatHud::new).build());
    private PlayerStatsHudPayload last;
    private long active, pair, trinity;
    private boolean dirty;

    public static void register() {
        ProcFeed.register();
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) engage(p);
            if (e.getSource().getEntity() instanceof ServerPlayer p) engage(p);
        });
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || !p.isAlive()) return;
            ProcFeed.tick(p);
            var state = p.getData(STATE);
            if (state.last == null || state.dirty || p.tickCount % 5 == 0) {
                var next = snapshot(p);
                if (!next.equals(state.last)) PacketDistributor.sendToPlayer(p, next.delta(state.last));
                state.last = next;
                state.dirty = false;
            }
            if (p.tickCount % 20 == 0) Expedition.sync(p);
        });
    }

    /** Called once per hit from the shared health sample, before any chained attacks. */
    public static void damage(ServerPlayer p, LivingEntity target, DamageSource source, float lost) {
        if (!SinDamage.positive(lost) || !p.server.isSameThread() || !SinTargets.eligible(p, target)) return;
        // Keep the hit position even when a lethal hit removes the entity before the packet arrives.
        var head = target.position().add(0, target.getBbHeight(), 0);
        PacketDistributor.sendToPlayer(p, new SkillFeedbackS2CPayload(p.getId(), target.getId(), "damage_hit",
                damageColor(source), lost, p.position(), head, 0));
    }

    static int damageColor(DamageSource source) {
        // Reactions reuse vanilla-facing damage keys for armor rules, not necessarily for their origin.
        if (source instanceof SinResonanceManager.Burst burst)
            return burst.path == null ? 0xD893FF : SinPath.get(burst.path).accent();
        var key = source.typeHolder().unwrapKey().orElse(null);
        if (key == null || !SinCrown.MODID.equals(key.location().getNamespace())) return 0xFFFFFF;
        SinType path = switch (key.location().getPath()) {
            case "gluttony_maw", "gluttony_acid" -> SinType.GLUTTONY;
            case "sloth_pressure", "sloth_pierce", "sloth_arrow" -> SinType.SLOTH;
            case "vault_hit" -> SinType.GREED;
            case "lust_transfer", "lust_sting", "lust_strike", "lust_pierce" -> SinType.LUST;
            case "reflection" -> SinType.ENVY;
            case "wrath_flame", "wrath_pierce" -> SinType.WRATH;
            case "pride_pierce" -> SinType.PRIDE;
            default -> null;
        };
        return path == null ? 0xFFFFFF : SinPath.get(path).accent();
    }

    static void refresh(ServerPlayer p) {
        var next = snapshot(p);
        p.getData(STATE).last = next;
        PacketDistributor.sendToPlayer(p, next);
    }

    public static void reset(ServerPlayer p) {
        p.removeData(STATE);
        Guidance.reset(p);
    }

    private static void engage(ServerPlayer p) {
        var s = p.getData(STATE);
        s.active = p.level().getGameTime() + 120;
        s.dirty = true;
    }

    private static float seconds(long until, long now) { return Math.max(0, (until - now + 19) / 20); }
    private static float round(double value) { return (float)(Math.round(value * 100) / 100.0); }
    private static double bonus(ServerPlayer p, String id) {
        var modifier = p.getAttribute(Attributes.ATTACK_DAMAGE).getModifier(SinCrown.id(id));
        return modifier == null ? 0 : modifier.amount();
    }

    public static PlayerStatsHudPayload snapshot(ServerPlayer p) {
        var v = new EnumMap<Field, Float>(Field.class);
        var s = p.getData(STATE);
        long now = p.level().getGameTime();
        var greed = GreedState.panel(p);
        var power = WrathState.power(p);
        var borrowed = EnvyCombat.borrowedPower(p);
        double factor = (1 + power.attack()) * (1 + borrowed.attack()) * EnvyCombat.overloadFactor(p)
                * GreedState.edgeFactor(p) * CrossSkills.damageFactor(p) * (GluttonyState.frenzy(p) ? 1.15 : 1);
        // Loans, funded stats, rally and tempered edge are already in the attribute instance.
        var data = p.getData(com.sincrown.data.SinData.PLAYER);
        int branches = 0;
        if (data.mastered()) for (var owner : SinResonanceManager.PATHS) if (owner != data.main().get()) {
            for (var node : SkillTrees.get(owner).values()) if (node.slot() == 0 && data.hasSkill(owner, node.id())) branches++;
        }
        v.put(CROSS, (float)branches);
        v.put(RAW_ATTACK, SkillPower.attack(p));
        v.put(AFFINITY, GreedState.affinity(p));
        v.put(MAX_HP, p.getMaxHealth());
        v.put(MASK, EnvyItems.equipped(p, EnvyItems.MASK) ? 1f : 0f);
        v.put(LENS, GreedItems.equipped(p, GreedItems.MONOCLE) ? 1f : 0f);
        v.put(BRACE, WrathItems.equipped(p, WrathItems.VAMBRACE) ? 1f : 0f);
        v.put(ENVY_MARK, SinResonanceManager.wears(p, SinType.ENVY) ? 1f : 0f);
        v.put(GREED_MARK, SinResonanceManager.wears(p, SinType.GREED) ? 1f : 0f);
        v.put(WRATH_MARK, SinResonanceManager.wears(p, SinType.WRATH) ? 1f : 0f);
        v.put(BASE, round(p.getAttributeBaseValue(Attributes.ATTACK_DAMAGE)));
        v.put(FUNDED, round(bonus(p, "greed_stat_damage") + bonus(p, "envy_greed_drain_might")));
        v.put(STOLEN, round(bonus(p, "envy_essence") + bonus(p, "envy_greed_stat_might")));
        v.put(BORROW, round(borrowed.attack() * 100));
        v.put(FURNACE, round(power.attack() * 100));
        v.put(ATTACK, round(p.getAttributeValue(Attributes.ATTACK_DAMAGE) * factor));
        v.put(SPEED, round(p.getAttributeValue(Attributes.ATTACK_SPEED)));
        v.put(ARMOR, round(p.getAttributeValue(Attributes.ARMOR)));
        v.put(TOUGHNESS, round(p.getAttributeValue(Attributes.ARMOR_TOUGHNESS)));
        v.put(GUARD, round((1 - WrathState.incomingFactor(p) * (1 - GluttonyState.reduction(p))
                * (1 - com.sincrown.sloth.SlothState.reduction(p))) * 100));
        v.put(ABSORPTION, round(p.getAbsorptionAmount())); // includes Envy essence
        v.put(GOLD, round(GreedState.goldShield(p)));
        v.put(BLOOD, round(WrathState.bloodShield(p)));
        v.put(MAW_SHIELD, round(GluttonyState.shield(p)));
        v.put(MASS, round(GluttonyState.mass(p)));
        v.put(VARIETY, (float)GluttonyState.variety(p));
        v.put(MAW_SCALE, GluttonyState.targetScale(p));
        v.put(FEAST, GluttonyState.frenzy(p) ? 1f : 0f);
        v.put(ECLIPSE, GluttonyState.giant(p) ? 1f : 0f);
        v.put(GLUTTONY_MARK, SinResonanceManager.wears(p, SinType.GLUTTONY) ? 1f : 0f);
        v.put(SHIELD, round(v.get(ABSORPTION) + v.get(GOLD) + v.get(BLOOD) + v.get(MAW_SHIELD) + com.sincrown.sloth.SlothState.shield(p)));
        double base = p.getAttributeBaseValue(Attributes.MOVEMENT_SPEED);
        v.put(MOVE, base == 0 ? 0 : round((p.getAttributeValue(Attributes.MOVEMENT_SPEED) / base - 1) * 100));
        v.put(DAMAGE, round((factor - 1) * 100));
        v.put(WEALTH, greed == null ? 1 : round(greed.multiplier(now, data, com.sincrown.greed.GreedStat.MIGHT)));
        v.put(HEALTH, round(p.getHealth()));
        v.put(BUDGET, greed == null ? 0 : (float)greed.budget());
        v.put(FREE, greed == null ? 0 : (float)Math.max(0, greed.budget() - greed.used()));
        v.put(CAP, EnvyCombat.cap(p, false));
        v.put(ULT_CAP, EnvyCombat.cap(p, true));
        for (var cost : Field.COSTS) v.put(cost, 0f);
        for (var node : SkillTrees.get(SinType.WRATH).values()) if (node.slot() > 0)
            v.put(Field.COSTS[node.slot()-1], WrathCombat.price(p, WrathCombat.baseCost(p, node.action())));
        v.put(COMBAT, s.active > now ? 1f : 0f);
        v.put(OVERLOAD, seconds(EnvyCombat.overloadUntil(p), now));
        v.put(ESSENCE, seconds(EnvyCombat.essenceUntil(p), now));
        v.put(MIMICRY, seconds(EnvyCombat.ultimateUntil(p), now));
        v.put(RUSH, greed == null ? 0 : seconds(greed.rush(), now));
        v.put(CROWN, greed == null ? 0 : seconds(greed.crown(), now));
        v.put(VORTEX, seconds(GreedState.vortexUntil(p), now));
        v.put(INCARNATE, seconds(WrathState.incarnateUntil(p), now));
        v.put(ANVIL, seconds(WrathState.counterUntil(p), now));
        v.put(DUAL, seconds(CrossSkills.dualUntil(p), now));
        v.put(TEMPER, seconds(SinResonanceManager.edgeUntil(p), now));
        v.put(PAIR, seconds(s.pair, now));
        v.put(TRINITY, seconds(s.trinity, now));
        return new PlayerStatsHudPayload(true, v);
    }
    public static void cast(ServerPlayer p, String effect) {
        var path = p.getData(SinData.PLAYER).main().orElse(SinType.ENVY);
        int tint = switch (effect) {
            case "blood_cleave", "fissure_leap", "crimson_roar", "landing", "cataclysm_incarnate" -> 0xFF423D;
            case "inferno", "hoard_vortex", "plunder_hand", "midas_touch", "golden_sovereignty", "rush" -> 0xFFCA42;
            case "chain_shatter", "envy_phantom", "pilfer_boon" -> 0x2AD69F;
            case "dual", "pair" -> 0xD893FF;
            case "trinity" -> 0xB166FF;
            default -> SinPath.get(path).accent();
        };
        hit(p, p, effect, 0, tint);
    }

    static void resonance(ServerPlayer p, LivingEntity target, boolean triple, float amount, boolean primary) {
        var s = p.getData(STATE);
        if (triple) s.trinity = p.level().getGameTime() + 100;
        else s.pair = p.level().getGameTime() + 60;
        String effect = triple ? "trinity" : "pair";
        ProcFeed.emit(p, effect, amount);
        if (primary) hit(p, target, effect, amount, triple ? 0xB166FF : 0xD893FF);
        else {
            engage(p);
            PacketDistributor.sendToPlayer(p, new SkillFeedbackS2CPayload(p.getId(), p.getId(), effect,
                    triple ? 0xB166FF : 0xD893FF, 0, p.position(), p.position(), p.getYRot()));
        }
    }

    public static void hit(ServerPlayer p, LivingEntity target, String effect, float value, int tint) {
        if (p.level() != target.level() || !p.server.isSameThread()) return;
        engage(p);
        var msg = new SkillFeedbackS2CPayload(p.getId(), target.getId(), effect, tint, round(value),
                p.position(), target.getBoundingBox().getCenter(), p.getYRot());
        PacketDistributor.sendToPlayer(p, msg);
        for (var viewer : p.serverLevel().players()) if (viewer != p && p.distanceToSqr(viewer) <= 1024)
            PacketDistributor.sendToPlayer(viewer, msg);
    }
}
