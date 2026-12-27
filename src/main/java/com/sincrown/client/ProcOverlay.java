package com.sincrown.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.network.ProcPayload;
import com.sincrown.network.RadarPayload;
import com.sincrown.sin.SinType;
import java.util.ArrayDeque;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import static net.minecraft.client.renderer.RenderStateShard.*;

final class ProcOverlay {
    private record Line(String id, long start, int tint, Component text) {}
    private static final ArrayDeque<Line> feed = new ArrayDeque<>();
    private static List<RadarPayload.Hit> radar = List.of();
    private static long expires;
    private static final RenderType OUTLINE = RenderType.create("sincrown_radar", DefaultVertexFormat.POSITION_COLOR_NORMAL,
            VertexFormat.Mode.LINES, 4096, false, false, RenderType.CompositeState.builder()
                    .setShaderState(RENDERTYPE_LINES_SHADER).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setDepthTestState(NO_DEPTH_TEST).setWriteMaskState(COLOR_WRITE).setCullState(NO_CULL)
                    .setLineState(new LineStateShard(java.util.OptionalDouble.of(2))).createCompositeState(false));

    static void clear() { feed.clear(); radar = List.of(); }
    static void receive(ProcPayload packet) {
        if (!SinCrownConfig.PROC_FEED.get()) return;
        int tint = switch (packet.id()) {
            case "reap", "gold", "mine", "shell", "breach" -> 0xFFCA42;
            case "rage", "undying", "leech", "detonate", "verdict", "counter" -> 0xFF6454;
            case "trinity", "pair" -> 0xDC99FF;
            default -> 0x2AD69F;
        };
        var text = Component.translatable("proc.sincrown." + packet.id(), LiveHud.num(packet.value()), LiveHud.num(packet.extra()));
        if (packet.count() > 1) text.append("  · " + packet.count());
        feed.removeIf(line -> line.id.equals(packet.id()));
        if (feed.size() == 3) feed.removeFirst();
        feed.addLast(new Line(packet.id(), CombatFx.clock, tint, text));
    }

    static void receive(RadarPayload packet) {
        radar = packet.hits();
        expires = CombatFx.clock + 22;
    }

    private static boolean visible(Minecraft mc) {
        var player = SinCrownClient.player();
        return mc.player != null && mc.player.isAlive() && !mc.player.isSpectator() && !mc.options.hideGui
                && !radar.isEmpty() && expires > CombatFx.clock && player != null && player.data().hasSkill(SinType.GREED, "treasure_sense");
    }

    static void render(RenderLevelStageEvent event) {
        var mc = Minecraft.getInstance();
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || !visible(mc)) return;
        var camera = event.getCamera().getPosition();
        var buffers = mc.renderBuffers().bufferSource();
        var lines = buffers.getBuffer(OUTLINE);
        float alpha = .62f + .18f * (float)Math.sin((CombatFx.clock + event.getPartialTick().getGameTimeDeltaPartialTick(false)) * .22);
        for (var hit : radar) {
            int rgb = switch (hit.kind()) { case CHEST -> 0xFFB700; case RARE -> 0x5BFFF2; case ORE -> 0xFFE9A1; };
            var box = new AABB(hit.pos()).inflate(.012).move(-camera.x, -camera.y, -camera.z);
            LevelRenderer.renderLineBox(event.getPoseStack(), lines, box, (rgb >> 16)/255f,
                    ((rgb >> 8) & 255)/255f, (rgb & 255)/255f, hit.kind() == RadarPayload.Kind.ORE ? alpha * .66f : alpha);
        }
        // A dedicated batch keeps the depth override off chunk and entity buffers, including Sodium's.
        RenderSystem.disableDepthTest();
        try { buffers.endBatch(OUTLINE); }
        finally { RenderSystem.enableDepthTest(); }
    }

    // A compact viewport cannot fit a readable feed beside the vanilla hotbar.
    static int bottomInset(int width) {
        if (HudStyle.packed()) return width < 216 + 288 * HudStyle.scale() ? 55 : 0;
        return width < 208 + 392 * HudStyle.scale() ? 43 : 0;
    }

    static int reservedHeight(int width) {
        if (HudStyle.packed()) {
            int rows = feed.size() + (visible(Minecraft.getInstance()) && radar.getFirst().kind() != RadarPayload.Kind.ORE ? 1 : 0);
            if (rows == 0) return bottomInset(width) + 4;
            return bottomInset(width) + 5 + (int)Math.ceil((4 + rows * 15) * HudStyle.scale());
        }
        return bottomInset(width) + 8 + (int)Math.ceil(65 * HudStyle.scale());
    }

    static void draw(GuiGraphics g, Minecraft mc, float partial) {
        int bottom = g.guiHeight() - bottomInset(g.guiWidth());
        g.pose().pushPose();
        try {
            float scale = HudStyle.scale();
            g.pose().translate(g.guiWidth(), bottom, 0);
            g.pose().scale(scale, scale, 1);
            g.pose().translate(-g.guiWidth(), -bottom, 0);
            drawRows(g, mc, partial, bottom - 19);
        } finally {
            g.pose().popPose();
        }
    }

    private static void drawRows(GuiGraphics g, Minecraft mc, float partial, int y) {
        if (visible(mc) && radar.getFirst().kind() != RadarPayload.Kind.ORE) {
            var first = radar.getFirst();
            var offset = first.pos().getCenter().subtract(mc.player.position());
            int direction = Math.floorMod((int)Math.round(Math.atan2(offset.x, -offset.z) * 4 / Math.PI), 8);
            if (offset.horizontalDistanceSqr() < 1) direction = offset.y > 0 ? 8 : 9;
            var message = Component.translatable(first.kind() == RadarPayload.Kind.CHEST ? "radar.sincrown.chest" : "radar.sincrown.rare",
                    Component.translatable("radar.sincrown.dir" + direction), Math.round(offset.length()));
            row(g, mc, y, message, 0xFFCA42, 1);
            y -= 15;
        }
        feed.removeIf(line -> CombatFx.clock - line.start >= 66);
        if (!SinCrownConfig.PROC_FEED.get()) return;
        for (var line : feed.reversed()) {
            float fade = Math.clamp((66 - (CombatFx.clock - line.start) - partial) / 10f, 0, 1);
            row(g, mc, y, line.text, line.tint, fade * fade * (3 - 2 * fade));
            y -= 15;
        }
    }

    private static void row(GuiGraphics g, Minecraft mc, int y, Component text, int rgb, float alpha) {
        if (alpha < .025f) return;
        int limit = 196;
        if (HudStyle.packed()) {
            int bottom = g.guiHeight() - bottomInset(g.guiWidth());
            if (bottom - (bottom-y)*HudStyle.scale() < HudStyle.mapBottom(g.guiHeight())) return;
            limit = Math.min(144, (int)((g.guiWidth()/2f - 88) / HudStyle.scale()) - 6);
        }
        int width = Math.min(Math.min((int)(g.guiWidth() / (2 * HudStyle.scale())) - 6, limit), mc.font.width(text) + 32), x = g.guiWidth() - width - 5;
        HudStyle.tint(g, 1, 1, 1, alpha * .88f);
        GothicGui.draw(g, "hud_title", x, y, width, 15);
        HudStyle.resetTint(g);
        g.fill(x+5, y+2, x+7, y+13, (int)(255 * alpha) << 24 | rgb);
        GothicGui.centered(g, mc.font, text, x + width/2 + 2, y+3, width-27, (int)(255 * alpha) << 24 | rgb);
    }
}
