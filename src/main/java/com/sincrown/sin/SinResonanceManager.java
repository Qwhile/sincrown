package com.sincrown.sin;

import com.sincrown.api.event.SinResonanceEvent;
import com.sincrown.registry.Milestones;
import com.sincrown.data.SinData;
import com.sincrown.gluttony.GluttonyState;
import com.sincrown.gluttony.GluttonyDamage;
import com.sincrown.sloth.SlothKarma;
import com.sincrown.lust.LustState;
import com.sincrown.sloth.SlothDamage;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.SinCrown;
import com.sincrown.wrath.WrathState;
import com.sincrown.wrath.WrathCombat;
import com.sincrown.registry.WrathItems;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import com.sincrown.registry.ModSounds;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.sincrown.envy.EnvyCombat;
import com.sincrown.greed.GreedCombat;
import com.sincrown.greed.GreedState;
import com.sincrown.registry.EnvyItems;
import com.sincrown.registry.GreedItems;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import com.sincrown.pride.Pride;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.common.NeoForge;

public final class SinResonanceManager {
    private record Mark(UUID owner, SinType path, long expires) {}
    private static final int WINDOW = 120;
    static final List<SinType> PATHS = List.of(SinType.ENVY, SinType.GREED, SinType.WRATH, SinType.GLUTTONY, SinType.SLOTH, SinType.LUST);
    // Keep the legacy two-hit sequence separate: its 3s lock must never swallow the third player.
    private static final class Pool {
        final Map<SinType, Mark> mains = new EnumMap<>(SinType.class);
        final Map<SinType, Mark> echoes = new EnumMap<>(SinType.class);
        final Map<SinType, Mark> mixed = new EnumMap<>(SinType.class);
        final Map<UUID, Pool> sovereigns = new java.util.HashMap<>();
        int rotation;
        Mark relay, proc, castPartner;
        long pairReady, trinityReady, vulnerable;
    }

    // A short-lived combat mark must not survive a mob unloading, dying or being copied.
    private static final Supplier<AttachmentType<Pool>> MARK =
            SinData.TYPES.register("resonance", () -> AttachmentType.builder(Pool::new).build());

    private record Pair(SinType first, SinType second) {
        static Pair of(SinType a, SinType b) { return a.compareTo(b) < 0 ? new Pair(a,b) : new Pair(b,a); }
    }
    @FunctionalInterface private interface Reaction {
        void apply(ServerPlayer attacker, ServerPlayer partner, LivingEntity target, float amount);
    }
    private static final Map<Pair, Reaction> REACTIONS = Map.ofEntries(
            Map.entry(Pair.of(SinType.SLOTH, SinType.ENVY), (p, ally, e, amount) -> slumber(p, ally, e, amount, SinType.ENVY)),
            Map.entry(Pair.of(SinType.SLOTH, SinType.GREED), (p, ally, e, amount) -> slumber(p, ally, e, amount, SinType.GREED)),
            Map.entry(Pair.of(SinType.SLOTH, SinType.WRATH), (p, ally, e, amount) -> slumber(p, ally, e, amount, SinType.WRATH)),
            Map.entry(Pair.of(SinType.SLOTH, SinType.GLUTTONY), (p, ally, e, amount) -> slumber(p, ally, e, amount, SinType.GLUTTONY)),
            Map.entry(Pair.of(SinType.GLUTTONY, SinType.ENVY), (p, ally, e, amount) -> feast(p, ally, e, amount, SinType.ENVY)),
            Map.entry(Pair.of(SinType.GLUTTONY, SinType.GREED), (p, ally, e, amount) -> feast(p, ally, e, amount, SinType.GREED)),
            Map.entry(Pair.of(SinType.GLUTTONY, SinType.WRATH), (p, ally, e, amount) -> feast(p, ally, e, amount, SinType.WRATH)),
            Map.entry(Pair.of(SinType.ENVY, SinType.GREED), SinResonanceManager::gilded),
            Map.entry(Pair.of(SinType.WRATH, SinType.ENVY), (p, ally, e, amount) -> forge(p, ally, e, amount, true)),
            Map.entry(Pair.of(SinType.WRATH, SinType.GREED), (p, ally, e, amount) -> forge(p, ally, e, amount, false)),
            Map.entry(Pair.of(SinType.LUST, SinType.ENVY), (p, ally, e, amount) -> garden(p, ally, e, amount, SinType.ENVY)),
            Map.entry(Pair.of(SinType.LUST, SinType.GREED), (p, ally, e, amount) -> garden(p, ally, e, amount, SinType.GREED)),
            Map.entry(Pair.of(SinType.LUST, SinType.WRATH), (p, ally, e, amount) -> garden(p, ally, e, amount, SinType.WRATH)),
            Map.entry(Pair.of(SinType.LUST, SinType.GLUTTONY), (p, ally, e, amount) -> garden(p, ally, e, amount, SinType.GLUTTONY)),
            Map.entry(Pair.of(SinType.LUST, SinType.SLOTH), (p, ally, e, amount) -> garden(p, ally, e, amount, SinType.SLOTH)));
    private static final Supplier<AttachmentType<Long>> EDGE = SinData.TYPES.register("tempered_edge",
            () -> AttachmentType.builder(() -> 0L).build());

    public static void proc(ServerPlayer p, LivingEntity target, SinType path) {
        if (imprint(p, target, path)) target.getData(MARK).proc = target.getData(MARK).echoes.get(path);
    }

    public static boolean imprint(ServerPlayer p, LivingEntity target, SinType path) {
        if (!valid(p, target) || SinTargets.resonanceImmune(target) || !wears(p, path)) return false;
        // The sovereign reads equipped slots directly; never overwrite another player’s proc.
        if (p.getData(SinData.PLAYER).main().orElse(null)==SinType.PRIDE) return false;
        track(p, target);
        target.getData(MARK).echoes.put(path, new Mark(p.getUUID(), path, p.level().getGameTime() + WINDOW));
        return true;
    }

    // Direct casts (including borrowed actions) can contribute without treating every reflected ray as a melee hit.
    public static void skill(ServerPlayer p, LivingEntity target, SinType path) {
        if (!valid(p, target)) return;
        Pride.touch(p,target);
        CrownEffects.aim(p, target);
        if (SinTargets.resonanceImmune(target)) return;
        var data = p.getData(SinData.PLAYER);
        var main = data.main().orElse(null);
        if (main == SinType.PRIDE) { sovereign(p,target); return; }
        if (main == null || !PATHS.contains(main)) return;
        var pool = target.getData(MARK);
        long time = target.level().getGameTime();
        boolean mixed = path != main && data.mastered() && data.carries(path);
        if (mixed) pool.mixed.put(path, new Mark(p.getUUID(), path, time + WINDOW));
        else if (path != main) imprint(p, target, path);
        boolean primed = pool.relay != null && directRelay(pool.relay.path()) && owner(pool.relay, target, time) != null;
        boolean proc = pool.proc != null && directRelay(pool.proc.path()) && pool.proc.owner().equals(p.getUUID())
                && pool.proc.expires() > time && wears(p, pool.proc.path());
        if (path == main && (main == SinType.GLUTTONY || directRelay(main) || primed || proc)) {
            hit(p, target);
            return;
        }
        if (recordHit(p, target, main, pool, time) || time < pool.pairReady) return;
        if (mixed) pair(p, null, target, Pair.of(main, path), pool, time);
        // Let a subsequent Sloth or Lust hit consume a cast without disrupting the gold-shell combo.
        else if (path == main) pool.castPartner = pool.mains.get(main);
    }

    private static boolean directRelay(SinType path) { return path == SinType.SLOTH || path == SinType.LUST; }

    private static SinResonanceEvent event(SinResonanceEvent.Phase phase, ServerPlayer p, LivingEntity target,
            Set<SinType> paths, Set<ServerPlayer> players, float amount) {
        if (phase == SinResonanceEvent.Phase.POST) Pride.resonance(p,paths);
        else if (p.getData(SinData.PLAYER).hasSkill(SinType.PRIDE,"absolute_contempt"))
            amount *= KarmaScaling.primary(p,SinType.PRIDE);
        var event = new SinResonanceEvent(phase, p, target, paths, players, SinDamage.positive(amount) ? amount : 0);
        NeoForge.EVENT_BUS.post(event);
        return event;
    }

    private static boolean pair(ServerPlayer p, ServerPlayer ally, LivingEntity target, Pair pair, Pool pool, long now) {
        var reaction = REACTIONS.get(pair);
        if (reaction == null) return false;
        pool.pairReady = now + 60;
        pool.relay = pool.proc = pool.castPartner = null;
        var paths = Set.of(pair.first(), pair.second());
        var players = ally == null ? Set.of(p) : Set.of(p, ally);
        var pre = event(SinResonanceEvent.Phase.PRE, p, target, paths, players, damage(p, target, ally == null));
        float before = target.getHealth();
        reaction.apply(p, ally, target, pre.getDamage());
        float loss = Math.max(0, before - target.getHealth());
        CombatHud.resonance(p, target, false, loss, true);
        if (ally != null) CombatHud.resonance(ally, target, false, loss, false);
        CrossSkills.resonated(p, ally);
        event(SinResonanceEvent.Phase.POST, p, target, paths, players, loss);
        return true;
    }

    // Both types pierce armor and immunity frames. Tag the extra hit to prevent recursion.
    public static class ReactionDamage extends DamageSource {
        private final boolean settled;
        private ReactionDamage(ServerPlayer p, net.minecraft.resources.ResourceKey<net.minecraft.world.damagesource.DamageType> type, boolean settled) {
            this(p.registryAccess().holderOrThrow(type), p, settled);
        }
        protected ReactionDamage(net.minecraft.core.Holder<net.minecraft.world.damagesource.DamageType> type,
                                 ServerPlayer owner, boolean settled) {
            super(type, owner);
            this.settled = settled;
        }
    }

    public static ReactionDamage slothMark(ServerPlayer p) {
        return new ReactionDamage(p, SlothDamage.PIERCE, false);
    }

    // A delayed copy already contains the original hit's bonuses and vulnerability.
    public static boolean settled(DamageSource source) {
        return source instanceof ReactionDamage extra && extra.settled;
    }

    public static boolean echo(ServerPlayer p, LivingEntity target, float damage) {
        if (!valid(p, target) || !SinDamage.positive(damage)) return false;
        var source = new ReactionDamage(p, EnvyCombat.SHADOW, true);
        return target instanceof EnderDragon d ? d.hurt(d.head, source, damage) : target.hurt(source, damage);
    }

    private static void burst(ServerPlayer p, LivingEntity target, float damage, boolean fire) {
        if (SinTargets.resonanceImmune(target) || !SinDamage.positive(damage)) return;
        burstRaw(p, target, damage * CrownEffects.judgment(target), fire);
    }

    /** A null path denotes a multi-path burst. Keep the original damage types and proc rules. */
    static final class Burst extends ReactionDamage {
        final SinType path;
        Burst(ServerPlayer p, boolean fire, SinType path) {
            super(p, fire ? WrathCombat.PIERCE : EnvyCombat.SHADOW, false);
            this.path = path;
        }
    }

    static void burstRaw(ServerPlayer p, LivingEntity target, float damage, boolean fire) {
        burstRaw(p, target, damage, fire, null);
    }

    private static void burstRaw(ServerPlayer p, LivingEntity target, float damage, boolean fire, SinType path) {
        if (!valid(p, target) || !SinDamage.positive(damage)) return;
        var source = new Burst(p, fire, path);
        if (target instanceof EnderDragon dragon) dragon.hurt(dragon.head, source, damage);
        else target.hurt(source, damage);
    }

    public static void pierce(ServerPlayer p, LivingEntity target, float damage) {
        pierce(p, target, damage, null);
    }

    public static void pierce(ServerPlayer p, LivingEntity target, float damage, SinType path) {
        burstRaw(p, target, damage * factor(p, target), true, path);
    }

    // ReactionDamage skips the regular path listeners to avoid re-entering the proc chain.
    private static float factor(ServerPlayer p, LivingEntity target) {
        return (1 + WrathState.power(p).attack()) * (1 + EnvyCombat.borrowedPower(p).attack())
                * EnvyCombat.overloadFactor(p) * (1 + EnvyCombat.pressure(p, target))
                * GreedState.affinity(p) * GreedState.edgeFactor(p);
    }

    static float damage(ServerPlayer p, LivingEntity target, boolean solo) {
        return SkillPower.resonance(SkillPower.attack(p), solo) * factor(p, target)
                * SinCrownConfig.RESONANCE_DAMAGE.get().floatValue();
    }

    private static void reward(ServerPlayer player, LivingEntity target, int points) {
        if (!SinTargets.rewards(player, target)) return;
        var main = player.getData(SinData.PLAYER).main().orElseThrow();
        if (main == SinType.SLOTH) SlothKarma.award(player, points);
        else if (main == SinType.LUST) LustState.of(player).resonanceKarma(target, points);
        else if (main != SinType.PRIDE && main != SinType.GREED) SinEngine.karma(player, main, points, true);
    }

    private static void garden(ServerPlayer p, ServerPlayer partner, LivingEntity target, float amount, SinType other) {
        burst(p, target, amount, other == SinType.WRATH);
        reward(p, target, partner == null ? 4 : 8);
        if (partner != null) reward(partner, target, 8);
        CrossSkills.garden(p, partner, target, amount, other);
    }

    private static void slumber(ServerPlayer p, ServerPlayer partner, LivingEntity target, float amount, SinType other) {
        burst(p, target, amount, other == SinType.WRATH);
        reward(p, target, partner == null ? 4 : 8);
        if (partner != null) reward(partner, target, 8);
        CrossSkills.slumber(p, partner, target, amount, other);
    }

    private static void feast(ServerPlayer p, ServerPlayer partner, LivingEntity target, float amount, SinType other) {
        burst(p, target, amount, other == SinType.WRATH);
        if (other == SinType.GREED) {
            var recipient = collector(p, partner);
            GreedCombat.drop(recipient, target, new ItemStack(Items.GOLD_NUGGET, 2));
            if (SinTargets.isElite(target)) GreedCombat.drop(recipient, target, new ItemStack(GreedItems.COIN.get()));
        }
        for (var ally : partner == null ? List.of(p) : List.of(p, partner)) {
            var main = ally.getData(SinData.PLAYER).main().orElseThrow();
            if (main != SinType.PRIDE && main != SinType.GREED && SinTargets.rewards(ally, target)) SinEngine.karma(ally, main, partner == null ? 4 : 8, true);
            switch (main) {
                case GLUTTONY -> {
                    GluttonyState.gain(ally, other == SinType.WRATH ? 25 : 20);
                    GluttonyState.shield(ally, 4);
                    if (other == SinType.WRATH && wears(ally, SinType.WRATH)) CrossSkills.roast(ally, target.position());
                }
                case ENVY -> EnvyCombat.banquet(ally);
                case GREED -> GreedState.bolster(ally, 4, 10);
                case WRATH -> {
                    int stacks = WrathState.embers(ally, target);
                    WrathState.resonate(ally, target, true);
                    if (stacks > 0) pierce(ally, target, stacks * 4);
                    ally.heal(4);
                }
                case PRIDE -> GluttonyState.shield(ally,4);
                default -> throw new IllegalStateException("Unregistered feast path " + main);
            }
            ally.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                    "combo.sincrown.feast_" + other.getSerializedName()), true);
        }
        ModSounds.envy(target, ModSounds.BANQUET_RESONANCE);
    }

    private static void forge(ServerPlayer p, ServerPlayer partner, LivingEntity target, float amount, boolean mirror) {
        burst(p, target, amount, true);
        if (mirror) {
            p.serverLevel().getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(4), e -> e != target && !SinTargets.resonanceImmune(e)
                    && e.isAlive() && target.distanceToSqr(e) <= 16 && SinTargets.canTarget(p, e)
                    && (partner == null || SinTargets.canTarget(partner, e)) && target.hasLineOfSight(e)).stream()
                    .sorted(java.util.Comparator.comparingDouble(e -> target.distanceToSqr(e))).limit(2)
                    .forEach(e -> { burst(p, e, amount, true); EnvyCombat.jadeRing(e); });
            EnvyCombat.jadeRing(target);
        } else {
            var recipient = collector(p, partner);
            GreedCombat.drop(recipient, target, new ItemStack(Items.GOLD_NUGGET, 2));
            if (SinTargets.isElite(target)) GreedCombat.drop(recipient, target, new ItemStack(GreedItems.COIN.get()));
            GreedCombat.ring(target, 1.5, 28);
        }
        forgeGrant(p, target, mirror, partner == null);
        if (partner != null) forgeGrant(partner, target, mirror, false);
        p.serverLevel().sendParticles(ParticleTypes.FLAME, target.getX(), target.getY(.55), target.getZ(), 40, .5, .4, .5, .06);
        ModSounds.envy(target, mirror ? ModSounds.FIRE_MIRROR : ModSounds.TEMPER);
    }

    private static void forgeGrant(ServerPlayer p, LivingEntity target, boolean mirror, boolean solo) {
        var path = p.getData(SinData.PLAYER).main().orElseThrow();
        if (path != SinType.PRIDE && path != SinType.GREED && SinTargets.rewards(p, target)) SinEngine.karma(p, path, solo ? 4 : 8, true);
        switch (path) {
            case WRATH -> WrathState.resonate(p, target, mirror);
            case ENVY -> EnvyCombat.igniteMirror(p, target);
            case GREED, PRIDE -> GreedState.bolster(p, 4, 10);
            default -> throw new IllegalStateException("Unregistered forge path " + path);
        }
        if (!mirror) {
            p.setData(EDGE, p.level().getGameTime() + 80);
            p.getAttribute(Attributes.ATTACK_DAMAGE).addOrUpdateTransientModifier(new AttributeModifier(
                    SinCrown.id("tempered_edge"), 6, AttributeModifier.Operation.ADD_VALUE));
        }
    }

    public static List<SinType> worn(ServerPlayer p) {
        return PATHS.stream().filter(type -> wears(p,type)).toList();
    }

    private static boolean sovereign(ServerPlayer p, LivingEntity target) {
        if (!Pride.awake(p) || !p.getData(SinData.PLAYER).hasSkill(SinType.PRIDE,"sixfold_resonance")) return false;
        var marks = worn(p);
        if (marks.size() < 2) return false;
        // Solo procs cannot consume or lock a different player's pending relay.
        track(p,target);
        var pool = target.getData(MARK).sovereigns.computeIfAbsent(p.getUUID(), ignored -> new Pool());
        long now = p.level().getGameTime();
        if (now < pool.pairReady) return false;
        if (marks.size() >= 3 && now >= pool.trinityReady)
            return trinity(p,target,List.of(p),Set.copyOf(marks.subList(0,3)),pool,now);
        int index = Math.floorMod(pool.rotation++, marks.size()*(marks.size()-1)/2);
        for (int i=0;i<marks.size();i++) for (int j=i+1;j<marks.size();j++)
            if (index-- == 0) return pair(p,null,target,Pair.of(marks.get(i),marks.get(j)),pool,now);
        return false;
    }

    static boolean wears(ServerPlayer p, SinType path) {
        return switch (path) {
            case ENVY -> EnvyItems.equipped(p, EnvyItems.MARK);
            case GREED -> GreedItems.equipped(p, GreedItems.MARK);
            case GLUTTONY -> com.sincrown.registry.GluttonyItems.mark(p);
            case SLOTH -> com.sincrown.registry.SlothItems.mark(p);
            case LUST -> com.sincrown.registry.LustItems.mark(p);
            case WRATH -> WrathItems.equipped(p, WrathItems.MARK);
            default -> false;
        };
    }

    private static ServerPlayer collector(ServerPlayer p, ServerPlayer partner) {
        return partner != null && GreedState.knows(partner, "greed_awakening") ? partner : p;
    }

    private static void gilded(ServerPlayer p, ServerPlayer partner, LivingEntity target, float amount) {
        boolean solo = partner == null;
        burst(p, target, amount, false);
        var recipient = collector(p, partner);
        GreedCombat.drop(recipient, target, new ItemStack(Items.GOLD_NUGGET, solo ? 1 : 2));
        if (!solo && SinTargets.isElite(target)) GreedCombat.drop(recipient, target, new ItemStack(GreedItems.COIN.get()));
        grant(p, target, solo);
        if (!solo) grant(partner, target, false);
        GreedCombat.ring(target, 1.3, 22);
        EnvyCombat.jadeRing(target);
        ModSounds.envy(target, ModSounds.GILDED);
    }

    private static void grant(ServerPlayer p, LivingEntity target, boolean solo) {
        var path = p.getData(SinData.PLAYER).main().orElseThrow();
        if (path != SinType.PRIDE && path != SinType.GREED && SinTargets.rewards(p, target)) SinEngine.karma(p, path, solo ? 4 : 8, true);
        if (path == SinType.ENVY) EnvyCombat.resonate(p, solo);
        else GreedState.bolster(p, solo ? 2 : 4, solo ? 5 : 10);
    }

    private SinResonanceManager() {}

    // Weak keys avoid retaining despawned mobs. Drop only this player's marks when tracks change.
    private static final Supplier<AttachmentType<java.util.Set<LivingEntity>>> TRACKED = SinData.TYPES.register("track_targets",
            () -> AttachmentType.<java.util.Set<LivingEntity>>builder(() -> java.util.Collections.newSetFromMap(
                    new java.util.WeakHashMap<>())).build());

    public static void track(ServerPlayer p, LivingEntity e) {
        p.getData(TRACKED).add(e);
    }

    static void clear(ServerPlayer p) {
        if (p.hasData(TRACKED)) {
            var id = p.getUUID();
            for (var target : p.getData(TRACKED)) {
                EnvyCombat.untrack(p, target);
                GreedCombat.untrack(p, target);
                if (!target.hasData(MARK)) continue;
                var pool = target.getData(MARK);
                pool.sovereigns.remove(id);
                for (var map : List.of(pool.mains, pool.echoes, pool.mixed)) map.values().removeIf(m -> id.equals(m.owner()));
                if (pool.relay != null && id.equals(pool.relay.owner())) pool.relay = null;
                if (pool.proc != null && id.equals(pool.proc.owner())) pool.proc = null;
                if (pool.castPartner != null && id.equals(pool.castPartner.owner())) pool.castPartner = null;
            }
            p.removeData(TRACKED);
        }
        p.getAttribute(Attributes.ATTACK_DAMAGE).removeModifier(SinCrown.id("tempered_edge"));
        p.removeData(EDGE);
    }

    static long edgeUntil(ServerPlayer p) { return p.hasData(EDGE) ? p.getData(EDGE) : 0; }

    public static void register() {
        CrossSkills.register();
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent event) -> {
            var e = event.getEntity();
            if (!settled(event.getSource()) && e.level() instanceof ServerLevel && !SinTargets.resonanceImmune(e) && e.hasData(MARK) && e.getData(MARK).vulnerable > e.level().getGameTime())
                event.setAmount(event.getAmount() * 1.2f);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, SinResonanceManager::onDamage);
        NeoForge.EVENT_BUS.addListener((EntityTickEvent.Post event) -> {
            if (event.getEntity() instanceof ServerPlayer p && p.hasData(EDGE) && p.getData(EDGE) <= p.level().getGameTime()) {
                p.getAttribute(Attributes.ATTACK_DAMAGE).removeModifier(SinCrown.id("tempered_edge"));
                p.removeData(EDGE);
            }
        });

    }

    public static void onDamage(LivingDamageEvent.Post event) {
        if ((SinDamage.positive(event.getNewDamage()) || SinDamage.positive(event.getReduction(DamageContainer.Reduction.ABSORPTION)))
                && !(event.getSource() instanceof ReactionDamage)
                && !event.getSource().is(net.minecraft.world.damagesource.DamageTypes.THORNS)
                && !event.getSource().is(SlothDamage.PRESSURE) && !event.getSource().is(SlothDamage.PIERCE)
                && !event.getSource().is(GluttonyDamage.MAW) && !event.getSource().is(GluttonyDamage.ACID)
                && !event.getSource().is(EnvyCombat.SHADOW)
                && !event.getSource().is(WrathCombat.PIERCE)
                && event.getSource().getEntity() instanceof ServerPlayer player
                && SinTargets.canTarget(player, event.getEntity())) {
            var mob = event.getEntity();
            var direct = event.getSource().getDirectEntity();
            boolean firstVolleyHit = !(direct instanceof com.sincrown.sloth.SlothArrow arrow)
                    || com.sincrown.sloth.SlothDamage.claimResonance(arrow, mob);
            if (event.getNewDamage() > 0) { if (firstVolleyHit) hit(player, mob); }
            else player.getData(SinData.PLAYER).main().ifPresent(path -> skill(player, mob, path));
        }
    }

    private static boolean valid(ServerPlayer player, LivingEntity target) {
        return player != null && player.server.isSameThread() && !player.isRemoved() && SinTargets.canTarget(player, target);
    }

    private static ServerPlayer owner(Mark mark, LivingEntity target, long now) {
        return mark != null && now < mark.expires() && target.level().getPlayerByUUID(mark.owner()) instanceof ServerPlayer p
                && valid(p, target) && p.distanceToSqr(target) <= 64 * 64
                && p.getData(SinData.PLAYER).main().orElse(null) == mark.path() ? p : null;
    }

    private static boolean recordHit(ServerPlayer p, LivingEntity target, SinType sin, Pool pool, long now) {
        track(p, target);
        pool.mains.values().removeIf(mark -> mark.expires() <= now);
        pool.echoes.values().removeIf(mark -> mark.expires() <= now);
        pool.mixed.values().removeIf(mark -> mark.expires() <= now);
        pool.mains.put(sin, new Mark(p.getUUID(), sin, now + WINDOW));
        if (now < pool.trinityReady) return false;
        var paths = java.util.EnumSet.of(sin);
        if (pool.mains.size() >= 3) {
            var players = new java.util.ArrayList<ServerPlayer>();
            players.add(p);
            for (var type : PATHS) {
                if (type == sin) continue;
                var ally = owner(pool.mains.get(type), target, now);
                if (ally == null || players.contains(ally)) continue;
                players.add(ally);
                paths.add(type);
                if (players.size() == 3) return trinity(p, target, players, Set.copyOf(paths), pool, now);
            }
            paths.retainAll(Set.of(sin));
        }
        var data = p.getData(SinData.PLAYER);
        if (pool.echoes.size() + pool.mixed.size() < 2) return false;
        boolean marksAllowed = PATHS.stream().filter(data::cleared).count() >= 2;
        for (var type : PATHS) {
            if (type == sin) continue;
            var cast = pool.mixed.get(type);
            var echo = pool.echoes.get(type);
            if (data.mastered() && cast != null && cast.owner().equals(p.getUUID()) && data.carries(type)
                    || marksAllowed && echo != null && echo.owner().equals(p.getUUID()) && wears(p, type)) paths.add(type);
            if (paths.size() == 3) return trinity(p, target, List.of(p), Set.copyOf(paths), pool, now);
        }
        return false;
    }

    private static boolean trinity(ServerPlayer p, LivingEntity target, List<ServerPlayer> players,
                                   Set<SinType> paths, Pool pool, long now) {
        boolean solo = players.size() == 1;
        pool.trinityReady = now + 160;
        pool.pairReady = now + 60;
        pool.mains.clear();
        pool.echoes.clear();
        pool.mixed.clear();
        pool.relay = pool.proc = pool.castPartner = null;
        double attack = players.stream().mapToDouble(a -> a.getAttributeValue(Attributes.ATTACK_DAMAGE)).average().orElseThrow();
        double amount = (40 + attack * 1.4) * factor(p, target);
        var participants = Set.copyOf(players);
        var pre = event(SinResonanceEvent.Phase.PRE, p, target, paths, participants,
                (float)(amount * (solo ? .7 : 1) * SinCrownConfig.RESONANCE_DAMAGE.get()));
        float before = target.getHealth();
        burst(p, target, pre.getDamage(), true);
        float loss = Math.max(0, before - target.getHealth());
        target.getData(MARK).vulnerable = now + 100;
        for (var ally : players) {
            Milestones.trinity(ally);
            CombatHud.resonance(ally, target, true, loss, ally == p);
            ally.heal(4);
            if (GluttonyState.main(ally)) {
                GluttonyState.gain(ally, 25);
                GluttonyState.shield(ally, 8);
            } else CrossSkills.shield(ally, 8);
            if (GreedState.knows(ally, "greed_awakening"))
                GreedCombat.drop(ally, target, new ItemStack(GreedItems.COIN.get()));
            if (directRelay(ally.getData(SinData.PLAYER).main().orElse(null))) reward(ally, target, solo ? 8 : 15);
            SinEngine.update(ally, data -> {
                var main = data.main().orElseThrow();
                for (var type : SinType.values()) {
                    var path = data.paths().get(type).shorten(now, .25);
                    if (type == main && type != SinType.PRIDE && type != SinType.GREED && !directRelay(type) && SinTargets.rewards(ally, target))
                        path = path.withKarma(path.karma() + SinCrownConfig.karmaGain(solo ? 8 : 15));
                    data = data.update(type, path);
                }
                return data;
            });
        }
        CrossSkills.eclipse(target, players);
        event(SinResonanceEvent.Phase.POST, p, target, paths, participants, loss);
        return true;
    }

    public static boolean hit(ServerPlayer player, LivingEntity target) {
        if (!valid(player, target) || SinTargets.resonanceImmune(target)) return false;
        var level = player.serverLevel();
        var sin = player.getData(SinData.PLAYER).main().orElse(null);
        if (sin == SinType.PRIDE) return sovereign(player,target);
        if (sin == null || !PATHS.contains(sin)) return false;
        var pool = target.getData(MARK);
        var mark = pool.relay;
        long now = level.getGameTime();
        boolean ownMark = mark != null && now < mark.expires() && mark.path() == sin && mark.owner().equals(player.getUUID());
        var previous = pool.mains.get(sin);
        boolean repeat = previous != null && previous.owner().equals(player.getUUID()) && previous.expires() > now;
        if (sin != SinType.WRATH && (repeat || player.getHealth() < player.getMaxHealth()))
            imprint(player, target, SinType.WRATH);
        if (sin != SinType.GLUTTONY && repeat) imprint(player, target, SinType.GLUTTONY);
        if (recordHit(player, target, sin, pool, now)) return true;
        if (pool.pairReady > now) return false;
        var owner = owner(mark, target, now);
        if (directRelay(sin) && (owner == null || owner == player) && pool.castPartner != null) {
            var caster = owner(pool.castPartner, target, now);
            if (caster != null && caster != player) { owner = caster; mark = pool.castPartner; }
        }
        if (owner != null && owner != player && pair(player, owner, target, Pair.of(sin, mark.path()), pool, now)) return true;
        var solo = pool.proc;
        SinType echo = null;
        if (solo != null && (sin != SinType.WRATH || directRelay(solo.path()))
                && solo.owner().equals(player.getUUID()) && now < solo.expires()
                && wears(player, solo.path()) && player.getData(SinData.PLAYER).hasSkill(sin, sin.getSerializedName() + "_awakening")
                && solo.path() != sin) echo = solo.path();
        if (ownMark && echo == null && sin == SinType.WRATH) {
            if (wears(player, SinType.ENVY)) echo = SinType.ENVY;
            else if (wears(player, SinType.GREED)) echo = SinType.GREED;
        } else if (ownMark && echo == null && wears(player, SinType.WRATH)) echo = SinType.WRATH;
        if (ownMark && echo == null && sin != SinType.GLUTTONY && wears(player, SinType.GLUTTONY)) echo = SinType.GLUTTONY;
        if (ownMark && echo == null && (sin == SinType.GLUTTONY || directRelay(sin))) {
            if (wears(player, SinType.ENVY)) echo = SinType.ENVY;
            else if (wears(player, SinType.GREED)) echo = SinType.GREED;
        }
        if (echo != null && pair(player, null, target, Pair.of(sin, echo), pool, now)) return true;
        if (owner == null || owner == player) {
            pool.relay = pool.mains.get(sin);
            return false;
        }
        if (!owner.isAlliedTo(player) && sin == mark.path()) return false;
        pool.relay = null;
        reward(owner, target, 1);
        reward(player, target, 1);
        owner.heal(1);
        player.heal(1);
        level.sendParticles(ParticleTypes.GLOW, target.getX(), target.getY(0.6), target.getZ(), 18, .3, .4, .3, .02);
        ModSounds.resonate(level, target);
        CrossSkills.resonated(player, owner);
        return true;
    }
}
