package com.sincrown.client;

import static com.sincrown.client.LustHud.*;
import static net.minecraft.client.renderer.RenderStateShard.*;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.network.LustLinksPayload.Mark;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FastColor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** Camera-relative, depth-tested geometry. Pale violet miniatures belong to other casters. */
final class LustFx {
    private static final int FOREIGN = 0xC598E4, TRAVEL = 6, LIFE = 24;
    private static final RenderType SILK = RenderType.create("sincrown_silk", DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS, 32768, false, false, RenderType.CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setWriteMaskState(COLOR_WRITE).setCullState(NO_CULL).createCompositeState(false));
    private static final RenderType ROSE_ICON = RenderType.text(GothicGui.art("lust_mark"));
    private static final RenderType WING = RenderType.text(GothicGui.art("lust_wing"));
    private static final RenderType PETAL = RenderType.text(GothicGui.art("lust_petal"));
    private record Pulse(int caster, int id, long start, Vec3 chest, Component label, int lane) {}
    private static final List<Pulse> pulses = new ArrayList<>();

    private LustFx() {}

    static void clear() { pulses.clear(); }
    static void forget(int caster) { pulses.removeIf(p -> p.caster == caster); }
    static void tick() { pulses.removeIf(p -> CombatFx.clock - p.start >= LIFE); }

    static void pulse(int caster, Mark mark, boolean mine) {
        var target = Minecraft.getInstance().level.getEntity(mark.id());
        if (target == null || !SinCrownConfig.FLOATING_FEEDBACK.get()) return;
        int lane = 0;
        for (var p : pulses) if (p.id == mark.id()) lane++;
        if (pulses.size() >= 64) pulses.removeFirst();
        var label = mine ? Component.translatable("hud.sincrown.lust_transfer", LiveHud.num(mark.amount())) : null;
        pulses.add(new Pulse(caster, mark.id(), CombatFx.clock, chest(target, 1), label, lane % 4));
    }

    private static Vec3 chest(Entity e, float partial) {
        return e.getPosition(partial).add(0, e.getBbHeight() * .64, 0);
    }

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || casters.isEmpty() && pulses.isEmpty()) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.options.hideGui) return;
        var camera = event.getCamera();
        var pose = event.getPoseStack();
        var buffers = mc.renderBuffers().bufferSource();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double time = CombatFx.clock + partial;
        boolean threads = SinCrownConfig.LUST_THREADS.get(), feedback = SinCrownConfig.FLOATING_FEEDBACK.get();
        for (var links : casters.values()) {
            var caster = mc.level.getEntity(links.data().casterId());
            if (caster == null || !caster.isAlive()) continue;
            boolean mine = caster == mc.player;
            Vec3 start = chest(caster, partial).subtract(camera.getPosition());
            for (Mark mark : links.marks().values()) {
                var e = mc.level.getEntity(mark.id());
                if (e == null || !e.isAlive()) continue;
                Vec3 end = chest(e, partial).subtract(camera.getPosition());
                int color = mine ? tint(links, mark, time) : FOREIGN;
                if (threads) {
                    double peak = -1;
                    if (feedback) for (var p : pulses) {
                        if (p.id == mark.id() && p.caster == caster.getId() && time - p.start < TRAVEL)
                            peak = (time - p.start) / TRAVEL;
                    }
                    boolean taut = caster.distanceTo(e) >= .85 * links.data().range();
                    strand(buffers.getBuffer(SILK), pose.last().pose(), start, end, time, color, mine, taut, peak);
                }
                pose.pushPose();
                pose.translate(end.x, end.y + .36 * e.getBbHeight() + .45, end.z);
                pose.mulPose(camera.rotation());
                if (!mine) pose.translate(.36 + .13 * Math.floorMod(caster.getId(), 3), 0, 0);
                float scale = (float)Math.clamp(end.length() * .025, .43, .79) * (mine ? 1 : .64f);
                pose.scale(scale, scale, scale);
                float left = Math.clamp((mark.expires() - mc.level.getGameTime() - partial) / Math.max(1, mark.duration()), 0, 1);
                emblem(pose, buffers, links.focus(mark), mine, color, left, links.pain(mark), time);
                pose.popPose();
            }
        }
        if (feedback) for (Pulse pulse : pulses) {
            double age = time - pulse.start - TRAVEL;
            if (age < 0) continue;
            var target = mc.level.getEntity(pulse.id);
            var point = target == null ? pulse.chest : chest(target, partial);
            var v = point.subtract(camera.getPosition());
            pose.pushPose();
            pose.translate(v.x, v.y, v.z);
            pose.mulPose(camera.rotation());
            burst(buffers, pose, pulse, age / (LIFE - TRAVEL), v.length());
            pose.popPose();
        }
    }

    /** Quadratic Bézier with its control point below the midpoint. The camera is at the origin. */
    private static void strand(VertexConsumer out, Matrix4f matrix, Vec3 start, Vec3 end, double time,
                               int color, boolean mine, boolean taut, double peak) {
        double span = start.distanceTo(end), sag = taut ? .04 : Math.min(1.35, .12 * span);
        if (taut) color = FastColor.ARGB32.lerp(.75f, color, 0xFFFFFA);
        int steps = Math.clamp((int)(span * 2), 16, 48);
        Vec3 a = start;
        for (int i = 1; i <= steps; i++) {
            double t = (double)i / steps;
            double shake = taut ? .045 * Math.sin(time * 2.4 + 24*t) : 0;
            Vec3 b = start.lerp(end, t).add(0, 4*t*(1-t)*(shake - sag), 0);
            Vec3 normal = a.cross(b).normalize();
            double pulse = Math.max(0, 1 - Math.abs(t - peak)*7);
            double width = Math.clamp(a.length() * .0017, .009, .032) * (mine ? 1 : .65) * (1 + 2 * pulse);
            int rgb = FastColor.ARGB32.lerp((float)pulse, color, 0xFFFFFF);
            ribbon(out, matrix, a, b, normal.scale(width * 3.2), (mine ? 0x35000000 : 0x19000000) | rgb);
            ribbon(out, matrix, a, b, normal.scale(width), (pulse > 0 ? 0xFF000000 : mine ? 0xC8000000 : 0x85000000) | rgb);
            a = b;
        }
    }

    private static void ribbon(VertexConsumer out, Matrix4f matrix, Vec3 a, Vec3 b, Vec3 side, int color) {
        point(out, matrix, a, side, color);
        point(out, matrix, b, side, color);
        side = side.reverse();
        point(out, matrix, b, side, color);
        point(out, matrix, a, side, color);
    }

    private static void point(VertexConsumer out, Matrix4f m, Vec3 p, Vec3 d, int color) {
        out.addVertex(m, (float)(p.x+d.x), (float)(p.y+d.y), (float)(p.z+d.z)).setColor(color);
    }

    private static void emblem(PoseStack pose, MultiBufferSource buffers, boolean focus, boolean mine,
                               int color, float left, float pain, double time) {
        var m = pose.last().pose();
        var out = buffers.getBuffer(SILK);
        arc(out, m, .50f, 1, 0x78280C25);
        arc(out, m, .50f, left, (mine ? 0xFF000000 : 0xAA000000) | color);
        if (pain > 0) arc(out, m, .60f, pain, mine ? 0xFFFF407B : 0xB0C598E4);
        int tint = mine ? 0xFFFFFFFF : 0x9EC7A0FF;
        if (focus) {
            var wings = buffers.getBuffer(WING);
            sprite(wings, m, -1.15f, -.12f, 1, .5f, tint, false);
            sprite(wings, m, .15f, -.12f, 1, .5f, tint, true);
        }
        pose.mulPose(Axis.ZP.rotation((float)(time * .019 % Math.TAU)));
        sprite(buffers.getBuffer(ROSE_ICON), m, -.45f, -.45f, .9f, .9f, tint, false);
    }

    private static void arc(VertexConsumer out, Matrix4f m, float r, float fraction, int color) {
        for (int i = 0; i < 40 * fraction; i++) {
            double a = Math.TAU * i / 40, b = Math.TAU * Math.min(fraction, (i+1)/40.0);
            float x = (float)Math.sin(a), y = (float)Math.cos(a), u = (float)Math.sin(b), v = (float)Math.cos(b);
            out.addVertex(m, x*r, y*r, 0).setColor(color);
            out.addVertex(m, u*r, v*r, 0).setColor(color);
            out.addVertex(m, u*(r+.049f), v*(r+.049f), 0).setColor(color);
            out.addVertex(m, x*(r+.049f), y*(r+.049f), 0).setColor(color);
        }
    }

    private static void burst(MultiBufferSource buffers, PoseStack pose, Pulse p, double t, double distance) {
        int alpha = (int)(255 * Math.clamp((1-t)*3, 0, 1)) << 24;
        if (alpha == 0) return;
        var petals = buffers.getBuffer(PETAL);
        for (int i = 0; i < 9; i++) {
            pose.pushPose();
            pose.mulPose(Axis.ZP.rotation((float)(i*Math.TAU/9 + t)));
            pose.translate(0, (.6 + .1*(i%3)) * Math.sqrt(t), 0);
            pose.mulPose(Axis.ZP.rotation((float)(t*5 + i)));
            sprite(petals, pose.last().pose(), -.08f, -.08f, .16f, .16f, alpha | 0xFFFFFF, false);
            pose.popPose();
        }
        if (p.label == null) return;
        var font = Minecraft.getInstance().font;
        pose.translate(0, .3 + t + .33*p.lane, 0);
        float size = (float)Math.clamp(distance * .004, .03, .075);
        pose.scale(size, -size, size);
        font.drawInBatch(p.label, -font.width(p.label)/2f, 0, alpha | FOCUS, true, pose.last().pose(), buffers,
                Font.DisplayMode.SEE_THROUGH, (alpha >>> 1) & 0xFF000000, LightTexture.FULL_BRIGHT);
    }

    private static void sprite(VertexConsumer out, Matrix4f m, float x, float y, float w, float h, int tint, boolean flip) {
        int u = flip ? 1 : 0;
        out.addVertex(m, x, y+h, 0).setColor(tint).setUv(u, 0).setLight(LightTexture.FULL_BRIGHT);
        out.addVertex(m, x, y, 0).setColor(tint).setUv(u, 1).setLight(LightTexture.FULL_BRIGHT);
        out.addVertex(m, x+w, y, 0).setColor(tint).setUv(1-u, 1).setLight(LightTexture.FULL_BRIGHT);
        out.addVertex(m, x+w, y+h, 0).setColor(tint).setUv(1-u, 0).setLight(LightTexture.FULL_BRIGHT);
    }
}
