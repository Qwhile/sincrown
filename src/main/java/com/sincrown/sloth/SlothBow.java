package com.sincrown.sloth;

import com.sincrown.SinCrown;
import com.sincrown.data.SinData;
import com.sincrown.network.SlothBowHudPayload;
import com.sincrown.registry.ModSounds;
import com.sincrown.registry.SlothItems;
import com.sincrown.sin.SinTargets;
import com.sincrown.sin.SkillPower;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredRegister;
import static com.sincrown.sin.SinType.SLOTH;

/** Server-authoritative draw and volley controller for the Stasis Longbow. */
public final class SlothBow {
    private SlothBow() {}

    public static final int MIN_TICKS = 24;
    public static final int MAX_TICKS = 100;
    public static final int MAX_ARROWS = 6;
    public static final double ACQUIRE_RANGE = 36.0;
    private static final double CONE_DOT = Math.cos(Math.toRadians(50.0));
    private static final double BASE_DAMAGE = 3.5;
    private static final double ATTACK_SCALE = 0.25;

    public static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, SinCrown.MODID);
    public static final Supplier<EntityType<SlothArrow>> ARROW = TYPES.register("stasis_arrow",
            () -> EntityType.Builder.<SlothArrow>of(SlothArrow::new, MobCategory.MISC).sized(.35f, .35f)
                    .noSave().noSummon().clientTrackingRange(6).updateInterval(1).build("sincrown:stasis_arrow"));

    private static final AttributeModifier DRAW_SLOW = new AttributeModifier(SinCrown.id("sloth_bow_draw"), -0.30,
            AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    private static final Supplier<AttachmentType<BowState>> STATE = SinData.TYPES.register("sloth_bow",
            () -> AttachmentType.builder(BowState::new).build());

    private static final class BowState {
        boolean drawing;
        long start, until, serial;
        Volley pending;
        String lastSent = "";
    }

    private static final class Volley {
        final SlothDamage.Attack attack;
        final int total;
        final int[] targets;
        final int[] allowed;
        final Vec3 look;
        int spawned;
        long next;

        Volley(SlothDamage.Attack attack, int total, int[] targets, int[] allowed, Vec3 look) {
            this.attack = attack;
            this.total = total;
            this.targets = targets;
            this.allowed = allowed;
            this.look = look;
        }
    }

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        var game = NeoForge.EVENT_BUS;
        game.addListener((PlayerTickEvent.Post e) -> { if (e.getEntity() instanceof ServerPlayer p) tick(p); });
        game.addListener((LivingEvent.LivingJumpEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && drawing(p)) interrupt(p);
        });
    }

    private static BowState state(ServerPlayer p) { return p.getData(STATE); }
    public static boolean drawing(ServerPlayer p) { return p.hasData(STATE) && state(p).drawing; }
    private static long now(ServerPlayer p) { return SlothState.now(p); }

    private static boolean blocked(ServerPlayer p) {
        return p.isSprinting() || p.isSwimming() || p.isFallFlying() || p.isPassenger() || p.isSleeping();
    }

    private static boolean eligible(ServerPlayer p) {
        var data = p.getData(SinData.PLAYER);
        return p.isAlive() && !p.isRemoved() && !p.isSpectator() && data.main().orElse(null) == SLOTH
                && SlothState.awake(p);
    }

    private static void removeSlow(ServerPlayer p) {
        p.getAttribute(Attributes.MOVEMENT_SPEED).removeModifier(DRAW_SLOW.id());
    }

    public static boolean begin(ServerPlayer p, ItemStack stack) {
        if (!p.server.isSameThread() || !eligible(p) || blocked(p) || !stack.is(SlothItems.BOW.get()))
            return false;
        if (!p.getMainHandItem().is(SlothItems.BOW.get()) || SlothState.of(p).hold != null) return false;
        long now = now(p);
        BowState st = state(p);
        if (st.drawing || now < st.until) return false;
        st.drawing = true;
        st.start = now;
        st.serial++;
        st.lastSent = "";
        p.getAttribute(Attributes.MOVEMENT_SPEED).addOrUpdateTransientModifier(DRAW_SLOW);
        SlothState.activity(p);
        ModSounds.sloth(p, "bow_draw");
        sync(p, true);
        return true;
    }

    public static void release(ServerPlayer p, ItemStack stack) {
        if (!p.server.isSameThread() || !p.hasData(STATE)) return;
        BowState st = state(p);
        if (!st.drawing) return;
        if (!stack.is(SlothItems.BOW.get()) || !p.getMainHandItem().is(SlothItems.BOW.get())) {
            cancel(p);
            return;
        }
        long age = now(p) - st.start;
        finishDraw(p, (int)Math.clamp(age, 0, MAX_TICKS));
    }

    private static void finishDraw(ServerPlayer p, int elapsed) {
        if (elapsed < MIN_TICKS) {
            cancel(p);
            return;
        }
        fire(p, elapsed);
    }

    private static int countFor(int elapsed) {
        if (elapsed < MIN_TICKS) return 0;
        return Math.min(MAX_ARROWS, 1 + (elapsed - MIN_TICKS) / 15);
    }

    public static int cooldownFor(int arrows) { return 10 + 5 * arrows; }

    private static void fire(ServerPlayer p, int elapsed) {
        BowState st = state(p);
        if (st == null || !st.drawing) return;
        st.drawing = false;
        removeSlow(p);
        int ticks = Math.clamp(elapsed, MIN_TICKS, MAX_TICKS);
        int arrows = Math.min(MAX_ARROWS, 1 + (ticks - MIN_TICKS) / 15);
        if (ticks >= MAX_TICKS) arrows = MAX_ARROWS;
        var targets = candidates(p, 3);
        int[] assignment = new int[arrows];
        Arrays.fill(assignment, -1);
        int[] allowed = targets.stream().mapToInt(LivingEntity::getId).toArray();
        if (!targets.isEmpty()) {
            for (int i = 0; i < arrows; i++) assignment[i] = targets.get(i % targets.size()).getId();
        }
        float q = SlothState.charge(p);
        float pierce = q >= 100 ? (.25f + .10f * SlothState.passive(p, "crushing_inertia")) * SlothPower.scale() : 0;
        var attack = SlothDamage.bowAttack(q, q, pierce);
        st.pending = new Volley(attack, arrows, assignment, allowed, p.getLookAngle().normalize());
        st.until = now(p) + cooldownFor(arrows);
        SlothState.activity(p);
        ModSounds.sloth(p, arrows >= 4 ? "bow_volley" : "bow_loose");
        spawn(p, st);
        sync(p, true);
    }

    private static void spawn(ServerPlayer p, BowState st) {
        Volley volley = st.pending;
        if (volley == null) return;
        int index = volley.spawned++;
        LivingEntity target = null;
        int id = volley.targets[index];
        if (id >= 0) {
            var entity = p.serverLevel().getEntity(id);
            if (entity instanceof LivingEntity living && SinTargets.canTarget(p, living)) target = living;
        }
        Vec3 look = volley.look;
        if (volley.allowed.length == 0) {
            float offset = (index - (volley.total - 1) / 2f) * 6f;
            look = Vec3.directionFromRotation(p.getXRot(), p.getYRot() + offset);
        }
        SlothArrow.fire(SlothBow.ARROW.get(), p, target, look, volley.attack, volley.allowed);
        if (volley.spawned >= volley.total) st.pending = null;
        else volley.next = now(p) + 1;
    }

    private static void tick(ServerPlayer p) {
        if (!p.hasData(STATE)) return;
        BowState st = state(p);
        long now = now(p);
        if (st.drawing) {
            if (!p.isAlive() || p.isRemoved() || p.isSpectator() || !eligible(p) || blocked(p)
                    || !p.isUsingItem() || p.getUsedItemHand() != net.minecraft.world.InteractionHand.MAIN_HAND
                    || !p.getUseItem().is(SlothItems.BOW.get())) {
                cancel(p);
                if (p.isUsingItem() && p.getUseItem().is(SlothItems.BOW.get())) p.stopUsingItem();
            } else if (now - st.start >= MAX_TICKS) {
                fire(p, MAX_TICKS);
                if (p.isUsingItem() && p.getUseItem().is(SlothItems.BOW.get())) p.stopUsingItem();
            } else if (now > st.start && (now - st.start) % 5 == 0) {
                sync(p, false);
            }
        }
        if (st.pending != null && now >= st.pending.next) {
            if (!p.isAlive() || p.isRemoved() || p.isSpectator() || !eligible(p)) st.pending = null;
            else spawn(p, st);
        }
    }

    public static void cancel(ServerPlayer p) {
        if (!p.hasData(STATE)) return;
        BowState st = state(p);
        if (!st.drawing) return;
        st.drawing = false;
        removeSlow(p);
        SlothState.activity(p);
        sync(p, true);
    }

    /** Called by skill input before a cast; an already fired volley keeps flying. */
    public static void interrupt(ServerPlayer p) {
        if (!drawing(p)) return;
        cancel(p);
        if (p.isUsingItem() && p.getUseItem().is(SlothItems.BOW.get())) p.stopUsingItem();
    }

    /** Called from SlothState.clear without touching the rest of the Sloth state. */
    public static void clearState(ServerPlayer p) {
        removeSlow(p);
        if (p.hasData(STATE)) p.removeData(STATE);
    }

    private static void sync(ServerPlayer p, boolean force) {
        if (!p.hasData(STATE)) return;
        BowState st = state(p);
        long now = now(p);
        int draw = st.drawing ? (int)Math.clamp(now - st.start, 0, MAX_TICKS) : 0;
        int arrows = st.drawing ? countFor(draw) : 0;
        int cooldown = (int)Math.max(0, st.until - now);
        int[] ids = {-1, -1, -1};
        if (st.drawing) {
            var targets = candidates(p, 3);
            for (int i = 0; i < targets.size() && i < 3; i++) ids[i] = targets.get(i).getId();
        }
        String key = draw + "|" + arrows + "|" + cooldown + "|" + ids[0] + "," + ids[1] + "," + ids[2];
        if (!force && key.equals(st.lastSent)) return;
        st.lastSent = key;
        PacketDistributor.sendToPlayer(p, new SlothBowHudPayload(now, draw, arrows, cooldown, ids[0], ids[1], ids[2]));
    }

    /** Targets in the forward 50-degree half-cone with line of sight, best aim first. */
    private static List<LivingEntity> candidates(ServerPlayer p, int limit) {
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle().normalize();
        return p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(ACQUIRE_RANGE), e ->
                        SinTargets.canTarget(p, e) && e.distanceToSqr(p) <= ACQUIRE_RANGE * ACQUIRE_RANGE
                                && e.getBoundingBox().getCenter().subtract(eye).normalize().dot(look) >= CONE_DOT
                                && p.hasLineOfSight(e))
                .stream().sorted(Comparator.<LivingEntity>comparingDouble(e ->
                                -e.getBoundingBox().getCenter().subtract(eye).normalize().dot(look))
                        .thenComparingDouble(e -> e.distanceToSqr(p)))
                .limit(limit).toList();
    }

    /** Retarget only to another target that was in this volley's original lock set. */
    static LivingEntity retarget(ServerPlayer p, SlothArrow arrow, int[] allowed) {
        LivingEntity best = null;
        for (int id : allowed) {
            if (!(arrow.level().getEntity(id) instanceof LivingEntity e)) continue;
            if (!SinTargets.canTarget(p, e) || e.distanceToSqr(arrow) > 64 * 64 || !clearShot(arrow, arrow.position(), e)) continue;
            if (best == null || e.distanceToSqr(arrow) < best.distanceToSqr(arrow)) best = e;
        }
        return best;
    }

    static boolean clearShot(SlothArrow arrow, Vec3 from, LivingEntity target) {
        Vec3 center = target.getBoundingBox().getCenter();
        var hit = arrow.level().clip(new ClipContext(from, center, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, arrow));
        return hit.getType() == HitResult.Type.MISS || hit.getLocation().distanceToSqr(from) >= center.distanceToSqr(from) - .6;
    }

    static void impact(ServerPlayer p, SlothArrow arrow, LivingEntity e) {
        if (!SinTargets.canTarget(p, e)) return;
        boolean boss = SinTargets.isBoss(e), immune = SinTargets.resonanceImmune(e);
        float raw = (float)(BASE_DAMAGE + ATTACK_SCALE * SkillPower.attack(p));
        if (immune) raw *= boss ? 1.15f : 1.08f;
        SlothDamage.arrowHurt(p, arrow, e, raw);
        if (e.isAlive()) {
            if (!boss) slow(p, e);
            if (!immune) SlothDamage.exposeFor(p, e, boss ? .15f : .08f, boss ? 100 : 80);
        }
        var at = e.position();
        p.serverLevel().sendParticles(ParticleTypes.SNOWFLAKE, at.x, at.y + e.getBbHeight() * .55, at.z,
                7, .2, .2, .2, .025);
        ModSounds.sloth(p, "bow_hit");
    }

    static void impactBlock(ServerPlayer p, Vec3 at) {
        p.serverLevel().sendParticles(ParticleTypes.SNOWFLAKE, at.x, at.y, at.z, 9, .25, .25, .25, .03);
    }

    // Package-private helpers for the server GameTests, which drive draw time and volley spawning directly.
    static int countForTest(int elapsed) { return countFor(elapsed); }
    static List<LivingEntity> candidatesForTest(ServerPlayer p) { return candidates(p, 3); }
    static void backdateForTest(ServerPlayer p, int ticks) { if (p.hasData(STATE) && state(p).drawing) state(p).start = now(p) - ticks; }
    static void flushVolleyForTest(ServerPlayer p) {
        if (!p.hasData(STATE)) return;
        BowState st = state(p);
        while (st.pending != null) spawn(p, st);
    }
    static void clearCooldownForTest(ServerPlayer p) { if (p.hasData(STATE)) state(p).until = now(p); }
    static int cooldownLeftForTest(ServerPlayer p) { return p.hasData(STATE) ? (int)Math.max(0, state(p).until - now(p)) : 0; }

    private static void slow(ServerPlayer p, LivingEntity e) {
        int base = 40 + (SlothState.passive(p, "lingering_weight") > 0 ? 20 : 0);
        var existing = e.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        int amp = 1, duration = Math.min(100, base);
        if (existing != null) {
            amp = Math.max(amp, existing.getAmplifier());
            duration = Math.max(duration, existing.getDuration() > 100 ? existing.getDuration() : Math.min(100, existing.getDuration()));
        }
        e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, duration, amp, false, false), p);
    }
}
