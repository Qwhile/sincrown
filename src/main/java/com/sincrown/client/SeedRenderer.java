package com.sincrown.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sincrown.seed.SinSeedRupture;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import software.bernie.geckolib.util.Color;

/** Registered exclusively by the Dist.CLIENT entry point. */
final class SeedRenderer extends NativeRenderer<SinSeedRupture> {
    private static final Map<Entity, Long> SHAKING = new WeakHashMap<>();
    private static final DustParticleOptions VIOLET = dust(0x5A2C82, 1.6f);
    private static final DustParticleOptions SPARK = dust(0xC393FF, .8f);
    private static final DustParticleOptions BLOOD = dust(0x8D192C, 1.1f);

    SeedRenderer(EntityRendererProvider.Context context) { super(context); }

    @Override public Color getRenderColor(SinSeedRupture effect, float partial, int light) {
        return Color.ofOpaque(effect.prime() ? 0xDA9AFF : effect.color() | 0x909090);
    }

    @Override public void render(SinSeedRupture fx, float yaw, float partial, PoseStack pose, MultiBufferSource out, int light) {
        if (fx.age() < 0 || fx.age() >= fx.duration()) return;
        var host = fx.host();
        if (host == null) return;
        pose.pushPose();
        var delta = host.getPosition(partial).subtract(fx.getPosition(partial));
        pose.translate(delta.x, delta.y, delta.z);
        if (fx.prime()) {
            pose.pushPose();
            pose.translate(-.5, 0, -.5);
            float width = .12f + .3f * (fx.age() + partial) / fx.duration();
            BeaconRenderer.renderBeaconBeam(pose, out, BeaconRenderer.BEAM_LOCATION, partial, 1,
                    fx.level().getGameTime(), 0, 256, 0xFF5A2C82, width, width * 1.65f);
            pose.popPose();
        }
        float width = Math.max(.38f, host.getBbWidth() * 1.14f);
        pose.scale(width, host.getBbHeight() / 1.5f, width);
        super.render(fx, yaw, partial, pose, out, light);
        pose.popPose();
    }

    static void tremor(RenderLivingEvent.Pre<?, ?> event) {
        var host = event.getEntity();
        var until = SHAKING.get(host);
        if (until == null) return;
        long now = host.level().getGameTime();
        if (now >= until) { SHAKING.remove(host); return; }
        double phase = (now + event.getPartialTick()) * 2.75 + host.getId();
        double strength = Math.min(.095, host.getBbWidth() * .08);
        // EntityRenderDispatcher scopes the pose to this entity, including cancelled renders.
        event.getPoseStack().translate(Math.sin(phase) * strength, Math.cos(phase * .7) * strength * .4,
                Math.cos(phase) * strength);
    }

    private static DustParticleOptions dust(int rgb, float size) {
        return new DustParticleOptions(Vec3.fromRGB24(rgb).toVector3f(), size);
    }

    static void particles(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof SinSeedRupture fx) || !fx.level().isClientSide) return;
        var level = fx.level();
        int age = fx.age(), since = age - fx.duration();
        var host = fx.host();
        var center = host == null ? fx.position().add(0, .8, 0) : host.getBoundingBox().getCenter();
        if (fx.delay() > 0 && age <= 0) {
            var from = fx.origin();
            for (int i = 0; i < 8; i++) {
                double t = Math.clamp(1 + (age-i/8.0)/fx.delay(), 0, 1);
                var point = from.lerp(center, t);
                level.addParticle(i % 4 == 0 ? SPARK : VIOLET, point.x, point.y + .12*Math.sin(50*t), point.z, 0, 0, 0);
            }
        }
        if (age < 0) return;
        if (fx.radius() > 0 && since >= 2 && since <= 12) {
            double radius = fx.radius() * (since-2) / 10.0;
            int count = (int)(32 + 8*radius);
            for (int i = 0; i < count; i++) {
                double theta = 2*Math.PI*i/count;
                level.addParticle(i % 6 == 0 ? SPARK : VIOLET, fx.getX()+radius*Math.cos(theta),
                        fx.getY()+.35, fx.getZ()+radius*Math.sin(theta), 0, .08, 0);
            }
        }
        if (since > 0 || host == null) return;
        SHAKING.put(host, level.getGameTime()-since);
        var crack = dust(fx.color(), 1.05f);
        int count = (since >= -2 ? 14 : 3) * (fx.prime() ? 2 : 1);
        for (int i = 0; i < count; i++) {
            double a = level.random.nextDouble()*2*Math.PI;
            double r = host.getBbWidth()*.54, speed = since >= -6 ? .36 : -.06;
            level.addParticle(i % 3 == 0 ? BLOOD : fx.prime() && i % 2 == 0 ? VIOLET : crack,
                    center.x+r*Math.cos(a), host.getY(.18+.68*level.random.nextDouble()), center.z+r*Math.sin(a),
                    speed*Math.cos(a), level.random.nextDouble()*.16, speed*Math.sin(a));
        }
    }
}
