package com.sincrown.client;

import com.sincrown.config.SinCrownConfig;
import com.sincrown.slumber.SlumberRealm;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.client.ParticleStatus;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Reuse the vanilla glow sprite sheet without a server particle registry or packets. */
final class SlumberStars {
    private static final int[] COLORS = {0xD6E4F0, 0x6EC6FF, 0x9B7EDE};

    static void emit(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null || level.dimension() != SlumberRealm.LEVEL || mc.player == null || mc.isPaused()
                || !SinCrownConfig.SLUMBER_STARS.get()) return;
        var setting = mc.options.particles().get();
        if (setting == ParticleStatus.MINIMAL || setting == ParticleStatus.DECREASED && mc.player.tickCount % 3 != 0) return;
        var r = level.random;
        var offset = new Vec3(r.nextDouble() * 54 - 27, r.nextDouble() * 22 - 17, r.nextDouble() * 54 - 27);
        if (offset.lengthSqr() > 28 * 28) return;
        var pos = mc.player.position().add(offset);
        var spark = mc.particleEngine.createParticle(ParticleTypes.GLOW, pos.x, pos.y, pos.z, 0, 0, 0);
        if (spark == null) return;
        var tint = Vec3.fromRGB24(COLORS[r.nextInt(COLORS.length)]);
        spark.setColor((float)tint.x, (float)tint.y, (float)tint.z);
        spark.scale(.55f + .45f * r.nextFloat());
        spark.setLifetime(100 + r.nextInt(61));
        spark.setParticleSpeed((r.nextDouble() - .5) * .024, .085 + r.nextDouble() * .07, (r.nextDouble() - .5) * .024);
    }
    private SlumberStars() {}
}
