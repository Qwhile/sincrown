package com.sincrown.client;

import com.google.common.collect.MapMaker;
import com.sincrown.client.SanctumFx.Lines;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.garden.Asmodeus;
import com.sincrown.garden.Asmodeus.Action;
import com.sincrown.garden.GardenLink;
import com.sincrown.garden.GardenRealm;
import java.util.Map;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/** The arena and the HUD share the server action clock. No particle setting or client aim decides a tell. */
final class GardenBossFx {
    private static final int SILK = 0xFFEF174C, ROSE = 0xFFEF528A, BLUSH = 0xFFFFCCD9,
            IVORY = 0xFFE3D6D4, GOLD = 0xFFFFD346;
    // Never hold the level or the owner through a value; re-tracked entities get fresh entries.
    private static final Map<Asmodeus, GardenBossFx> ACTIVE = new MapMaker().weakKeys().makeMap();
    private final int[] links = new int[3];
    private int count;

    static boolean empty() { return ACTIVE.isEmpty(); }

    static void tick(ClientLevel level, Asmodeus boss) {
        // Keep tracking through the short resting beats so guidance does not flash over the boss bars.
        if (boss.paused()) {
            ACTIVE.remove(boss);
            return;
        }
        var fx = ACTIVE.computeIfAbsent(boss, ignored -> new GardenBossFx());
        fx.count = 0;
        if (boss.action() != Action.DECOYS && boss.action() != Action.CENSERS) return;
        for (var link : level.getEntitiesOfClass(GardenLink.class, boss.getBoundingBox().inflate(24),
                l -> l.isAlive() && l.ownerId() == boss.getId() && l.decoy() == (boss.action() == Action.DECOYS))) {
            fx.links[fx.count++] = link.getId();
            if (fx.count == fx.links.length) break;
        }
    }

    private static boolean visible(Minecraft mc, Asmodeus boss) {
        return boss.level() == mc.level && boss.isAlive() && !boss.paused();
    }

    private static boolean participant(Minecraft mc, Asmodeus boss) {
        var p = mc.player;
        return p != null && p.isAlive() && !p.isCreative() && !p.isSpectator() && visible(mc, boss)
                && !boss.isAlliedTo(p) && !p.isAlliedTo(boss) && p.distanceToSqr(boss.altar().getCenter()) <= 48*48;
    }

    static boolean inTheaterFight(Minecraft mc) {
        for (var boss : ACTIVE.keySet()) if (participant(mc, boss)) return true;
        return false;
    }

    // Unlike the vanilla action bar, the warning vanishes as soon as the mechanic ends.
    static void hud(GuiGraphics g, DeltaTracker delta) {
        if (empty()) return;
        var mc = Minecraft.getInstance();
        var p = mc.player;
        if (mc.options.hideGui || mc.screen != null || p == null) return;
        for (var boss : ACTIVE.keySet()) {
            if (!participant(mc, boss)) continue;
            boolean censers = boss.action() == Action.CENSERS;
            if (!censers && boss.action() != Action.BOW && boss.action() != Action.STRANGLE) continue;
            double left = countdown(boss, delta.getGameTimeDeltaPartialTick(false));
            double seconds = Math.ceil(left / 2) / 10;
            int cx = g.guiWidth()/2, y = Math.min(84, g.guiHeight()/2 - 49);
            int margin = HudStyle.packed() ? (int)Math.ceil(130 * Math.min(SinCrownConfig.HUD_SCALE.get(), g.guiWidth()/458.0)) : 10;
            int width = Math.min(g.guiWidth()-2*margin, censers ? 304 : 216);
            boolean safe = censers && boss.sheltered(p);
            var label = Component.translatable(!censers ? "garden.sincrown.strangle_warning"
                    : safe ? "garden.sincrown.sheltered" : "garden.sincrown.uncovered", seconds);
            if (censers) label.append("  ·  ").append(Component.translatable("garden.sincrown.interrupt",
                    (int)(100 * boss.interruptProgress())));
            GothicGui.draw(g, "hud_title", cx-width/2, y, width, 17);
            GothicGui.centered(g, mc.font, label, cx, y+4, width-20, safe ? IVORY : left <= 20 ? ROSE : BLUSH);
            int span = width-24, x = cx-span/2;
            g.fill(x, y+14, x+span, y+16, 0xFF591735);
            g.fill(x, y+14, x+(int)(span*left/(censers ? 120 : 80)), y+16, safe ? IVORY : SILK);
            return;
        }
    }

    private static double countdown(Asmodeus boss, float partial) {
        // Bound the first frame after a world-clock correction to the duration of this action.
        int duration = switch (boss.action()) {
            case DECOYS, CENSERS -> 120;
            case WALTZ -> 60;
            case BOW -> 50;
            case STRANGLE, CURTAIN -> 30;
            case STAGGER -> boss.phase() == 1 ? 80 : 100;
            default -> 0;
        };
        // One continuous clock: the bow is the first 50 ticks, not a separate warning.
        return (boss.action() == Action.BOW ? 30 : 0) + Math.clamp(boss.remaining() - partial, 0, duration);
    }

    static void render(Lines lines, Minecraft mc, float partial) {
        ACTIVE.forEach((boss, fx) -> {
            if (!visible(mc, boss) || boss.distanceToSqr(lines.camera()) > 72*72) return;
            double left = countdown(boss, partial);
            // The altar is raised one block above the surrounding theatre floor.
            double floor = boss.altar().getY() + .11;
            var center = ground(boss.getPosition(partial), floor);
            switch (boss.action()) {
                case DECOYS, CENSERS -> {
                    fx.links(lines, boss, left, partial);
                    if (boss.action() == Action.CENSERS) pillars(lines, boss, left);
                }
                case CURTAIN -> curtain(lines, boss.altar().getBottomCenter(), left);
                case WALTZ -> dash(lines, boss, floor, left);
                // Use the locked final position, not a model that may still be interpolating its last thrust.
                case BOW, STRANGLE -> strangle(lines, ground(boss.dashEnd(), floor), left);
                case STAGGER -> {
                    double t = left / (boss.phase() == 1 ? 80 : 100);
                    lines.arc(center, new Vec3(0, 0, 1), Math.PI * t, 1.8, BLUSH);
                    lines.circle(center, 1.65, IVORY);
                }
                default -> { }
            }
        });
    }

    private static Vec3 ground(Vec3 p, double y) { return new Vec3(p.x, y, p.z); }

    private void links(Lines lines, Asmodeus boss, double left, float partial) {
        var heart = boss.getPosition(partial).add(0, boss.getBbHeight() * .69, 0);
        Vec3 first = null;
        for (int i = 0; i < count; i++) {
            if (!(boss.level().getEntity(links[i]) instanceof GardenLink link) || !link.isAlive()
                    || link.ownerId() != boss.getId() || link.decoy() != (boss.action() == Action.DECOYS)) continue;
            var base = link.getPosition(partial);
            var top = base.add(0, link.getBbHeight(), 0);
            if (link.decoy()) {
                var pin = top.add(0, -.35, 0);
                thread(lines, pin, heart, left);
                if (first != null) thread(lines, first, pin, left);
                first = pin;
            } else {
                // High marker and paired downward barbs remain readable over crowds and in Minimal.
                var beacon = top.add(0, 3 + .25*Math.sin(left*.3), 0);
                lines.segment(top, beacon, left <= 30 ? SILK : ROSE);
                for (int j = 0; j < 4; j++) {
                    var side = new Vec3(.48, 0, 0).yRot((float)(j*Math.PI/2 + left*.07));
                    lines.segment(beacon.add(side), beacon.add(0, -.7, 0), BLUSH);
                    lines.segment(beacon.add(side), beacon.add(0, .55, 0), ROSE);
                }
            }
            lines.circle(base.add(0, .1, 0), .85, left <= 30 ? SILK : ROSE);
            lines.arc(base.add(0, .16, 0), new Vec3(1, 0, 0), Math.PI*left/120, .73, IVORY);
        }
    }

    private static void thread(Lines lines, Vec3 start, Vec3 end, double left) {
        var last = start;
        for (int i = 1; i <= 36; i++) {
            double f = i/36.;
            double sag = Math.sin(Math.PI*f) * (.06*Math.sin(f*18+left*.4) - .65*left/120);
            var next = start.lerp(end, f).add(0, sag, 0);
            lines.segment(last, next, SILK);
            if ((i + (int)left) % 12 < 3) lines.segment(last.add(0,.065,0), next.add(0,.065,0), BLUSH);
            last = next;
        }
    }

    private static void pillars(Lines lines, Asmodeus boss, double left) {
        // Mark cover candidates, not a guaranteed safe zone: the eye-height ray decides the HUD.
        for (int i = 0; i < 4; i++) {
            var pos = boss.altar().offset((i&1) == 0 ? 8 : -8, 0, i < 2 ? 8 : -8);
            if (!boss.level().getBlockState(pos.above()).is(GardenRealm.PILLAR)) continue;
            var base = pos.getBottomCenter().add(0, .16, 0);
            lines.rectangle(base, 1.62, 1.62, IVORY);
            lines.rectangle(base.add(0, 1.8 + .2*Math.sin(left*.2), 0), 1.62, 1.62, IVORY);
            for (int j = 0; j < 4; j++) {
                var corner = base.add((j&1) == 0 ? 1.62 : -1.62, 0, j < 2 ? 1.62 : -1.62);
                lines.segment(corner, corner.add(0, 3.5, 0), 0xB0FFCCD9);
            }
        }
    }

    private static void curtain(Lines lines, Vec3 stage, double left) {
        // Impact already happened on the last CENSERS tick. Fade out a fringe at the rim, no second wind-up.
        int tint = ((int)(left*6) << 24) | 0xEF528A;
        for (int i = 0; i < 48; i++) {
            double a = i*Math.TAU/48;
            var foot = stage.add(17*Math.cos(a), .1, 17*Math.sin(a));
            var tip = stage.lerp(foot, .91).add(0, left*(i%2 == 0 ? .22 : .12), 0);
            lines.segment(foot, tip, tint);
            lines.segment(tip, foot.add(-Math.sin(a), 0, Math.cos(a)), tint);
        }
    }

    private static void dash(Lines lines, Asmodeus boss, double floor, double left) {
        var start = ground(boss.dashStart(), floor);
        var end = ground(boss.dashEnd(), floor);
        var axis = end.subtract(start).normalize();
        double r = Asmodeus.DASH_RADIUS;
        double elapsed = Math.clamp(60-left, 0, 60);
        int beat = Math.min(2, (int)(elapsed/20));
        double age = elapsed-20*beat; // 15 ticks of aim, then five ticks of movement.
        int tint = age < 15 ? ROSE : SILK;
        if (axis.lengthSqr() == 0) {
            lines.circle(start, r, tint);
            return;
        }
        var side = axis.yRot((float)(Math.PI/2));
        var edge = side.scale(r);
        lines.segment(start.add(edge), end.add(edge), tint);
        lines.segment(start.subtract(edge), end.subtract(edge), tint);
        lines.arc(start, axis.reverse(), Math.PI/2, r, tint);
        lines.arc(end, axis, Math.PI/2, r, tint);
        lines.segment(start, end, tint);
        // One, two, then three advancing arrowheads, clipped to the server-locked lane.
        double step = Math.min(1, end.distanceTo(start)/4);
        var lead = end.subtract(axis.scale(step * (1 - Math.min(1, age/15))));
        for (int i = 0; i <= beat; i++) {
            var tip = lead.subtract(axis.scale(i*step)).add(0, .08, 0);
            var tail = tip.subtract(axis.scale(step*.7));
            lines.segment(tail.add(side.scale(.7)), tip, BLUSH);
            lines.segment(tail.subtract(side.scale(.7)), tip, BLUSH);
        }
    }

    private static void strangle(Lines lines, Vec3 center, double left) {
        double radius = Asmodeus.STRANGLE_RADIUS;
        double clock = left/80;
        lines.circle(center.add(0, .14, 0), radius*clock, SILK);
        // A fixed hit boundary. Neither the contracting clock nor the inner teeth move the gold line.
        lines.circle(center, radius, GOLD);
        for (int i = 0; i < 16; i++) {
            var radial = new Vec3(1, 0, 0).yRot((float)(i*Math.TAU/16));
            var root = center.add(radial.scale(radius));
            var tip = root.subtract(radial.scale(.42)).add(0, .16 + .9*(1-clock), 0);
            lines.segment(root, tip, left <= 30 ? SILK : ROSE);
            lines.segment(tip, root.subtract(radial.scale(.24)), BLUSH);
        }
    }
}
