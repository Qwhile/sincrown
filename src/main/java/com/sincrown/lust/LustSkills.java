package com.sincrown.lust;

import com.sincrown.data.SinData;
import com.sincrown.garden.GardenMob;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.SinTargets;
import com.sincrown.sin.SinType;
import com.sincrown.sin.SinResonanceManager;
import com.sincrown.sin.SkillPower;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Server-side effects. The skill engine / item commits the cost and cooldown. */
public final class LustSkills {
    private LustSkills() {}

    public static void cast(ServerPlayer p, String id) {
        var s = LustState.of(p);
        switch (id) {
            case "thorn_kiss" -> kiss(p, s, false);
            case "silk_step" -> step(p, s);
            case "thorn_vow" -> vow(p, s);
            case "crimson_theater" -> s.theater();
        }
    }

    /** The state owns ending the theater; this free cast must not touch either cooldown. */
    public static void finale(ServerPlayer p) {
        kiss(p, LustState.of(p), true);
    }

    private static List<LivingEntity> fan(ServerPlayer p, LustState s) {
        Vec3 forward = Vec3.directionFromRotation(0, p.getYRot());
        return p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(6.5), e -> {
            if (!s.canMark(e) || p.distanceToSqr(e) > 6.5 * 6.5 || !p.hasLineOfSight(e)) return false;
            Vec3 delta = e.position().subtract(p.position()).multiply(1, 0, 1);
            return forward.dot(delta) >= .5 * delta.length();
        });
    }

    private static void kiss(ServerPlayer p, LustState s, boolean finale) {
        float power = s.power(), base = (12 + .95f * SkillPower.attack(p)) * power;
        float shared = .35f * s.passive("shared_agony");
        // Freeze the starting pools: pain inherited from a death in this cast belongs to the next cast.
        Map<LivingEntity, Float> pools = new HashMap<>();
        var marked = s.marks();
        for (var mark : marked) pools.put(mark.target(), mark.pain());
        List<LivingEntity> targets;
        if (finale) targets = marked.stream().map(CharmMark::target).toList();
        else {
            targets = fan(p, s);
            // Resolve existing marks before newly charmed targets can evict them at the cap.
            targets.sort(Comparator.comparing(e -> !pools.containsKey(e)));
        }
        float dealt = 0, total = 0;
        Map<LivingEntity, Float> bursts = new HashMap<>();
        for (var target : targets) {
            if (!s.canMark(target)) continue;
            var mark = s.mark(target);
            dealt += LustTransferDamage.hit(p, target, base, false, true);
            float pain = pools.getOrDefault(target, 0f);
            if (mark == null || !target.isAlive() || pain <= 0) continue;
            float burst = pain * 1.40f * power;
            float loss = LustTransferDamage.hit(p, target, burst, true, true);
            // Lethal hits synchronously transfer the remaining pain in the death handler.
            if (target.isAlive()) mark.drainAmount(pain);
            if (loss <= 0) continue;
            if (pain >= 15 && LustState.hostile(target)) s.detonated();
            dealt += loss;
            bursts.put(target, burst);
            total += burst;
            LustSkillFx.burst(p, target);
        }
        // Sum all other bursts once per recipient, even with uncapped theater marks.
        if (shared > 0 && total > 0) for (var mark : s.marks()) {
            var target = mark.target();
            float echo = (total - bursts.getOrDefault(target, 0f)) * shared;
            if (echo <= 0) continue;
            s.mark(target);
            dealt += LustTransferDamage.hit(p, target, echo, true, true);
            LustSkillFx.burst(p, target);
        }
        // Only actual casts prime the relay. Refractions and the free curtain call are secondary hits.
        if (!finale) for (var target : targets) SinResonanceManager.skill(p, target, SinType.LUST);
        if (dealt > 0) s.shield(Math.min(LustState.SHIELD_CAP, dealt * .25f));
        LustSkillFx.arc(p, finale);
        ModSounds.lust(p, finale ? "finale" : "kiss");
    }

    private static void step(ServerPlayer p, LustState s) {
        if (!LustMovement.movable(p)) return;
        Vec3 start = p.position();
        LivingEntity target = s.aim(s.range());
        boolean swap = target != null && s.get(target) != null;
        if (swap) {
            // A boss in a confined arena may lack a safe landing spot. Preserve the defensive budget.
            if (!LustMovement.exchange(p, target) && !SinTargets.isBoss(target)) return;
            if (SinTargets.isBoss(target)) s.invulnerable(8);
            else if (target instanceof GardenMob nativeMob) nativeMob.onSilkSwap();
            else if (target instanceof com.sincrown.firmament.CrownCantor cantor) cantor.interrupt();
        } else {
            target = LustMovement.dash(p, s);
            if (start.equals(p.position())) return;
        }
        if (target != null) {
            var mark = s.mark(target);
            if (swap && mark != null) s.focus(mark);
            if (mark != null) SinResonanceManager.skill(p, target, SinType.LUST);
            float snare = s.passive("scent_snare");
            if (snare > 0) {
                int ticks = Math.round(60 * snare);
                p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, ticks, 0), p);
                if (!SinTargets.isBoss(target)) {
                    target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, 0), p);
                    target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, ticks, 0), p);
                }
                if (mark != null && (SinTargets.isBoss(target) || (!target.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
                        && !target.hasEffect(MobEffects.WEAKNESS)))) mark.expose(Math.round(80 * snare));
            }
        }
        if (s.passive("unbroken_thread") > 0) s.dash();
        LustSkillFx.thread(p, start.add(0, .9, 0), p.position().add(0, .9, 0));
        ModSounds.lust(p, "step");
    }

    private static void vow(ServerPlayer p, LustState s) {
        var nearby = p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(8),
                e -> s.canMark(e) && p.distanceToSqr(e) <= 64 && s.get(e) == null);
        nearby.sort(Comparator.comparingDouble(e -> p.distanceToSqr(e)));
        int added = 0;
        for (var target : nearby) {
            if (s.mark(target) != null && ++added == 3) break;
        }
        float paid = Math.min(p.getMaxHealth() * .15f, Math.max(0, p.getHealth() - 1));
        if (paid > 0) p.setHealth(p.getHealth() - paid);
        var marks = s.marks();
        float power = s.power();
        float share = (10 + .85f * SkillPower.attack(p) + 2.5f * paid) * power / Math.max(1, marks.size());
        for (var mark : marks) {
            var target = mark.target();
            s.mark(target);
            float loss = LustTransferDamage.hit(p, target, share, false, false);
            if (target.isAlive() && loss > 0) mark.add(loss);
            if (loss > 0) SinResonanceManager.skill(p, target, SinType.LUST);
            LustSkillFx.burst(p, target);
        }
        s.shield((8 + 2.5f * paid) * LustState.scale() * p.getData(SinData.PLAYER).active(SinType.LUST, "thorn_vow"));
        LustSkillFx.vow(p);
        ModSounds.lust(p, "vow");
    }

    /** The item spends energy only when at least one target was actually lashed. */
    public static boolean whip(ServerPlayer p) {
        var s = LustState.of(p);
        Vec3 start = p.getEyePosition();
        Vec3 end = p.serverLevel().clip(new ClipContext(start, start.add(p.getLookAngle().scale(7)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getLocation();
        boolean hit = false;
        for (var target : p.serverLevel().getEntitiesOfClass(LivingEntity.class, new AABB(start, end).inflate(.35), s::canMark)) {
            var box = target.getBoundingBox().inflate(.35);
            if ((!box.contains(start) && box.clip(start, end).isEmpty()) || !p.hasLineOfSight(target)) continue;
            var mark = s.mark(target);
            if (mark == null) continue;
            hit = true;
            LustMovement.pull(p, target);
            float pain = mark.drain(.3f);
            if (pain > 0) LustTransferDamage.hit(p, target, pain * s.activeScale(), true, false);
            LustSkillFx.burst(p, target);
        }
        if (hit) {
            LustSkillFx.thread(p, start, end);
            ModSounds.lust(p, "whip");
        }
        return hit;
    }
}
