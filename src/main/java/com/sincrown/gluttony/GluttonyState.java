package com.sincrown.gluttony;

import com.sincrown.SinCrown;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.data.SinData;
import com.sincrown.network.GluttonyHudPayload;
import com.sincrown.registry.GluttonyItems;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.*;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.*;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.network.PacketDistributor;
import static com.sincrown.sin.SinType.GLUTTONY;
import static net.minecraft.world.entity.ai.attributes.Attributes.*;

public final class GluttonyState {
    private static final Supplier<AttachmentType<GluttonyState>> STATE = SinData.TYPES.register("gluttony_state",
            () -> AttachmentType.builder(GluttonyState::new).build());
    private static final ResourceLocation MAW = SinCrown.id("endless_maw"), BUFF = SinCrown.id("feast_strength");
    private static final List<Holder<Attribute>> ATTRIBUTES = List.of(MAX_HEALTH, ATTACK_DAMAGE, ARMOR, ARMOR_TOUGHNESS,
            SCALE, STEP_HEIGHT, ENTITY_INTERACTION_RANGE, BLOCK_INTERACTION_RANGE, KNOCKBACK_RESISTANCE, SAFE_FALL_DISTANCE,
            MOVEMENT_SPEED, BLOCK_BREAK_SPEED, JUMP_STRENGTH, ATTACK_SPEED);
    private final Set<ResourceLocation> foods = new LinkedHashSet<>();
    private float mass, shield, applied = 1;
    long shieldUntil, feast, eclipse, fresh, combat, nextHeal, nextMeat, nextDigest, nextShock, nextBulk, nextKillRefund, iron, fruit, decay;
    private GluttonyHudPayload last;

    static void register() { GluttonyFood.register(); }
    public static GluttonyState of(ServerPlayer p) { return p.getData(STATE); }
    static long now(ServerPlayer p) { return p.level().getGameTime(); }
    public static boolean main(ServerPlayer p) { return p.getData(SinData.PLAYER).main().orElse(null) == GLUTTONY; }
    public static boolean awake(ServerPlayer p) { return main(p) && knows(p, "gluttony_awakening"); }
    static boolean knows(ServerPlayer p, String id) { return p.getData(SinData.PLAYER).hasSkill(GLUTTONY, id); }
    static float passive(ServerPlayer p, String id) { return p.getData(SinData.PLAYER).passive(GLUTTONY, id); }
    public static boolean giant(ServerPlayer p) { return of(p).eclipse > now(p); }
    public static boolean frenzy(ServerPlayer p) { return of(p).feast > now(p); }
    public static boolean relic(ServerPlayer p) { return !GluttonyItems.relic(p).isEmpty(); }
    public static int cap(ServerPlayer p) { return giant(p) ? 145 : relic(p) ? 120 : knows(p, "feast_cycle") ? 100 : 75; }
    public static float mass(ServerPlayer p) { return of(p).mass; }
    public static int variety(ServerPlayer p) { return of(p).foods.size(); }
    public static float appliedScale(ServerPlayer p) { return of(p).applied; }
    public static float targetScale(ServerPlayer p) {
        if (!main(p)) return 1.25f;
        return scale(p, giant(p));
    }
    static float scale(ServerPlayer p, boolean eclipse) {
        double base = 1 + 1.05 * mass(p)/100 * (1 + .04 * variety(p)) * (1 + .25 * (KarmaScaling.primary(p, GLUTTONY)-1));
        double max = SinCrownConfig.GLUTTONY_MAX_SCALE.get();
        return (float)(eclipse ? Math.min(max, base + .55) : Math.min(base, Math.min(2.85, max)));
    }
    public static float sizeMult(ServerPlayer p) { return SkillPower.sizeMult(targetScale(p)); }
    public static float reachMult(ServerPlayer p) { return SkillPower.reachMult(targetScale(p)); }
    public static GluttonyEcho.FeastPower power(ServerPlayer p) {
        double value = mass(p)/100.0 * (1 + .05 * variety(p)) * SinCrownConfig.GLUTTONY_POWER.get() * KarmaScaling.primary(p, GLUTTONY);
        return new GluttonyEcho.FeastPower(10*value, 24*value, Math.min(28, 8.5*value), targetScale(p));
    }
    public static float reduction(ServerPlayer p) {
        float ratio = main(p) ? mass(p)/100 : .25f;
        return Math.min(.35f, (float)(.2 * ratio * KarmaScaling.defense(p, GLUTTONY))) * passive(p, "unstoppable_mass");
    }
    public static float shield(ServerPlayer p) { return of(p).shieldUntil > now(p) ? of(p).shield : 0; }
    public static void shield(ServerPlayer p, float amount) {
        if (com.sincrown.pride.Pride.aegis(p, amount)) return;
        var s = of(p);
        s.shield = Math.min(giant(p) ? 48 : 32, shield(p) + amount);
        s.shieldUntil = now(p) + 120;
    }
    public static float absorb(ServerPlayer p, float damage) {
        float used = Math.min(shield(p), damage);
        of(p).shield -= used;
        return damage - used;
    }
    public static float guard(ServerPlayer p, float damage) { return absorb(p, damage * (1 - reduction(p))); }
    public static void gain(ServerPlayer p, float amount) {
        if (!awake(p) || giant(p)) return;
        var s = of(p);
        int max = cap(p);
        float old = s.mass;
        s.mass = Math.clamp(old + amount, 0, max);
        if (old < max && s.mass >= max && s.feast == 0 && knows(p, "feast_cycle")) {
            s.feast = now(p) + GluttonyGrowth.frenzyTicks(variety(p), relic(p));
            ModSounds.maw(p, ModSounds.FEAST);
        }
    }
    static void renew(ServerPlayer p) {
        var s = of(p);
        if (s.fresh < now(p)) s.foods.clear();
        s.fresh = now(p) + 1200;
        s.decay = 0;
    }
    static void taste(ServerPlayer p, ResourceLocation item, float amount) {
        if (!awake(p)) return;
        renew(p);
        var foods = of(p).foods;
        if (item != null && foods.size() < (relic(p) ? 8 : 6)) foods.add(item);
        gain(p, amount * GluttonyGrowth.conversion(foods.size()));
    }
    static void eclipse(ServerPlayer p) {
        var s = of(p);
        s.eclipse = now(p) + 240;
        s.mass = 145;
        s.feast = 0;
        refresh(p);
    }
    static void refund(ServerPlayer p, int ticks, String id) {
        SinEngine.update(p, d -> d.update(GLUTTONY, d.paths().get(GLUTTONY).refund(now(p), ticks, id)));
    }
    static void surge(ServerPlayer p) {
        int ticks = Math.round(40 * passive(p, "digestive_surge"));
        if (ticks > 0) refund(p, ticks, null);
    }
    static void tick(ServerPlayer p) {
        var s = of(p);
        long time = now(p);
        if (s.iron != 0 || s.fruit != 0) {
            if (s.iron <= time) s.iron = 0;
            if (s.fruit <= time) s.fruit = 0;
            modify(p, ATTACK_DAMAGE, BUFF, Math.max(s.iron > 0 ? .12 * passive(p, "iron_stomach") : 0, s.fruit > 0 ? .15 : 0));
        }
        if (s.eclipse != 0 && s.eclipse <= time) {
            s.eclipse = 0;
            GluttonyCombat.finish(p);
            s.shield = Math.min(32, s.shield);
            if (!awake(p)) {
                s.mass = 0;
                refresh(p);
            }
        } else if (giant(p) && (s.eclipse - time) % 40 == 0) GluttonyCombat.pulse(p);
        if (awake(p) || giant(p)) {
            GluttonyFood.clamp(p);
            if (time % 20 == 0) GluttonyFood.autoEat(p);
            s.mass = Math.min(s.mass, cap(p));
            while (s.foods.size() > (relic(p) ? 8 : 6)) s.foods.remove(s.foods.iterator().next());
            if (s.feast != 0 && s.feast <= time) {
                s.feast = 0;
                s.mass *= .75f;
                float backlash = Math.min(3, p.getHealth() - 1);
                if (backlash > 0) p.hurt(p.damageSources().magic(), backlash);
                p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60));
                ModSounds.maw(p, ModSounds.BACKLASH);
            }
            if (time > s.fresh || p.getFoodData().getFoodLevel() == 0) {
                s.foods.clear();
                if (s.decay == 0) s.decay = time + 20;
                if (time >= s.decay && !giant(p) && !frenzy(p)) {
                    s.mass = s.mass < .05f ? 0 : s.mass * .92f;
                    s.decay = time + 20;
                }
            }
            refresh(p);
            GluttonyMassImpact.tick(p);
        }
        if (time % 5 == 0) {
            boolean mark = !main(p) && GluttonyItems.mark(p);
            if (main(p) || mark || s.last != null && s.last.mark()) {
                var msg = new GluttonyHudPayload(s.mass, cap(p), variety(p), targetScale(p), s.applied, s.feast, s.eclipse, s.fresh, mark);
                if (!msg.equals(s.last)) PacketDistributor.sendToPlayer(p, msg);
                s.last = msg;
            }
        }
    }

    private static boolean fits(ServerPlayer p, float scale) {
        var box = p.getDimensions(Pose.STANDING).scale(scale / p.getScale()).makeBoundingBox(p.position());
        return !p.level().getBlockCollisions(p, box.deflate(1e-5)).iterator().hasNext();
    }
    private static float fit(ServerPlayer p, float target) {
        if (p.isShiftKeyDown() || p.getPose() != Pose.STANDING || target <= 1) return 1;
        if (fits(p, target)) return target;
        float low = 1, high = target;
        for (int i = 0; i < 9; i++) {
            float mid = (low + high) / 2;
            if (fits(p, mid)) low = mid; else high = mid;
        }
        float prior = of(p).applied;
        return prior <= low && low - prior < .02f ? prior : low;
    }
    public static void refresh(ServerPlayer p) {
        var f = power(p);
        var s = of(p);
        float fit = fit(p, f.scale());
        double size = Math.min(1, (f.scale()-1)/2.2);
        double massRatio = mass(p) / 100.0;
        double mobility = SinCrownConfig.GLUTTONY_MOBILITY.get();
        boolean boosted = main(p) && (awake(p) || giant(p));
        modify(p, MAX_HEALTH, MAW, f.health());
        modify(p, ATTACK_DAMAGE, MAW, f.attack());
        modify(p, ARMOR, MAW, f.armor());
        modify(p, ARMOR_TOUGHNESS, MAW, Math.min(12, .35 * f.attack()));
        modify(p, SCALE, MAW, fit-1);
        s.applied = fit;
        modify(p, STEP_HEIGHT, MAW, boosted ? Math.min(2.4, .022*mass(p)*mobility) : Math.min(1.5, fit-1));
        modify(p, ENTITY_INTERACTION_RANGE, MAW, boosted ? 2.8*size + Math.min(4.0, .04*mass(p)*mobility) : 2.8*size);
        modify(p, BLOCK_INTERACTION_RANGE, MAW, boosted ? 2*size + Math.min(3.5, .035*mass(p)*mobility) : 2*size);
        modify(p, KNOCKBACK_RESISTANCE, MAW, .85*size);
        modify(p, SAFE_FALL_DISTANCE, MAW, boosted ? Math.min(65, .65*mass(p)*mobility) : 8*size);
        modify(p, MOVEMENT_SPEED, MAW, boosted
                ? Math.min(.55, (.08*size + .34*massRatio)*KarmaScaling.defense(p, GLUTTONY)*mobility)
                : Math.min(.15, .12*size*KarmaScaling.defense(p, GLUTTONY)));
        modify(p, BLOCK_BREAK_SPEED, MAW, boosted ? Math.min(.58, .40*massRatio*mobility) : 0);
        modify(p, JUMP_STRENGTH, MAW, boosted ? Math.min(.65, .45*massRatio*mobility) : 0);
        modify(p, ATTACK_SPEED, MAW, boosted ? -Math.min(.35, .22*massRatio*mobility) : 0);
    }
    private static void modify(ServerPlayer p, Holder<Attribute> key, ResourceLocation id, double value) {
        var a = p.getAttribute(key);
        if (a == null) return;
        var old = a.getModifier(id);
        if ((old == null ? 0 : old.amount()) == value) return;
        float fraction = p.getHealth() / p.getMaxHealth();
        a.removeModifier(id);
        if (value != 0) a.addTransientModifier(new AttributeModifier(id, value,
                key == MOVEMENT_SPEED || key == BLOCK_BREAK_SPEED || key == ATTACK_SPEED || id == BUFF
                ? AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL : AttributeModifier.Operation.ADD_VALUE));
        if (key == MAX_HEALTH) p.setHealth(Math.min(1, fraction) * p.getMaxHealth());
        if (key == SCALE) p.refreshDimensions();
    }
    public static void clear(ServerPlayer p) {
        if (!p.hasData(STATE)) return;
        for (var key : ATTRIBUTES) modify(p, key, MAW, 0);
        modify(p, ATTACK_DAMAGE, BUFF, 0);
        p.removeData(STATE);
        GluttonyMassImpact.reset(p);
        GluttonyCombat.clear(p);
    }
}
