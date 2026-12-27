package com.sincrown.client;

import static com.sincrown.client.GothicGui.*;

import com.sincrown.config.SinCrownConfig;
import com.sincrown.data.SinData;
import com.sincrown.network.SlothHudPayload;
import com.sincrown.sin.SinType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Display synchronized values only. Local time interpolates countdowns, never charge or damage. */
final class SlothHud {
    private static final int ICE = 0xF0FAFF, BLUE = 0x8EE0FF, DREAM = 0xC8A0FF;
    private static SlothHudPayload state;
    private static long receivedAt, refundUntil;
    private static float refund;

    private SlothHud() {}

    static void update(SlothHudPayload next) {
        receivedAt = CombatFx.clock;
        if (state != null && next.refundSerial() != state.refundSerial() && next.refund() > 0) {
            refund = next.refund();
            refundUntil = receivedAt + 30;
        }
        state = next;
    }

    static void clear() {
        state = null;
        refundUntil = 0;
    }

    static boolean holding(int slot) { return state != null && state.stance() && state.slot() == slot; }

    static SlothHudPayload snapshot() { return state; }
    static int radius() {
        return state != null && state.ultimateUntil() - state.serverTick() > CombatFx.clock - receivedAt ? state.radius() : 0;
    }
    static boolean highlight(int slot) {
        return holding(slot) || radius() > 0 || state != null && state.effectiveCharge() >= 100;
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("hud.sincrown.sloth_" + key, args);
    }

    static int extraHeight(SinData data) {
        if (state == null || data.main().orElse(null) == SinType.SLOTH) return 0;
        if (state.stance() || data.carries(SinType.SLOTH)) return 80;
        return state.shield() > 0 || state.markReady() || CombatFx.clock < refundUntil ? 34 : 0;
    }

    static void drawMeter(GuiGraphics g, Minecraft mc, SinData data) {
        boolean main = data.main().orElse(null) == SinType.SLOTH;
        if (main) {
            draw(g, "sloth_title", 11, 3, 110, 16);
            centered(g, mc.font, Component.translatable("hud.sincrown.karma", data.paths().get(SinType.SLOTH).karma(),
                    data.rank(SinType.SLOTH)), 66, 7, 94, ICE);
        }
        var s = state;
        if (s == null) return;
        // Cross-path skills and wards must not cover the main path's meter or the tracker.
        int x = main || HudStyle.packed() ? 8 : 134, y = main ? 68 : HudStyle.packed() ? 164 : 42, cx = x + 58;
        boolean refunded = CombatFx.clock < refundUntil && SinCrownConfig.HUD_BANNERS.get();
        if (main || s.stance() || data.carries(SinType.SLOTH)) {
            draw(g, "sloth_plate", x, y, 116, 32);
            int base = Math.clamp(Math.round(98 * s.charge() / 100), 0, 98);
            int total = Math.clamp(Math.round(98 * s.effectiveCharge() / 100), 0, 98);
            if (total > base) {
                HudStyle.tint(g, 1, 1, 1, HudStyle.pulse(CombatFx.clock, .86f, .14f, .35));
                g.blit(art("sloth_prime"), x + 9 + base, y + 14, base, 0, total - base, 4, 98, 4);
                HudStyle.resetTint(g);
            }
            if (base > 0) g.blit(art("sloth_flow"), x + 9, y + 14, 0, 0, base, 4, 98, 4);
            var top = text("charge", Math.round(s.charge())).copy();
            if (s.effectiveCharge() > s.charge()) top.append("  ").append(text("prime", LiveHud.num(s.effectiveCharge() - s.charge())));
            centered(g, mc.font, top, cx, y + 4, 96, total > base ? DREAM : ICE);
            centered(g, mc.font, text("shield", LiveHud.num(s.shield())), cx, y + 20, 96, BLUE);
            y += 34;
        } else if (s.shield() > 0) {
            centered(g, mc.font, text("shield", LiveHud.num(s.shield())), cx, y, 110, BLUE);
            y += 11;
        }
        long elapsed = CombatFx.clock - receivedAt;
        if (s.stance()) {
            long ticks = Math.max(0, 40 - s.heldTicks() - elapsed);
            centered(g, mc.font, text("guard", Math.round(100 * s.guard()), LiveHud.num(ticks / 20f)), cx, y, 110, ICE);
            y += 11;
        }
        long remaining = s.ultimateUntil() - s.serverTick() - elapsed;
        if (remaining > 0) {
            var key = SinCrownClient.SLOTS.get(3).getTranslatedKeyMessage();
            centered(g, mc.font, Component.literal("[").append(key).append("] ").append(text("ultimate", (remaining + 19) / 20, s.radius())),
                    cx, y, 110, DREAM);
            y += 11;
        }
        if (s.markReady()) {
            centered(g, mc.font, text("mark"), cx, y, 110, ICE);
            y += 11;
        }
        if (refunded) centered(g, mc.font, text("refund", LiveHud.num(refund)), cx, y, 110, GOLD);
    }
}
