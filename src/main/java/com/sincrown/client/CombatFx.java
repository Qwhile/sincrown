package com.sincrown.client;

import com.sincrown.config.SinCrownConfig;
import com.sincrown.network.SkillFeedbackS2CPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import java.util.ArrayList;
import java.util.List;

final class CombatFx {
    static long clock;
    private record Flash(SkillFeedbackS2CPayload msg, long start, int lifetime, Component label, int lane) {}
    private static final List<Flash> active = new ArrayList<>();
    private static final int NUMBER_TICKS = 19, MAX_NUMBERS = 48;
    private record Hit(int target, Vec3 point, String text, int tint, long start, int lane) {}
    private static final List<Hit> numbers = new ArrayList<>();
    private static int tint, duration;
    private static long pulse;
    private static boolean eclipse;

    static void clear() {
        active.clear();
        numbers.clear();
        duration = 0;
    }

    static void receive(SkillFeedbackS2CPayload msg) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        String id = msg.effect();
        if (id.equals("damage_hit") || id.equals("pierce")) {
            if (msg.caster() == mc.player.getId() && SinCrownConfig.FLOATING_FEEDBACK.get()
                    && SinCrownConfig.DAMAGE_NUMBERS.get() && msg.value() > 0 && Float.isFinite(msg.value()))
                addNumber(msg);
            return; // Never turn damage into a cast flash, particles or a second label.
        }
        boolean route = id.equals("navigate");
        boolean floating = (msg.caster() != msg.target() || id.equals("heal")) && !route && !id.equals("beam");
        boolean cast = !route && !id.equals("beam") && (!floating || id.equals("trinity") || id.equals("pair") || id.equals("shatter"));
        if (msg.caster() == mc.player.getId() && (cast || id.equals("steal"))) {
            if (cast && (!eclipse || clock - pulse >= duration)) {
                eclipse = id.equals("trinity");
                tint = msg.tint();
                pulse = clock;
                duration = eclipse ? 24 : id.equals("pair") ? 20 : 16;
            }
            LiveHud.cast(id);
        }
        if (!route && !SinCrownConfig.FLOATING_FEEDBACK.get()) return;
        if (active.size() >= 48) active.removeFirst();
        int lane = 0;
        Component line = null;
        if (floating) {
            for (var fx : active) if (fx.msg.target() == msg.target() && fx.label != null) lane++;
            // Damage is already displayed by the authoritative hit. Keep the effect name only.
            boolean showValue = id.equals("heal") || id.equals("steal") || id.equals("strip");
            String amount = showValue && msg.value() > 0 ? " " + (id.equals("steal") ? "+" : id.equals("strip") ? "-" : "")
                    + LiveHud.num(msg.value()) : "";
            line = LiveHud.effect(id).copy().append(amount);
        }
        active.add(new Flash(msg, clock, route ? 80 : floating ? 22 : 14, line, lane % 4));
    }

    private static void addNumber(SkillFeedbackS2CPayload msg) {
        int lane = 0;
        for (int i = numbers.size() - 1; i >= 0; i--) {
            var last = numbers.get(i);
            if (last.target != msg.target()) continue;
            // Alternate sides. Make room above the new hit, not in its upward flight path.
            lane = 1 - last.lane % 2;
            for (int j = i - 1; j >= 0; j--) {
                var older = numbers.get(j);
                if (older.target != msg.target() || older.lane % 2 != lane) continue;
                if (older.lane >= 4) numbers.remove(j);
                else numbers.set(j, new Hit(older.target, older.point, older.text, older.tint, older.start, older.lane + 2));
            }
            break;
        }
        if (numbers.size() == MAX_NUMBERS) numbers.removeFirst();
        String text = msg.value() < .01f ? "<0.01" : LiveHud.num(msg.value());
        numbers.add(new Hit(msg.target(), msg.end(), text, msg.tint(), clock, lane));
    }

    static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        clock++;
        numbers.removeIf(hit -> clock - hit.start >= NUMBER_TICKS);
        active.removeIf(fx -> clock - fx.start >= fx.lifetime);
        for (var fx : active) {
            int age = (int)(clock - fx.start);
            var msg = fx.msg;
            var dust = new DustParticleOptions(Vec3.fromRGB24(msg.tint()).toVector3f(), 1.12f);
            if (msg.effect().equals("navigate")) {
                if (age % 2 != 0) continue;
                var v = msg.end().subtract(msg.origin()).multiply(1, 0, 1);
                double span = Math.min(30, v.length());
                for (int i = 0; i < 24; i++) {
                    double t = (i + age%8/8.0) / 24;
                    dot(mc.level, dust, msg.origin().add(v.normalize().scale(span*t)).add(0, .45+7*t, 0));
                }
                continue;
            }
            if (age > 12 || !SinCrownConfig.FLOATING_FEEDBACK.get()) continue;
            if (msg.effect().equals("beam")) {
                var a = msg.origin().add(0, 1.25, 0);
                for (int i = 0; i <= 14; i++) {
                    double t = i/14.0;
                    dot(mc.level, dust, a.lerp(msg.end(), t).add(0, .42*Math.sin(t*Math.TAU), 0));
                }
            } else if (fx.label == null || msg.effect().equals("pair") || msg.effect().equals("trinity")) {
                ring(mc.level, msg, dust, age/12.0);
            }
        }
    }

    private static void ring(ClientLevel level, SkillFeedbackS2CPayload msg, DustParticleOptions dust, double t) {
        String id = msg.effect();
        boolean arc = id.equals("blood_cleave"), pull = id.equals("hoard_vortex");
        double radius = switch (id) {
            case "blood_cleave" -> 1 + 3*t;
            case "landing", "golden_sovereignty" -> 4.5*t;
            case "hoard_vortex" -> 6*(1-t);
            default -> .5+1.5*t;
        };
        for (int i = 0; i < 22; i++) {
            double a = arc ? Math.toRadians(msg.yaw()) + (i/21.0-.5)*2.3 : Math.TAU*(i/22.0+t*.42);
            double y = arc ? 1.25-.6*t+.28*Math.cos(a) : pull ? .15+1.8*t : .15+.3*t;
            dot(level, dust, msg.origin().add(-Math.sin(a)*radius, y, Math.cos(a)*radius));
        }
    }

    private static void dot(ClientLevel level, DustParticleOptions dust, Vec3 point) {
        level.addParticle(dust, point.x, point.y, point.z, 0, .004, 0);
    }
    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || (active.isEmpty() && numbers.isEmpty())
                || !SinCrownConfig.FLOATING_FEEDBACK.get()) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.options.hideGui) return;
        var camera = event.getCamera();
        var pose = event.getPoseStack();
        var buffers = mc.renderBuffers().bufferSource();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        if (SinCrownConfig.DAMAGE_NUMBERS.get()) for (var hit : numbers) {
            var delta = hit.point.subtract(camera.getPosition());
            double t = (clock - hit.start + partial) / NUMBER_TICKS;
            int alpha = (int)(255 * Math.clamp((1 - t) * 3, 0, 1));
            if (alpha < 5) continue;
            // Camera-space lanes keep simultaneous hits apart, even when the target disappears.
            double rise = t * (2 - t);
            double side = (hit.lane % 2 == 0 ? 1 : -1) * (11 + 8 * rise);
            float size = (float)Math.clamp(delta.length() * .006, .029, .105);
            float pop = 1 + .32f * (float)Math.sin(Math.PI * Math.min(1, t * 4));
            pose.pushPose();
            pose.translate(delta.x, delta.y, delta.z);
            pose.mulPose(camera.rotation());
            pose.translate(side * size, (6 + 22 * rise + 12 * (hit.lane / 2)) * size, 0);
            pose.scale(size * pop, -size * pop, size * pop);
            mc.font.drawInBatch(hit.text, -mc.font.width(hit.text) / 2f, -4, alpha << 24 | hit.tint,
                    true, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
            pose.popPose();
        }
        for (var fx : active) {
            if (fx.label == null) continue;
            var entity = mc.level.getEntity(fx.msg.target());
            var point = entity == null ? fx.msg.end().add(0, 1, 0) : entity.position().add(0, entity.getBbHeight(), 0);
            double t = (clock - fx.start + partial)/fx.lifetime;
            var offset = point.subtract(camera.getPosition());
            pose.pushPose();
            pose.translate(offset.x, offset.y + .34 + t + .34*fx.lane, offset.z);
            pose.mulPose(camera.rotation());
            float size = (float)Math.clamp(offset.length()*.004, .032, .075);
            pose.scale(size, -size, size);
            int alpha = (int)(255*Math.clamp((1-t)*4, 0, 1));
            if (alpha > 4) mc.font.drawInBatch(fx.label, -mc.font.width(fx.label)/2f, 0,
                    alpha << 24 | fx.msg.tint(), true, pose.last().pose(), buffers, Font.DisplayMode.SEE_THROUGH,
                    (alpha/2) << 24, LightTexture.FULL_BRIGHT);
            pose.popPose();
        }
    }

    static void vignette(GuiGraphics g, float partial) {
        double strength = SinCrownConfig.VIGNETTE_INTENSITY.get();
        if (duration == 0 || strength == 0 || clock - pulse >= duration) return;
        int w = g.guiWidth(), h = g.guiHeight(), depth = Math.max(8, h/10);
        double wave = Math.sin(Math.PI * (clock - pulse + partial)/duration);
        for (int i = 0; i < depth; i++) {
            double fade = 1 - i/(double)depth;
            int alpha = (int)(135 * strength * wave * wave * fade * fade) << 24;
            int top = alpha | tint, side = alpha | (eclipse ? 0xFFD553 : tint);
            g.fill(i, i, w-i, i+1, top);
            g.fill(i, h-i-1, w-i, h-i, top);
            g.fill(i, i+1, i+1, h-i-1, side);
            g.fill(w-i-1, i+1, w-i, h-i-1, side);
        }
    }
}
