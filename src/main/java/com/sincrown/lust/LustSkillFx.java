package com.sincrown.lust;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

final class LustSkillFx {
    private static final DustParticleOptions ROSE = dust(0xEF528A, 1.25f);
    private static final DustParticleOptions THORN = dust(0x861139, 1.55f);
    private static final DustParticleOptions SILK = dust(0xFFCCD9, .9f);

    private LustSkillFx() {}

    private static DustParticleOptions dust(int color, float size) {
        return new DustParticleOptions(Vec3.fromRGB24(color).toVector3f(), size);
    }

    private static void point(ServerPlayer p, Vec3 point, int i) {
        var color = i % 5 == 0 ? SILK : i % 2 == 0 ? ROSE : THORN;
        p.serverLevel().sendParticles(color, point.x, point.y, point.z, 2, .03, .045, .03, .005);
    }

    static void burst(ServerPlayer p, LivingEntity target) {
        p.serverLevel().sendParticles(ROSE, target.getX(), target.getY(.6), target.getZ(), 12,
                .25, .36, .25, .04);
    }

    static void thread(ServerPlayer p, Vec3 start, Vec3 end) {
        int count = Math.clamp((int)Math.ceil(start.distanceTo(end) * 3), 6, 36);
        for (int i = 0; i <= count; i++) {
            double t = (double)i / count;
            point(p, start.lerp(end, t).add(0, .28 * Math.sin(Math.PI * 2 * t), 0), i);
        }
    }

    static void arc(ServerPlayer p, boolean finale) {
        int count = finale ? 42 : 24;
        for (int i = 0; i <= count; i++) {
            double t = (double)i / count;
            float angle = p.getYRot() + (float)((t - .5) * (finale ? 360 : 120));
            Vec3 offset = Vec3.directionFromRotation(0, angle).scale(finale ? 3 + Math.sin(t * Math.PI * 10) : 6.5);
            point(p, p.position().add(offset).add(0, .5 + .85 * t, 0), i);
        }
    }

    /** Interleave eight petals so the field remains visible without a full perimeter packet every tick. */
    static void theater(ServerPlayer p, long remaining) {
        if (remaining % 4 != 0) return;
        int samples = remaining == 240 ? 64 : 8;
        for (int i = 0; i < samples; i++) {
            double a = Math.TAU * i / samples + remaining * .024;
            double y = .16 + .35 * (1 + Math.sin(8 * a));
            point(p, p.position().add(14 * Math.sin(a), y, 14 * Math.cos(a)), i);
        }
    }

    static void vow(ServerPlayer p) {
        for (int i = 0; i < 24; i++) {
            double a = Math.PI * i / 6;
            point(p, p.position().add(.78 * Math.sin(a), i * .09, .78 * Math.cos(a)), i);
        }
        p.serverLevel().sendParticles(ParticleTypes.HEART, p.getX(), p.getY(1), p.getZ(), 4, .28, .12, .28, .01);
    }
}
