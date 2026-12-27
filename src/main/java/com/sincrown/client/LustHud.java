package com.sincrown.client;

import static com.sincrown.client.GothicGui.*;

import com.mojang.math.Axis;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.data.SinData;
import com.sincrown.network.LustHudPayload;
import com.sincrown.network.LustLinksPayload;
import com.sincrown.network.LustLinksPayload.Mark;
import com.sincrown.registry.LustItems;
import com.sincrown.sin.SinType;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FastColor;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** No local acquisition or damage prediction: even the reticle follows the caster-only snapshot. */
public final class LustHud {
    static final int ROSE = 0xEF528A, FOCUS = 0xFFCCD9, PAIN = 0xB82973;
    static final Map<Integer, Links> casters = new HashMap<>();
    private static ClientLevel level;
    private static LustHudPayload hud;
    private static long bloom = -100;

    private LustHud() {}

    // Index once per packet; renderLevel checks membership for every visible entity.
    record Links(LustLinksPayload data, Map<Integer, Mark> marks) {
        boolean focus(Mark m) { return marks.size() == 1 || data.focusId() == m.id(); }
        float pain(Mark m) { return data.cap() > 0 ? Math.clamp(m.pain() / data.cap(), 0, 1) : 0; }
    }

    private static Links own() {
        var mc = Minecraft.getInstance();
        return mc.player == null || level != mc.level ? null : casters.get(mc.player.getId());
    }

    static void clearOwn() {
        hud = null;
        bloom = -100;
        var player = Minecraft.getInstance().player;
        if (player != null) {
            casters.remove(player.getId());
            LustFx.forget(player.getId());
        }
    }

    static void clear() {
        clearOwn();
        level = null;
        casters.clear();
        LustFx.clear();
    }

    private static boolean inWorld() {
        var mc = Minecraft.getInstance();
        if (level != mc.level) {
            clear();
            level = mc.level;
        }
        return level != null && mc.player != null;
    }

    static void update(LustHudPayload next) {
        if (!inWorld()) return;
        if (next.limit() == 0) clearOwn();
        else hud = next;
    }

    static void update(LustLinksPayload next) {
        if (!inWorld()) return;
        int id = next.casterId();
        var previous = casters.remove(id);
        if (next.marks().isEmpty()) return;
        boolean mine = Minecraft.getInstance().player.getId() == id;
        var marks = new HashMap<Integer, Mark>();
        for (Mark m : next.marks()) {
            marks.put(m.id(), m);
            var old = previous == null ? null : previous.marks.get(m.id());
            if (mine && (old == null || m.expires() > old.expires() && hud != null && hud.theaterEnd() == 0))
                bloom = CombatFx.clock;
            // A late tracking client must not replay the last hit from a historical snapshot.
            if ((old != null ? m.pulseSerial() != old.pulseSerial() : mine && m.pulseSerial() > 0) && m.amount() > 0) {
                LustFx.pulse(id, m, mine);
            }
        }
        casters.put(id, new Links(next, marks));
    }

    static void tick(ClientTickEvent.Post event) {
        if (!inWorld() || Minecraft.getInstance().isPaused()) return;
        long now = level.getGameTime();
        casters.values().removeIf(links -> {
            var caster = level.getEntity(links.data.casterId());
            if (caster == null || !caster.isAlive()) return true;
            links.marks.values().removeIf(mark -> mark.expires() <= now);
            return links.marks.isEmpty();
        });
        if (!Minecraft.getInstance().player.isAlive()) clearOwn();
        LustFx.tick();
    }

    static int tint(Links links, Mark mark, double time) {
        boolean hot = links.pain(mark) >= .7f;
        if (!hot && !links.focus(mark)) return ROSE;
        float pulse = SinCrownConfig.HUD_PULSE_ANIMATIONS.get()
                ? (float)(.5 + .5 * Math.cos(time * (hot ? 1.2 : .18))) : 0;
        return FastColor.ARGB32.lerp(pulse, hot ? PAIN : FOCUS, hot ? ROSE : 0xFF87AA);
    }

    public static int outline(Entity entity) {
        if (casters.isEmpty()) return 0;
        var links = own();
        if (links == null) return 0;
        var mark = links.marks.get(entity.getId());
        if (mark == null || !entity.isAlive() || entity.level() != level || !SinCrownConfig.LUST_GLOW.get()) return 0;
        return tint(links, mark, CombatFx.clock);
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("hud.sincrown.lust_" + key, args);
    }

    static boolean canClose(long now) { return hud != null && hud.theaterEnd() > now; }

    private static Component summary(long now) {
        var links = own();
        return text("marks", links == null ? 0 : links.marks.size(), hud.theaterEnd() > now ? "∞" : hud.limit(),
                Math.round(100 * hud.transfer()));
    }

    public static Component live(String id) {
        if (hud == null || level == null) return null;
        var links = own();
        return Component.translatable("detail.sincrown.now").append(Component.translatable("detail.sincrown.live." + id,
                links == null ? 0 : links.marks.size(), hud.theaterEnd() > level.getGameTime() ? "∞" : hud.limit(),
                Math.round(100 * hud.transfer()), LiveHud.num(hud.shield())));
    }

    static int extraHeight(SinData data) {
        if (data.main().orElse(null) == SinType.LUST) return 0;
        boolean whip = Minecraft.getInstance().player.getMainHandItem().is(LustItems.WHIP.get());
        return (hud != null && (data.carries(SinType.LUST) || own() != null || hud.shield() > 0) ? 31 : 0)
                + (whip ? 11 : 0);
    }

    static void meter(GuiGraphics g, Minecraft mc, SinData data, long now) {
        boolean main = data.main().orElse(null) == SinType.LUST;
        var hand = mc.player.getMainHandItem();
        boolean whip = hand.is(LustItems.WHIP.get());
        if (main) {
            draw(g, "lust_title", 11, 3, 110, 16);
            var path = data.paths().get(SinType.LUST);
            SinHud.bar(g, 6, 15, path, false);
            centered(g, mc.font, Component.translatable("hud.sincrown.karma", path.karma(), data.rank(SinType.LUST)),
                    66, 7, 94, FOCUS);
        }
        boolean show = hud != null && (main || data.carries(SinType.LUST) || own() != null || hud.shield() > 0);
        if (!show && !whip) return;
        int x = main || data.main().isEmpty() ? 8 : 134, y = main ? 68 : 42;
        if (!main && HudStyle.packed()) {
            x = 8;
            y = data.main().isEmpty() ? 4 : 164 + SlothHud.extraHeight(data);
        } else if (!main) y += SlothHud.extraHeight(data);
        if (show) {
            draw(g, "lust_plate", x, y, 116, 30);
            centered(g, mc.font, summary(now), x + 58, y + 5, 96, FOCUS);
            var line = text("shield", LiveHud.num(hud.shield())).copy();
            if (hud.theaterEnd() > now) line.append(" · ").append(text("theater", (hud.theaterEnd() - now + 19) / 20));
            centered(g, mc.font, line, x + 58, y + 16, 96, hud.theaterEnd() > now ? GOLD : FOCUS);
            y += 31;
        }
        if (whip) {
            int energy = LustItems.energy(hand);
            centered(g, mc.font, text("energy", energy, 100), x + 58, y, 104, energy < 20 ? ROSE : FOCUS);
        }
    }

    static void reticle(GuiGraphics g, Minecraft mc, long now, float partial) {
        if (hud == null) return;
        int cx = g.guiWidth()/2, cy = g.guiHeight()/2;
        HudStyle.pushScaleAround(g, cx, cy);
        try {
            var links = own();
            if (links != null) {
                int id = hud.gazeId() > 0 && hud.theaterEnd() <= now ? hud.gazeId()
                        : mc.crosshairPickEntity == null ? -1 : mc.crosshairPickEntity.getId();
                var m = links.marks.get(id);
                if (m != null && m.expires() > now) {
                    var pain = text("pain", LiveHud.num(m.pain()), LiveHud.num(links.data.cap())).copy();
                    pain.append(" · " + (m.expires() - now + 19) / 20 + "s");
                    centered(g, mc.font, pain, cx, cy - 26, 112, FOCUS);
                }
            }
            float age = CombatFx.clock - bloom + partial;
            boolean opening = age < 9 && SinCrownConfig.HUD_PULSE_ANIMATIONS.get();
            if (!opening && (hud.theaterEnd() > now || hud.gazeId() <= 0 || hud.gazeTicks() <= 0 || hud.gazeRequired() <= 0)) return;
            float t = opening ? age / 9 : Math.clamp((float)hud.gazeTicks() / hud.gazeRequired(), 0, 1);
            float radius = opening ? 4 + 18 * t : 15 - 11 * t;
            HudStyle.tint(g, 1, 1, 1, opening ? 1 - t : .65f + .35f*t);
            for (int i = 0; i < 4; i++) {
                g.pose().pushPose();
                g.pose().translate(cx, cy, 0);
                g.pose().mulPose(Axis.ZP.rotationDegrees(i * 90 + 45 + (opening ? 35*t : 0)));
                g.pose().translate(0, -radius, 0);
                draw(g, "lust_petal", -4, -4, 8, 8);
                g.pose().popPose();
            }
            HudStyle.resetTint(g);
        } finally {
            HudStyle.popScale(g);
        }
    }
}
