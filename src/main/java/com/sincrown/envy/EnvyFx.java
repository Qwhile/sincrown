package com.sincrown.envy;

import com.sincrown.registry.EnvyItems;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

final class EnvyFx {
    static final DustParticleOptions JADE = dust(0x2AD69F, 1.1f);
    static final DustParticleOptions ABYSS = dust(0x0F5C42, 1.65f);
    static final DustParticleOptions RAGE = dust(0x5A2C82, 1.8f);
    static final DustParticleOptions FLASH = dust(0xB8FFF0, .85f);
    private static DustParticleOptions dust(int color, float size) {
        return new DustParticleOptions(Vec3.fromRGB24(color).toVector3f(), size);
    }

    static void ring(Entity target, double radius, double height, DustParticleOptions color, int count) {
        var level = (ServerLevel) target.level();
        for (int i=0; i<count; i++) {
            double a = i * Math.PI * 2 / count + level.getGameTime() * .14;
            level.sendParticles(i % 4 == 0 ? FLASH : color, target.getX()+Math.cos(a)*radius,
                    target.getY()+height+.09*Math.sin(a*3), target.getZ()+Math.sin(a)*radius, 2, .025,.04,.025,0);
        }
    }

    static void arc(Entity from, Entity to) {
        var level = (ServerLevel) from.level();
        for (int i=0; i<=10; i++) {
            Vec3 at = from.getBoundingBox().getCenter().lerp(to.getBoundingBox().getCenter(), i/10.0);
            level.sendParticles(i%2 == 0 ? JADE : FLASH, at.x, at.y+.45*Math.sin(i*.314), at.z, 2, .04,.06,.04,.01);
        }
    }

    static void shatter(Entity target) {
        var level = (ServerLevel) target.level();
        level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, EnvyItems.SHARD.get().getDefaultInstance()),
                target.getX(), target.getY(.6), target.getZ(), 28, .32,.3,.32,.18);
        ring(target, 1.1, .4, JADE, 16);
    }
}
