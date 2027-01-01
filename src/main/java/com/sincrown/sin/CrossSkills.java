package com.sincrown.sin;

import com.sincrown.SinCrown;
import com.sincrown.data.SinData;
import com.sincrown.gluttony.GluttonyState;
import com.sincrown.gluttony.GluttonyCombat;
import com.sincrown.gluttony.GluttonyDamage;
import com.sincrown.envy.EnvyCombat;
import com.sincrown.envy.ShadowMirror;
import com.sincrown.greed.GreedCombat;
import com.sincrown.greed.GreedState;
import com.sincrown.registry.GreedItems;
import com.sincrown.registry.ModSounds;
import com.sincrown.wrath.WrathState;
import com.sincrown.sloth.SlothCombat;
import com.sincrown.lust.LustState;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.minecraft.world.effect.MobEffects;
import com.sincrown.sloth.SlothPower;
import com.sincrown.sloth.SlothState;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import static com.sincrown.sin.SinResonanceManager.*;
import static com.sincrown.sin.SinType.*;

/** Volatile cooldowns belong to the hit entity, mirror or vortex, never to a global timer. */
public final class CrossSkills {
    private static final Supplier<AttachmentType<Effects>> EFFECTS = SinData.TYPES.register("cross_skills",
            () -> AttachmentType.builder(Effects::new).build());
    private static final class Effects {
        long shatter, fracture, ignition, slash, crown, dual, haste, crunch, roast, jaws, shockwave;
        SinType path;
        SinData.Binding opener;
        long linkUntil, followUntil, nextFollow;
    }

    private static final AttributeModifier FRACTURE = new AttributeModifier(SinCrown.id("molten_shards"), -8,
            AttributeModifier.Operation.ADD_VALUE);
    private static final DustParticleOptions JADE = dust(0x2AD69F), GOLD = dust(0xFFCA42), RED = dust(0xFF4030);

    private CrossSkills() {}

    // Identify the direct R hit in LivingDamageEvent.Post, before Greed consumes the shell.
    public static final class Impact extends DamageSource {
        private final String skill;
        public Impact(ServerPlayer p, ResourceKey<DamageType> type, String skill) {
            super(p.registryAccess().holderOrThrow(type), p);
            this.skill = skill;
        }
    }

    static long dualUntil(ServerPlayer p) { return p.hasData(EFFECTS) ? p.getData(EFFECTS).dual : 0; }
    private static float dualFactor(ServerPlayer p) {
        return dualUntil(p) > p.level().getGameTime() ? 1.15f : 1;
    }

    static float damageFactor(ServerPlayer p) {
        float dual = dualFactor(p);
        var data = p.getData(SinData.PLAYER);
        var main = data.main().orElse(null);
        if (main == null) return dual;
        float progress = Math.clamp((data.paths().get(main).karma() - 1500) / 1800f, 0f, 1f);
        float bonus = switch (main) {
            case GLUTTONY -> .88f;
            case SLOTH -> 1.12f;
            case GREED -> 1.45f;
            case LUST -> 1.45f;
            case ENVY -> .56f;
            case WRATH -> .53f;
            case PRIDE -> 3.55f;
        };
        return dual * (1 + progress * bonus * com.sincrown.config.SinCrownConfig.KARMA_PASSIVE.get().floatValue());
    }

    // Only committed casts enter the chain. Swaps, recasts and failed targeting never refund a timer.
    static void link(ServerPlayer p, SinData.Binding cast, long now) {
        var s = p.getData(EFFECTS);
        var previous = s.opener;
        if (previous != null && now < s.linkUntil && !cast.equals(previous)) {
            var source = previous.source();
            SinEngine.update(p, d -> d.update(source, d.paths().get(source).refund(now, 12, previous.id())));
            s.followUntil = Math.max(s.followUntil, now + 100);
        }
        s.opener = cast;
        s.linkUntil = now + 80;
    }

    public static void cashOut(ServerPlayer p) {
        if (!p.hasData(EFFECTS) || p.getData(SinData.PLAYER).main().orElse(null)!=GREED) return;
        var s = p.getData(EFFECTS);
        long now = p.server.overworld().getGameTime();
        if (s.followUntil > now || s.linkUntil > now && s.opener != null && s.opener.id().equals("midas_touch"))
            s.followUntil = Math.max(s.followUntil, now + 160);
    }

    private static void follow(LivingDamageEvent.Post event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer p) || !p.hasData(EFFECTS)
                || !SinDamage.positive(event.getNewDamage()) || !SinDamage.weapon(event.getSource())
                || !SinTargets.canTarget(p,event.getEntity())) return;
        var s = p.getData(EFFECTS);
        long now = p.server.overworld().getGameTime();
        if (s.followUntil <= now || s.nextFollow > now) return;
        if (event.getSource().getDirectEntity() != p && !(event.getSource().getDirectEntity()
                instanceof net.minecraft.world.entity.projectile.Projectile)) return;
        var main = p.getData(SinData.PLAYER).main().orElse(null);
        if (main != GLUTTONY && main != GREED && main != SLOTH) return;
        s.nextFollow = now + 10;
        float growth = (float)(KarmaScaling.primary(p,main)-1);
        float weight = switch (main) {
            case GREED -> 3.0f;
            case SLOTH -> 3.1f;
            default -> 2.4f;
        };
        float amount = Math.min(12,SkillPower.attack(p)) * (.16f + weight * growth);
        if (main == GLUTTONY && GluttonyState.giant(p)) return; // The Maw replaces single hits with waves.
        if (main == GREED && SinTargets.rewards(p,event.getEntity())) GreedState.shield(p,Math.min(5,3 + 3.5f*growth));
        if (main == SLOTH) {
            amount *= SlothPower.scale();
            if (SlothState.ultimate(p) && event.getEntity().hasEffect(MobEffects.MOVEMENT_SLOWDOWN)) amount *= 1.5f;
        }
        if (amount > 0) pierce(p,event.getEntity(),amount,main);
    }

    static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(CrossSkills::tick);
        bus.addListener(CrossSkills::follow);
        bus.addListener((LivingIncomingDamageEvent event) -> {
            if (event.getSource().getEntity() instanceof ServerPlayer p && p != event.getEntity()
                    && !settled(event.getSource())) {
                float factor = event.getEntity() instanceof net.minecraft.world.entity.player.Player
                        || event.getSource().is(net.minecraft.world.damagesource.DamageTypes.THORNS)
                        ? dualFactor(p) : damageFactor(p);
                if (factor > 1) event.setAmount(event.getAmount() * factor);
            }
        });
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer p) clear(p);
        });
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer p) clear(p);
        });
    }

    static void clear(ServerPlayer p) {
        p.removeData(EFFECTS);
    }

    private static void tick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity e) || !(e.level() instanceof ServerLevel level) || !e.hasData(EFFECTS)) return;
        long time = level.getGameTime();
        var s = e.getData(EFFECTS);
        if (s.fracture != 0 && s.fracture <= time) {
            var armor = e.getAttribute(Attributes.ARMOR);
            if (armor != null) armor.removeModifier(FRACTURE.id());
            s.fracture = 0;
        }
        if (!(e instanceof ServerPlayer p) || !p.isAlive() || p.isSpectator()) return;
        if (s.crown > time && s.dual <= time && time % 4 == 0) matchCrown(p, s, time);
        if (time > s.dual || time < s.haste || s.haste == 0) return;
        s.haste = time + 5;
        // One extra tick of recovery every five ticks, including cooldowns started during the buff.
        SinEngine.update(p, data -> {
            for (var type : SinType.values()) {
                var path = data.paths().get(type);
                if (!path.cooldowns().isEmpty()) data = data.update(type, path.refund(time, 1, null));
            }
            return data;
        });
    }

    private static boolean friendly(ServerPlayer p, ServerPlayer other) {
        return other.isAlive() && !other.isSpectator() && !other.isRemoved()
                && (p == other || p.isAlliedTo(other) || p.getTeam() == null && other.getTeam() == null);
    }

    private static List<LivingEntity> enemies(ServerPlayer p, LivingEntity center, double radius) {
        return p.serverLevel().getEntitiesOfClass(LivingEntity.class, center.getBoundingBox().inflate(radius),
                e -> e.isAlive() && !SinTargets.resonanceImmune(e) && SinTargets.canTarget(p, e) && center.distanceToSqr(e) <= radius * radius);
    }

    public static boolean shatter(ServerPlayer p, LivingEntity center, Impact impact, UUID caster) {
        long time = p.level().getGameTime();
        if (SinTargets.resonanceImmune(center)) return false;
        var state = center.getData(EFFECTS);
        boolean bite = impact.skill.equals("devour_bite");
        if ((bite ? state.crunch : state.shatter) > time) return false;
        if (bite) state.crunch = time + 80;
        else state.shatter = time + 80;
        var partner = p.serverLevel().getPlayerByUUID(caster);
        boolean solo = !(partner instanceof ServerPlayer ally) || partner == p || !friendly(p, ally);
        float amount = SkillPower.resonance(SkillPower.attack(p), solo) * com.sincrown.config.SinCrownConfig.RESONANCE_DAMAGE.get().floatValue();
        for (var e : enemies(p, center, 4.5)) {
            if (bite) {
                if (e != center && e.getData(EFFECTS).crunch > time) continue;
                e.getData(EFFECTS).crunch = time + 80;
                GluttonyDamage.corrode(e, 80);
            } else {
                if (e.getData(EFFECTS).fracture > time) continue;
                e.getData(EFFECTS).fracture = time + 80;
                var armor = e.getAttribute(Attributes.ARMOR);
                if (armor != null) armor.addOrUpdateTransientModifier(FRACTURE);
            }
            float before = e.getHealth();
            pierce(p, e, amount * CrownEffects.judgment(e));
            CombatHud.hit(p, e, "shatter", Math.max(0, before - e.getHealth()), 0xFFCA42);
        }
        GreedCombat.drop(p, center, new ItemStack(GreedItems.COIN.get(), SinTargets.isElite(center) ? 2 : 1));
        var main = p.getData(SinData.PLAYER).main().orElseThrow();
        if (bite) {
            GluttonyState.gain(p, 30);
            GluttonyState.shield(p, 3);
            GreedState.shield(p, 3);
        }
        var source = bite ? GLUTTONY : impact.skill.equals("blood_cleave") ? SinType.WRATH : ENVY;
        boolean stolen = main == ENVY && !p.getData(SinData.PLAYER).hasSkill(source, impact.skill);
        var owner = stolen ? main : source;
        String skill = stolen ? "pilfer_boon" : impact.skill;
        SinEngine.update(p, data -> data.update(owner, data.paths().get(owner).refund(time, 40, skill)));
        ring(center, 4.5, false, GOLD, JADE);
        notify(p, bite ? "crunch" : "shatter");
        if (!solo) notify((ServerPlayer)partner, bite ? "crunch" : "shatter");
        ModSounds.envy(center, ModSounds.GOLD_SHATTER);
        return true;
    }

    static void shield(ServerPlayer p, int points) {
        GreedState.shield(p, points / 2f);
        WrathState.ward(p, points / 2f);
    }

    public static void vortex(ServerPlayer p) {
        if (wears(p, WRATH)) ignite(p, p.position());
    }

    static void roast(ServerPlayer caster, Vec3 point) {
        var level = caster.serverLevel();
        long time = level.getGameTime();
        for (var pool : GluttonyCombat.pools(level, point, 7)) {
            if (!(level.getPlayerByUUID(pool.owner()) instanceof ServerPlayer owner) || !friendly(caster, owner)
                    || !GluttonyCombat.consume(level, pool)) continue;
            Vec3 c = pool.center();
            boolean cooked = false;
            for (var e : level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(c,c).inflate(5))) {
                if (!e.isAlive() || e.distanceToSqr(c) > 25 || SinTargets.resonanceImmune(e) || !SinTargets.canTarget(owner,e)
                        || !SinTargets.canTarget(caster,e) || e.getData(EFFECTS).roast > time) continue;
                e.getData(EFFECTS).roast = time + 80;
                e.igniteForSeconds(4);
                pierce(owner, e, pool.damage() * 4);
                cooked = true;
            }
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME, c.x, c.y+.5, c.z, 60, 1.4,.4,1.4,.08);
            if (!cooked) continue;
            level.sendParticles(new net.minecraft.core.particles.ItemParticleOption(net.minecraft.core.particles.ParticleTypes.ITEM,
                    new ItemStack(net.minecraft.world.item.Items.COOKED_BEEF)), c.x,c.y+1,c.z,14,.3,.25,.3,.09);
            GluttonyState.gain(owner, 35);
            caster.heal(6);
            notify(owner, "roast");
            if (owner != caster) notify(caster, "roast");
            ModSounds.envy(owner, ModSounds.BANQUET_RESONANCE);
        }
    }

    public static void jaws(ServerPlayer trigger, LivingEntity target) {
        long now = trigger.level().getGameTime();
        for (var owner : trigger.serverLevel().players()) {
            if (!friendly(trigger, owner)) continue;
            var mirror = EnvyCombat.mirror(owner);
            if (mirror == null || mirror.distanceToSqr(target) > 64) continue;
            boolean bit = false;
            for (var e : enemies(owner, mirror, 4)) {
                if (e.getData(EFFECTS).jaws > now || !SinTargets.canTarget(trigger, e) || !mirror.hasLineOfSight(e)) continue;
                e.getData(EFFECTS).jaws = now + 80;
                pierce(owner, e, SkillPower.resonance(SkillPower.attack(owner), owner == trigger)
                        * com.sincrown.config.SinCrownConfig.RESONANCE_DAMAGE.get().floatValue());
                bit = true;
            }
            if (!bit) continue;
            mirror.triggerAnim("body", "slash");
            ring(mirror, 4, true, JADE, GOLD);
            owner.heal(3);
            notify(owner, "jaws");
            if (owner != trigger) { trigger.heal(3); notify(trigger, "jaws"); }
            ModSounds.envy(mirror, ModSounds.BANQUET_RESONANCE);
        }
    }

    public static void ignite(ServerPlayer caster, Vec3 point) {
        roast(caster, point);
        long now = caster.level().getGameTime();
        for (var center : caster.serverLevel().players()) {
            if (!GreedState.vortexActive(center) || center.distanceToSqr(point) > 64 || !friendly(caster, center)) continue;
            var s = center.getData(EFFECTS);
            if (s.ignition > now) continue;
            s.ignition = now + 80;
            for (var e : enemies(center, center, 6)) {
                if (SinTargets.isBoss(e) || !SinTargets.canTarget(caster, e)
                        || e.getData(EFFECTS).ignition > now) continue;
                e.getData(EFFECTS).ignition = now + 80;
                var pull = center.position().subtract(e.position()).normalize().scale(1.05);
                e.push(pull.x, .2 + pull.y * .4, pull.z);
                WrathState.ignite(caster, e);
                skill(center, e, GREED);
                skill(caster, e, WRATH);
            }
            for (var ally : center.serverLevel().players()) {
                if (friendly(center, ally) && center.distanceToSqr(ally) <= 36) shield(ally, 4);
            }
            ring(center, 6, false, GOLD, RED);
            CombatHud.cast(center, "inferno");
            notify(center, "vortex");
            if (caster != center) notify(caster, "vortex");
            ModSounds.envy(center, ModSounds.GOLD_VORTEX);
        }
    }

    public static void counter(ServerPlayer p) {
        slash(p, true);
    }

    /** The shared burst is paid by the resonance manager. Only existing links gain Pain:
     * a borrowed skill or a reaction must not manufacture the Lust passive. */
    static void garden(ServerPlayer p, ServerPlayer partner, LivingEntity target, float amount, SinType other) {
        boolean solo = partner == null;
        var party = solo ? List.of(p) : List.of(p, partner);
        var caster = !solo && partner.getData(SinData.PLAYER).main().orElse(null) == other ? partner : p;
        int aid = solo ? 2 : 4;
        for (var ally : party) {
            if (ally.getData(SinData.PLAYER).main().orElse(null) == LUST) {
                var state = LustState.of(ally);
                var edge = state.get(target);
                if (edge != null) edge.add(aid * 1.5f);
            }
        }
        switch (other) {
            case ENVY -> {
                for (var ally : party) {
                    if (ally.getData(SinData.PLAYER).main().orElse(null) == ENVY) EnvyCombat.resonate(ally, solo);
                    else EnvyCombat.ward(ally, aid);
                }
                // A single reflected burst on the nearest secondary link, not a new hit chain.
                for (var ally : party) if (ally.getData(SinData.PLAYER).main().orElse(null) == LUST) {
                    LustState.of(ally).marks().stream().map(com.sincrown.lust.CharmMark::target)
                            .filter(e -> e != target && !SinTargets.resonanceImmune(e) && SinTargets.canTarget(ally, e)
                                    && SinTargets.canTarget(p, e) && (solo || SinTargets.canTarget(partner, e)))
                            .min(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(target)))
                            .ifPresent(e -> echo(ally, e, amount * .35f));
                }
            }
            case GREED -> {
                for (var ally : party) GreedState.shield(ally, solo ? 3 : 5);
                if (SinTargets.rewards(caster, target)) {
                    GreedCombat.drop(caster, target, new ItemStack(net.minecraft.world.item.Items.GOLD_NUGGET, solo ? 1 : 2));
                    if (SinTargets.isElite(target)) GreedCombat.drop(caster, target, new ItemStack(GreedItems.COIN.get()));
                }
            }
            case WRATH -> {
                for (var ally : party) {
                    WrathState.ward(ally, aid);
                    ally.heal(aid);
                }
            }
            case GLUTTONY -> {
                for (var ally : party) {
                    GluttonyState.shield(ally, aid);
                    ally.heal(aid);
                }
                GluttonyState.gain(caster, solo ? 12 : 20);
                if (target.isAlive()) target.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                        net.minecraft.world.effect.MobEffects.POISON, 60), caster);
            }
            case SLOTH -> {
                SlothCombat.still(caster, target);
                for (var ally : party) {
                    LustState.of(ally).shield(aid);
                    long now = ally.server.overworld().getGameTime();
                    SinEngine.update(ally, data -> {
                        var main = data.main().orElseThrow();
                        return data.update(main, data.paths().get(main).refund(now, solo ? 10 : 20, null));
                    });
                }
            }
            default -> throw new IllegalStateException("Unknown Garden partner " + other);
        }
        ring(target, 2, false, dust(SinPath.get(LUST).accent()), dust(SinPath.get(other).accent()));
        for (var ally : party) notify(ally, "lust_" + other.getSerializedName());
        ModSounds.resonate(p.serverLevel(), target);
        ModSounds.lust(p, "mark");
    }

    /** An early finale closes the matching window, but does not cancel a dual already earned. */
    public static void closeTheater(ServerPlayer p) {
        closeCrown(p,LUST);
    }

    public static void closeCrown(ServerPlayer p, SinType path) {
        if (p.hasData(EFFECTS) && p.getData(EFFECTS).path == path) p.getData(EFFECTS).crown = 0;
    }

    static void slumber(ServerPlayer p, ServerPlayer partner, LivingEntity target, float amount, SinType other) {
        boolean solo = partner == null;
        var players = solo ? List.of(p) : List.of(p, partner);
        var caster = !solo && partner.getData(SinData.PLAYER).main().orElse(null) == other ? partner : p;
        SlothCombat.still(p, target);
        switch (other) {
            case ENVY -> {
                // A frozen reflection buys both participants time on their own active skills.
                long now = p.server.overworld().getGameTime();
                for (var ally : players) SinEngine.update(ally, data -> {
                    var main = data.main().orElseThrow();
                    return data.update(main, data.paths().get(main).refund(now, solo ? 15 : 30, null));
                });
                if (caster.getData(SinData.PLAYER).main().orElse(null) == ENVY) EnvyCombat.resonate(caster, solo);
                else EnvyCombat.ward(caster, 2);
            }
            case GREED -> {
                for (var ally : players) GreedState.shield(ally, solo ? 3 : 5);
                GreedCombat.drop(caster, target, new ItemStack(net.minecraft.world.item.Items.GOLD_NUGGET, solo ? 1 : 2));
                if (SinTargets.isElite(target)) GreedCombat.drop(caster, target, new ItemStack(GreedItems.COIN.get()));
            }
            case WRATH -> {
                for (var ally : players) WrathState.ward(ally, solo ? 2 : 4);
                // Overlapping casts can hit several primed mobs. One splash per bystander per pair window.
                long now = target.level().getGameTime();
                target.getData(EFFECTS).shockwave = now + 60;
                for (var e : enemies(p, target, 4)) {
                    if (e.getData(EFFECTS).shockwave > now || !target.hasLineOfSight(e)
                            || !solo && !SinTargets.canTarget(partner, e)) continue;
                    e.getData(EFFECTS).shockwave = now + 60;
                    burstRaw(p, e, amount * .5f * CrownEffects.judgment(e), true);
                    SlothCombat.still(p, e);
                }
            }
            case GLUTTONY -> {
                for (var ally : players) {
                    ally.heal(solo ? 2 : 4);
                    GluttonyState.shield(ally, solo ? 2 : 4);
                }
                GluttonyState.gain(caster, solo ? 12 : 20);
            }
            default -> throw new IllegalStateException("Unregistered slumber path " + other);
        }
        ring(target, other == WRATH ? 4 : 2, false, dust(SinPath.get(SLOTH).accent()), dust(SinPath.get(other).accent()));
        for (var ally : players) notify(ally, "slumber_" + other.getSerializedName());
        ModSounds.slumber(target, "resonance");
    }

    static void resonated(ServerPlayer p, ServerPlayer partner) {
        slash(p, partner == null);
        if (partner != null) slash(partner, false);
    }

    private static void slash(ServerPlayer trigger, boolean self) {
        long now = trigger.level().getGameTime();
        for (var owner : trigger.serverLevel().players()) {
            if (owner == trigger && !self || !friendly(trigger, owner) || owner.distanceToSqr(trigger) > 144) continue;
            ShadowMirror mirror = EnvyCombat.mirror(owner);
            if (mirror == null || mirror.getData(EFFECTS).slash > now) continue;
            mirror.getData(EFFECTS).slash = now + 80;
            mirror.triggerAnim("body", "slash");
            float amount = SkillPower.resonance(SkillPower.attack(owner), trigger == owner) * com.sincrown.config.SinCrownConfig.RESONANCE_DAMAGE.get().floatValue();
            for (var e : enemies(owner, mirror, 4)) {
                if (!SinTargets.canTarget(trigger, e) || e.getData(EFFECTS).slash > now || !mirror.hasLineOfSight(e)) continue;
                e.getData(EFFECTS).slash = now + 80;
                float before = e.getHealth();
                pierce(owner, e, amount * CrownEffects.judgment(e));
                CombatHud.hit(owner, e, "slash", Math.max(0, before - e.getHealth()), 0x65FFBC);
            }
            ring(mirror, 4, true, JADE, RED);
            owner.heal(2);
            notify(owner, "slash");
            if (trigger != owner) {
                trigger.heal(2);
                notify(trigger, "slash");
            }
            ModSounds.envy(mirror, ModSounds.BLOOD_SHADOW);
        }
    }

    public static void crown(ServerPlayer p, SinType path, long until) {
        if (!p.server.isSameThread() || !friendly(p, p) || p.getData(SinData.PLAYER).main().orElse(null) != path) return;
        var state = p.getData(EFFECTS);
        state.path = path;
        state.crown = until;
        matchCrown(p, state, p.level().getGameTime());
    }

    private static void matchCrown(ServerPlayer p, Effects s, long now) {
        if (s.crown <= now || s.dual > now) return;
        if (s.path == null || p.getData(SinData.PLAYER).main().orElse(null) != s.path) return;
        for (var ally : p.serverLevel().players()) {
            if (ally == p || !friendly(p, ally) || p.distanceToSqr(ally) > 144 || !ally.hasData(EFFECTS)) continue;
            var candidate = ally.getData(EFFECTS);
            if (candidate.path == null || candidate.path == s.path || candidate.crown <= now
                    || candidate.dual > now || ally.getData(SinData.PLAYER).main().orElse(null) != candidate.path) continue;
            dual(ally, now);
            dual(p, now);
            return;
        }
        if (s.path == SinType.PRIDE && !p.getData(SinData.PLAYER).hasSkill(SinType.PRIDE,"sixfold_resonance")) return;
        if (PATHS.stream().anyMatch(other -> other != s.path && wears(p, other))) dual(p, now);
    }

    private static void dual(ServerPlayer p, long now) {
        var s = p.getData(EFFECTS);
        if (s.path == SinType.PRIDE) com.sincrown.pride.Pride.resonance(p, java.util.Set.of(s.path));
        s.crown = 0; // Consume the pairing once per B, not the underlying skill.
        s.dual = now + 160;
        s.haste = now + 5;
        CombatHud.cast(p, "dual");
        notify(p, "dual");
        ring(p, 2, false, JADE, GOLD);
        if (s.path == SLOTH) ModSounds.slumber(p, "resonance");
        else if (s.path == LUST) ModSounds.lust(p, "theater");
        else ModSounds.envy(p, ModSounds.BLOOD_SHADOW);
    }

    static void eclipse(LivingEntity target, List<ServerPlayer> players) {
        ring(target, 6, false, JADE, GOLD, RED);
        ModSounds.envy(target, ModSounds.ECLIPSE_TRINITY);
        for (var p : players) {
            slash(p, players.size() == 1);
            notify(p, "trinity");
        }
    }

    private static void notify(ServerPlayer p, String id) {
        p.displayClientMessage(Component.translatable("combo.sincrown." + id), true);
    }

    private static DustParticleOptions dust(int color) {
        return new DustParticleOptions(Vec3.fromRGB24(color).toVector3f(), 1.4f);
    }

    private static void ring(LivingEntity center, double radius, boolean arc, DustParticleOptions... colors) {
        var level = (ServerLevel)center.level();
        int samples = colors.length == 3 ? 112 : 48;
        for (int i = 0; i < samples; i++) {
            double f = (double)i / samples;
            double angle = arc ? Math.toRadians(center.getYRot()) + (f - .5) * Math.PI : f * 2 * Math.PI;
            double r = colors.length == 3 ? radius * (.81 + .19 * Math.cos(6 * angle)) : radius;
            double y = arc ? .25 + 1.25 * f : .65 + Math.sin(3 * angle) * .42;
            level.sendParticles(colors[i % colors.length], center.getX() - Math.sin(angle) * r,
                    center.getY() + y, center.getZ() + Math.cos(angle) * r, 2, .08, .08, .08, .01);
        }
    }
}
