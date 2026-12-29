package com.sincrown.envy;

import com.sincrown.pride.PrideEcho;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.SkillPower;
import net.minecraft.server.level.ServerPlayer;

final class PrideReflection {
    private PrideReflection() {}
    static Runnable prepare(ServerPlayer p, String id) {
        if (EnvyCombat.cross(p) || !EnvyCombat.ownsEcho(p,id)) return null;
        return switch (id) {
            case "imperial_verdict" -> {
                var targets = PrideEcho.targets(p);
                yield targets.isEmpty() ? null : () -> {
                    for (var e : targets) {
                        EnvyCombat.shadow(p,e,10+1.5f*SkillPower.attack(p));
                        EnvyFx.arc(p,e);
                    }
                    ModSounds.pride(p,"verdict");
                };
            }
            case "disdainful_step" -> {
                var to = PrideEcho.destination(p);
                yield p.isPassenger() || to.distanceToSqr(p.position())<.01 ? null : () -> {
                    p.teleportTo(to.x,to.y,to.z);
                    p.fallDistance=0;
                    ModSounds.pride(p,"step");
                };
            }
            default -> null;
        };
    }
}
