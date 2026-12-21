package com.sincrown.client;

import static com.sincrown.client.GothicGui.*;

import com.sincrown.sin.SinPath;
import com.sincrown.sin.SinType;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public final class SinAltarScreen extends Screen {
    private final boolean offered;
    private SinType selected;
    private float scale;
    private int left, top;

    public SinAltarScreen(boolean offered) {
        super(label("title"));
        this.offered = offered;
        selected = SinCrownClient.player().data().main().orElse(SinType.ENVY);
    }

    private static Component label(String id) { return Component.translatable("altar.sincrown." + id); }
    @Override public boolean isPauseScreen() { return false; }

    @Override protected void init() {
        scale = Math.min(1, Math.min((width - 8) / 400f, (height - 8) / 232f));
        left = (int)((width - scale * 400) / 2);
        top = (int)((height - scale * 232) / 2);
    }

    private static double angle(SinType sin) {
        return (sin.ordinal() - SinType.ENVY.ordinal()) * Math.TAU / 7;
    }

    private static int x(SinType sin) { return 114 + (int)Math.round(80 * Math.sin(angle(sin))); }
    private static int y(SinType sin) { return 112 - (int)Math.round(80 * Math.cos(angle(sin))); }

    private static SinType under(double x, double y) {
        for (var sin : SinType.values()) {
            if (Math.hypot(x - x(sin), y - y(sin)) <= 21) return sin;
        }
        return null;
    }

    private String action() {
        var main = SinCrownClient.player().data().main();
        if (!SinPath.get(selected).implemented()) return "dormant";
        if (main.isEmpty()) return "free";
        if (main.get() == selected) return "current";
        return offered ? "change" : "need";
    }

    private boolean ready() { return action().equals("free") || action().equals("change"); }
    private static boolean button(double x, double y) { return x >= 245 && x < 381 && y >= 189 && y < 213; }

    @Override public void render(GuiGraphics g, int mx, int my, float time) {
        renderTransparentBackground(g);
        if (SinCrownClient.player() == null) return;
        double px = (mx - left) / scale, py = (my - top) / scale;
        var hovered = under(px, py);
        g.pose().pushPose();
        g.pose().translate(left, top, 0);
        g.pose().scale(scale, scale, 1);
        draw(g, "altar_ring", 2, 0, 224, 224);
        for (var sin : SinType.values()) {
            int cx = x(sin), cy = y(sin);
            if (sin == selected || sin == hovered) {
                // Leave the inscription clear; GUI scissors operate in absolute window coordinates.
                g.blit(art("focus"), cx-24, cy-24, 0, 0, 48, SinPath.get(sin).implemented() ? 48 : 39, 48, 48);
            }
            seal(g, sin, cx, cy, 32);
            if (!SinPath.get(sin).implemented()) centered(g, font, sin == hovered
                    ? Component.translatable(SinPath.get(sin).translationKey()) : label("dormant"), cx, cy + 17, 45,
                    sin == hovered ? GOLD : MUTED);
        }
        centered(g, font, title, 114, 126, 68, GOLD);
        draw(g, "greed_button", 79, 207, 70, 18);
        centered(g, font, Component.translatable("live.sincrown.book"), 114, 212, 61, GOLD);
        draw(g, "altar_panel", 230, 4, 166, 224);
        centered(g, font, Component.translatable(SinPath.get(selected).translationKey()), 313, 18, 119,
                SinPath.get(selected).implemented() ? SinPath.get(selected).highlight() : GOLD);
        String[] sections = {"lore", "engine", "backlash"};
        var data = SinCrownClient.player().data();
        boolean transfer = data.main().isPresent() && data.main().get() != selected && SinPath.get(selected).implemented();
        for (int i = 0; i < (transfer ? 2 : sections.length); i++) {
            int sy = 40 + i * 44;
            g.drawString(font, label(sections[i]), 245, sy, GOLD);
            var desc = label(selected.getSerializedName() + "." + sections[i]);
            float fit = font.split(desc, 137).size() > 3 ? .86f : 1f;
            g.pose().pushPose();
            g.pose().translate(245, sy + 12, 0);
            g.pose().scale(fit, fit, 1);
            g.drawWordWrap(font, desc, 0, 0, (int)(137 / fit), PALE);
            g.pose().popPose();
        }
        if (transfer) {
            var progress = data.paths().get(selected);
            int total = SinCrownClient.world().trees().getOrDefault(selected, java.util.List.of()).size();
            var kept = progress.karma() == 0 && progress.unlocked().isEmpty() ? label("fresh")
                    : Component.translatable("altar.sincrown.kept", progress.karma(), progress.unlocked().size(), total);
            centered(g, font, kept, 313, 127, 138, GOLD);
            var note = data.isMastered(selected) ? label("restore") : label("seal");
            g.pose().pushPose();
            g.pose().translate(245, 140, 0);
            g.pose().scale(.8f, .8f, 1);
            g.drawWordWrap(font, note, 0, 0, 170, PALE);
            g.pose().popPose();
        }
        centered(g, font, label(SinCrownClient.player().data().main().isEmpty() ? "first" : "offer"), 313, 174, 142, MUTED);
        draw(g, ready() ? "confirm" : "inactive", 245, 189, 136, 24);
        centered(g, font, label(action()), 313, 197, 118, ready() ? (button(px, py) ? 0xFFFFFF : JADE) : MUTED);
        g.pose().popPose();
    }

    private void confirm() {
        if (!ready()) return;
        click();
        SinCrownClient.select(selected);
        onClose();
    }

    @Override public boolean mouseClicked(double mx, double my, int key) {
        if (key != 0) return false;
        double px = (mx - left) / scale, py = (my - top) / scale;
        if (px >= 79 && px < 149 && py >= 207 && py < 225) {
            SinCrownClient.openGuide();
            return true;
        }
        var hit = under(px, py);
        if (hit != null) {
            selected = hit;
            click();
        } else if (button(px, py)) confirm();
        else return false;
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ENTER) confirm();
        else if (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT) {
            var paths = SinType.values();
            selected = paths[Math.floorMod(selected.ordinal() + (key == GLFW.GLFW_KEY_LEFT ? -1 : 1), paths.length)];
            click();
        } else return super.keyPressed(key, scan, mods);
        return true;
    }
}
