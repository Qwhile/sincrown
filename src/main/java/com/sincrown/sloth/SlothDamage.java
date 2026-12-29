package com.sincrown.sloth;

import com.sincrown.SinCrown;
import com.sincrown.data.SinData;
import com.sincrown.data.SinWorldData;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.*;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.projectile.*;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.*;
import static com.sincrown.sloth.SlothState.*;

public final class SlothDamage {
    public static final ResourceKey<DamageType> PRESSURE = ResourceKey.create(Registries.DAMAGE_TYPE, SinCrown.id("sloth_pressure"));
    public static final ResourceKey<DamageType> PIERCE = ResourceKey.create(Registries.DAMAGE_TYPE, SinCrown.id("sloth_pierce"));
    public static final ResourceKey<DamageType> ARROW = ResourceKey.create(Registries.DAMAGE_TYPE, SinCrown.id("sloth_arrow"));
    private static final Supplier<AttachmentType<Volley>> SHOT = SinData.TYPES.register("sloth_shot",
            () -> AttachmentType.builder(Volley::new).build());
    private static final Supplier<AttachmentType<Exposure>> EXPOSED = SinData.TYPES.register("sloth_exposure",
            () -> AttachmentType.builder(() -> new Exposure(0, 0)).build());
    private record Exposure(long until, float bonus) {}
    static final class Volley { UUID owner; Object lifetime; Attack attack; }
    private record Sample(DamageSource source, Attack attack, float health, float shield, float theoretical, float floor) {}
    // Server-thread only. Entries for cancelled events must not retain an entity or a container.
    private static final WeakHashMap<DamageContainer, Attack> pending = new WeakHashMap<>();
    private static final WeakHashMap<DamageContainer, Float> floors = new WeakHashMap<>();
    private static final WeakHashMap<LivingEntity, Sample> samples = new WeakHashMap<>();
    private static final WeakHashMap<DamageSource, Attack> swings = new WeakHashMap<>();
    private SlothDamage() {}

    /** One cost, one set of awards and the largest overflow across the entire attack. */
    static final class Attack {
        final float q, spent, penetration;
        final boolean weapon, counter;
        boolean committed, hit, kill, quick, retaliated, refunded;
        final java.util.Set<UUID> resonanceHits = new java.util.HashSet<>();
        float overflow, actual;
        Attack(float q, float spent, float penetration, boolean weapon, boolean counter) {
            this.q = q;
            this.spent = spent;
            this.penetration = penetration;
            this.weapon = weapon;
            this.counter = counter;
        }
        void commit(ServerPlayer p) {
            if (committed) return;
            committed = true;
            var s = of(p);
            s.charge = Math.max(0, s.charge - spent);
            if (ultimate(p)) {
                s.budget += spent;
                rebate(p, spent * .5f);
            }
            activity(p);
            sync(p);
        }
        private void rebate(ServerPlayer p, float amount) {
            var s = of(p);
            float paid = Math.min(100 - s.charge, amount);
            if (paid <= 0 || !awake(p)) return;
            s.charge += paid;
            if (!refunded) {
                s.serial++;
                s.refund = 0;
                refunded = true;
                ModSounds.sloth(p, "refund");
            }
            s.refund += paid;
            sync(p);
        }
        void landed(ServerPlayer p, LivingEntity e, Sample sample, float loss, boolean opener) {
            commit(p);
            actual += loss;
            if (!SinTargets.rewards(p, e)) return;
            int award = 0;
            if (q >= 60) {
                if (!hit) { hit = true; award += q >= 100 ? 5 : 3; }
                if (!e.isAlive() && !kill) { kill = true; award += 3; }
                boolean crossed = sample.floor > 0 && sample.health > sample.floor && e.getHealth() <= sample.floor + .001f;
                if (!e.isAlive() || crossed) {
                    float best = SlothPower.refund(spent, sample.theoretical, loss, passive(p, "lingering_weight"));
                    if (best > overflow) { rebate(p, best - overflow); overflow = best; }
                }
            }
            if (opener && !quick) { quick = true; award += 4; }
            if (counter && !retaliated) { retaliated = true; award += 5; }
            SlothKarma.award(p, award);
        }
    }
    private static final class Pressure extends DamageSource {
        final Attack attack;
        boolean landed;
        Pressure(ServerPlayer p, Attack attack) { super(p.registryAccess().holderOrThrow(PRESSURE), p); this.attack = attack; }
    }
    static void strike(ServerPlayer p, LivingEntity e, Attack attack, float amount) {
        if (!SinTargets.canTarget(p, e) || !SinDamage.positive(amount)) return;
        var source = new Pressure(p, attack);
        hurt(e, source, amount);
        // Resolve once, after all mark listeners. The delayed B blast is not another cast.
        if (source.landed && of(p).casting) SinResonanceManager.skill(p, e, SinType.SLOTH);
    }
    private static void hurt(LivingEntity e, DamageSource src, float amount) {
        if (e instanceof EnderDragon d) d.hurt(d.head, src, amount); else e.hurt(src, amount);
    }
    static void expose(ServerPlayer p, LivingEntity e, float bonus) { exposeFor(p, e, bonus, 60); }
    static void exposeFor(ServerPlayer p, LivingEntity e, float bonus, int ticks) {
        var old = e.getData(EXPOSED);
        if (old.until <= now(p) || old.bonus <= bonus) e.setData(EXPOSED, new Exposure(now(p) + ticks, bonus));
    }
    static Attack bowAttack(float q, float spent, float penetration) {
        return new Attack(q, spent, penetration, true, false);
    }

    /** Binds a pre-built Attack to one arrow; every arrow of the volley shares the same instance. */
    static void launchBow(ServerPlayer p, Projectile projectile, Attack attack) {
        var v = new Volley();
        v.owner = p.getUUID();
        v.lifetime = of(p).lifetime;
        v.attack = attack;
        projectile.setData(SHOT, v);
        activity(p);
    }

    /** True only for the first arrow of one volley that lands on this target. */
    public static boolean claimResonance(Projectile arrow, LivingEntity target) {
        if (!arrow.hasData(SHOT)) return true;
        var attack = arrow.getData(SHOT).attack;
        return attack == null || attack.resonanceHits.add(target.getUUID());
    }

    static void arrowHurt(ServerPlayer p, SlothArrow arrow, LivingEntity e, float amount) {
        if (!SinTargets.canTarget(p, e) || !SinDamage.positive(amount)) return;
        var source = new DamageSource(p.registryAccess().holderOrThrow(ARROW), arrow, p);
        hurt(e, source, amount);
    }

    public static void launch(ServerPlayer p, Projectile projectile, Object volley) {
        var s = of(p);
        if (s.volleyKey != volley) {
            s.volleyKey = volley;
            s.volley = new Volley();
            s.volley.owner = p.getUUID();
            s.volley.lifetime = s.lifetime;
            activity(p);
        }
        projectile.setData(SHOT, s.volley);
    }
    private static Attack weapon(ServerPlayer p, DamageSource source) {
        if (!SinDamage.weapon(source)) return null;
        boolean bow = source.getDirectEntity() instanceof SlothArrow;
        if (!bow && (of(p).casting || of(p).stance)) return null;
        if (source.getDirectEntity() == p && source.is(DamageTypes.PLAYER_ATTACK))
            return swings.computeIfAbsent(source, ignored -> basic(p));
        if (!(source.getDirectEntity() instanceof Projectile shot) || !shot.hasData(SHOT)) return null;
        var v = shot.getData(SHOT);
        if (!p.getUUID().equals(v.owner) || v.lifetime != of(p).lifetime) return null;
        if (v.attack == null) {
            if (bow) return null;
            v.attack = basic(p);
        }
        return v.attack;
    }
    private static Attack basic(ServerPlayer p) {
        float q = awake(p) ? charge(p) : 0;
        return new Attack(q, q, q >= 100 ? (.25f + .10f * passive(p, "crushing_inertia")) * SlothPower.scale() : 0, true, false);
    }
    static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener((EntityJoinLevelEvent event) -> {
            if (!event.loadedFromDisk() && event.getEntity() instanceof ThrownTrident shot && shot.getOwner() instanceof ServerPlayer p
                    && p.isUsingItem() && p.getUsedItemHand() == InteractionHand.MAIN_HAND) launch(p, shot, new Object());
        });
        bus.addListener(EventPriority.HIGH, SlothDamage::incoming);
        bus.addListener(EventPriority.LOWEST, SlothDamage::before);
        bus.addListener(EventPriority.HIGHEST, SlothDamage::after);
    }
    private static void incoming(LivingIncomingDamageEvent event) {
        var src = event.getSource();
        var e = event.getEntity();
        if (!(src.getEntity() instanceof ServerPlayer p) || !SinTargets.canTarget(p, e) || !SinDamage.positive(event.getAmount())
                || src.is(PIERCE) || src instanceof SinResonanceManager.ReactionDamage) return;
        float exposure = e.hasData(EXPOSED) && e.getData(EXPOSED).until > now(p) ? e.getData(EXPOSED).bonus : 0;
        if (SinTargets.isBoss(e)) {
            if (insideField(p, e)) exposure = Math.max(exposure, fieldBonus(p));
            for (var owner : p.serverLevel().players()) {
                if (owner != p && owner.isAlliedTo(p) && insideField(owner, e) && SinTargets.canTarget(owner, e))
                    exposure = Math.max(exposure, fieldBonus(owner));
            }
        }
        if (exposure > 0) event.setAmount(event.getAmount() * (1 + exposure));
        Attack a = src instanceof Pressure pressure ? pressure.attack : weapon(p, src);
        if (a == null) return;
        pending.put(event.getContainer(), a);
        if (a.weapon) event.setAmount(event.getAmount() * (1 + SlothPower.bonus(p, a.q)));
        if (a.penetration > 0) event.addReductionModifier(DamageContainer.Reduction.ARMOR,
                (damage, reduction) -> reduction * (1 - Math.min(1, a.penetration)));
    }
    /** Called inside each boss' own Pre listener, after its phase multiplier but before clamping. */
    public static float limit(LivingDamageEvent.Pre event, float amount, float floor) {
        var e = event.getEntity();
        float capped = Math.min(amount, Math.max(0, e.getHealth() - floor) + e.getAbsorptionAmount());
        if (amount > capped && pending.containsKey(event.getContainer())) {
            floors.put(event.getContainer(), floor);
            sample(event, amount, floor);
        }
        return capped;
    }
    private static void sample(LivingDamageEvent.Pre event, float amount, float floor) {
        var e = event.getEntity();
        samples.put(e, new Sample(event.getSource(), pending.get(event.getContainer()), e.getHealth(), e.getAbsorptionAmount(), amount, floor));
    }
    private static void before(LivingDamageEvent.Pre event) {
        if (!(event.getEntity().level() instanceof ServerLevel)) return;
        if (floors.remove(event.getContainer()) == null && event.getSource().getEntity() instanceof ServerPlayer)
            sample(event, event.getNewDamage(), 0);
        pending.remove(event.getContainer());
    }
    private static void after(LivingDamageEvent.Post event) {
        var e = event.getEntity();
        if (!(e.level() instanceof ServerLevel)) return;
        var sample = samples.remove(e);
        var src = event.getSource();
        if (sample == null || sample.source != src || !(src.getEntity() instanceof ServerPlayer p)) {
            if (event.getNewDamage() > 0) SlothKarma.opener(e, null, false);
            return;
        }
        // This sample covers all player hits, including vanilla attacks, even without Sloth unlocked.
        float healthLost = Math.max(0, sample.health - e.getHealth());
        CombatHud.damage(p, e, src, healthLost);
        float loss = healthLost + Math.max(0, sample.shield - e.getAbsorptionAmount());
        if (!SinDamage.positive(loss)) return;
        if (src instanceof Pressure pressure) pressure.landed = true;
        var a = sample.attack;
        boolean opener = SlothKarma.opener(e, a == null ? null : p, sample.health >= e.getMaxHealth());
        if (a != null) a.landed(p, e, sample, loss, opener);
        var s = of(p);
        if (a != null && insideField(p, e) && SinTargets.eligible(p, e)) s.echo += loss;
        if (s.markReady && (a != null && a.weapon || s.casting) && !src.is(PIERCE)
                && !(src instanceof SinResonanceManager.ReactionDamage) && SinTargets.eligible(p, e) && wearsMark(p)) {
            forceMark(p,e);
        }
    }
    private static boolean insideField(ServerPlayer owner, LivingEntity target) {
        if (!owner.hasData(STATE) || !ultimate(owner) || !owner.isAlive() || owner.isSpectator()) return false;
        int r = of(owner).radius;
        return owner.distanceToSqr(target) <= r*r && owner.hasLineOfSight(target);
    }
    private static float fieldBonus(ServerPlayer owner) {
        return SlothPower.vulnerability((float)KarmaScaling.primary(owner, SinType.SLOTH));
    }
    public static float guard(ServerPlayer p, DamageSource src, float damage, float raw) {
        return absorb(p, reduce(p, src, damage, raw));
    }
    public static float reduce(ServerPlayer p, DamageSource src, float damage, float raw) {
        var s = of(p);
        if (s.stance && s.hold.id().equals("stasis_veil") && src.getEntity() instanceof LivingEntity attacker
                && (SinTargets.rewards(p, attacker) || attacker instanceof ServerPlayer && SinTargets.canTarget(p, attacker))
                && !src.is(DamageTypes.THORNS) && !src.is(com.sincrown.gluttony.GluttonyDamage.ACID)
                && SinDamage.positive(raw)) {
            s.pain = Math.min(100, s.pain + raw);
            sync(p);
        }
        if (src.getEntity() instanceof LivingEntity attacker && SinTargets.isBoss(attacker)
                && (ultimate(p) || p.serverLevel().players().stream().anyMatch(owner -> owner != p
                    && owner.isAlliedTo(p) && insideField(owner, p)))) damage *= .8f;
        return damage * (1 - reduction(p));
    }
    public static float absorb(ServerPlayer p, float damage) {
        var s = of(p);
        float blocked = Math.min(shield(p), damage);
        if (blocked > 0) { s.shield -= blocked; sync(p); }
        return damage - blocked;
    }

    public static void forceMark(ServerPlayer p, LivingEntity e) {
        var s = of(p);
        if (e == null) { s.markReady = true; sync(p); return; }
        s.markReady = false;
        s.idle = 0;
        SinResonanceManager.proc(p, e, SinType.SLOTH);
        float multiplier = (float)SinWorldData.get(p.server).markMultiplier(p);
        if (e.isAlive()) hurt(e, SinResonanceManager.slothMark(p),
                (5 + .25f * SkillPower.attack(p)) * multiplier * SlothPower.scale());
        ModSounds.sloth(p, "mark");
        sync(p);
    }
}
