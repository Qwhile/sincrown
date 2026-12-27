package com.sincrown.envy;

import com.sincrown.lust.LustEcho;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.SkillPower;
import java.util.Comparator;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Envy shadow hits and temporary guard, without opening a Lust graph or touching the donor. */
final class LustReflection {
    private LustReflection() {}

    static Runnable prepare(ServerPlayer p, String id) {
        if (EnvyCombat.cross(p) || !EnvyCombat.ownsEcho(p, id)) return null;
        return switch (id) {
            case "thorn_kiss" -> {
                Vec3 forward = Vec3.directionFromRotation(0, p.getYRot());
                var targets = EnvyCombat.nearby(p, p, 6.5).stream().filter(e -> {
                    var delta = e.position().subtract(p.position()).multiply(1, 0, 1);
                    return forward.dot(delta) >= .5 * delta.length();
                }).toList();
                yield targets.isEmpty() ? null : () -> kiss(p, targets);
            }
            case "silk_step" -> LustEcho.prepareStep(p);
            case "thorn_vow" -> {
                var targets = EnvyCombat.nearby(p, p, 8).stream()
                        .sorted(Comparator.comparingDouble(e -> p.distanceToSqr(e))).limit(3).toList();
                yield targets.isEmpty() ? null : () -> vow(p, targets);
            }
            default -> null;
        };
    }

    private static void kiss(ServerPlayer p, List<LivingEntity> targets) {
        float damage = 12 + .95f * SkillPower.attack(p);
        float dealt = 0;
        for (var target : targets) {
            float before = target.getHealth() + target.getAbsorptionAmount();
            EnvyCombat.shadow(p, target, damage);
            dealt += Math.max(0, before - target.getHealth() - target.getAbsorptionAmount());
            EnvyFx.arc(target, p);
        }
        if (dealt > 0) EnvyBenefits.shield(p, Math.min(16, dealt * .2f));
        ModSounds.lust(p, "kiss");
    }

    private static void vow(ServerPlayer p, List<LivingEntity> targets) {
        float paid = Math.min(p.getMaxHealth() * .15f, Math.max(0, p.getHealth() - 1));
        if (paid > 0) p.setHealth(p.getHealth() - paid);
        float share = (10 + .85f * SkillPower.attack(p) + 2.5f * paid) / targets.size();
        for (var target : targets) {
            EnvyCombat.shadow(p, target, share);
            EnvyFx.arc(p, target);
        }
        EnvyBenefits.shield(p, 8);
        EnvyFx.ring(p, 1, .5, EnvyFx.JADE, 20);
        ModSounds.lust(p, "vow");
    }
}
