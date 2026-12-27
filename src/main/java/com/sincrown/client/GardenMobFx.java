package com.sincrown.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.sincrown.garden.GardenMob;
import com.sincrown.garden.PorcelainDancer;
import com.sincrown.garden.ThornSiren;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import static net.minecraft.client.renderer.RenderStateShard.*;

/** Depth-tested combat tells remain visible with minimal particles or a hidden HUD. */
final class GardenMobFx {
    private static final int RED = 0xFFEF174C, PINK = 0xFFEF528A, PALE = 0xFFFFCCD9;
    private static final RenderType THREAD = RenderType.create("sincrown_garden_thread", DefaultVertexFormat.POSITION_COLOR_NORMAL,
            VertexFormat.Mode.LINES, 8192, false, false, RenderType.CompositeState.builder()
                    .setShaderState(RENDERTYPE_LINES_SHADER).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setWriteMaskState(COLOR_WRITE).setCullState(NO_CULL)
                    .setLineState(new LineStateShard(OptionalDouble.of(4))).createCompositeState(false));

    private GardenMobFx() {}

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        var camera = event.getCamera().getPosition();
        var warnings = mc.level.getEntitiesOfClass(GardenMob.class, new AABB(camera, camera).inflate(48),
                m -> m.isAlive() && (m instanceof PorcelainDancer d && d.threadTarget() != 0 || m instanceof ThornSiren s && s.casting()));
        if (warnings.isEmpty()) return;
        var buffers = mc.renderBuffers().bufferSource();
        var lines = new Lines(buffers.getBuffer(THREAD), event.getPoseStack().last(), camera);
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (var mob : warnings) {
            double left = Math.max(0, mob.actionEnd() - mc.level.getGameTime() - partial);
            Vec3 chest = mob.getPosition(partial).add(0, mob.getBbHeight() * .68, 0);
            if (mob instanceof PorcelainDancer dancer) {
                var target = mc.level.getEntity(dancer.threadTarget());
                if (target != null) lines.silk(chest, target.getPosition(partial).add(0, target.getBbHeight() * .48, 0), left);
            } else if (mob instanceof ThornSiren siren) {
                double progress = Math.clamp(1 - left / ThornSiren.CAST, 0, 1);
                if (siren.ring()) {
                    Vec3 center = siren.center().add(0, .075, 0);
                    lines.ring(center, ThornSiren.RADIUS, RED, true);
                    lines.ring(center, ThornSiren.RADIUS * progress, PALE, false);
                } else {
                    lines.ring(chest, .75 - .55 * progress, PINK, false);
                    lines.ring(chest.add(0, .4 * (1 - progress), 0), .5, PALE, false);
                }
            }
        }
        buffers.endBatch(THREAD);
    }

    private record Lines(VertexConsumer out, PoseStack.Pose pose, Vec3 camera) {
        void silk(Vec3 start, Vec3 end, double left) {
            Vec3 last = start;
            for (int i = 1; i <= 32; i++) {
                double t = i / 32.;
                double offset = Math.sin(Math.PI * t) * (.035 * Math.sin(t * 17 - left) - .012 * left);
                Vec3 next = start.lerp(end, t).add(0, offset, 0);
                segment(last, next, RED);
                if ((i + (int)left * 2) % 11 < 3) segment(last.add(0, .065, 0), next.add(0, .065, 0), PALE);
                last = next;
            }
        }
        void ring(Vec3 center, double radius, int color, boolean thorns) {
            Vec3 last = center.add(radius, 0, 0);
            for (int i = 1; i <= 48; i++) {
                double a = Math.TAU * i / 48;
                Vec3 next = center.add(Math.cos(a) * radius, 0, Math.sin(a) * radius);
                segment(last, next, color);
                if (thorns && i % 4 == 0) {
                    Vec3 tip = center.lerp(next, .9).add(0, .4, 0);
                    segment(last, tip, PINK);
                    segment(tip, next, PALE);
                }
                last = next;
            }
        }
        void segment(Vec3 a, Vec3 b, int color) {
            Vec3 n = b.subtract(a).normalize();
            if (n.lengthSqr() == 0) return;
            vertex(a.subtract(camera), n, color);
            vertex(b.subtract(camera), n, color);
        }
        void vertex(Vec3 at, Vec3 n, int color) {
            out.addVertex(pose.pose(), (float)at.x, (float)at.y, (float)at.z).setColor(color)
                    .setNormal(pose, (float)n.x, (float)n.y, (float)n.z);
        }
    }
}
