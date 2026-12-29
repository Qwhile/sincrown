package com.sincrown.client;

import com.google.common.collect.MapMaker;
import com.sincrown.client.SanctumFx.Lines;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.firmament.Lucifer;
import com.sincrown.firmament.Lucifer.Action;
import com.sincrown.firmament.LuciferLink;
import com.sincrown.firmament.FirmamentRealm;
import java.util.Map;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/** The arena and the HUD share the server action clock. No particle setting or client aim decides a tell. */
final class LuciferFx {
    private static final int RED = 0xFFEF174C, VIOLET = 0xFFA071E4, PEARL = 0xFFFFEBC4,
            IVORY = 0xFFE3D6D4, GOLD = 0xFFFFD346;
    // Never hold the level or the owner through a value; re-tracked entities get fresh entries.
    private static final Map<Lucifer, LuciferFx> ACTIVE = new MapMaker().weakKeys().makeMap();
    private final int[] links = new int[3];
    private int count;

    static boolean empty() { return ACTIVE.isEmpty(); }

    static void tick(ClientLevel level, Lucifer boss) {
        // Keep tracking through the short resting beats so guidance does not flash over the boss bars.
        if (boss.paused()) {
            ACTIVE.remove(boss);
            return;
        }
        var fx = ACTIVE.computeIfAbsent(boss, ignored -> new LuciferFx());
        fx.count = 0;
        if (boss.action() != Action.MIRRORS && boss.action() != Action.CORES) return;
        for (var link : level.getEntitiesOfClass(LuciferLink.class, boss.getBoundingBox().inflate(24),
                l -> l.isAlive() && l.ownerId() == boss.getId() && l.mirror() == (boss.action() == Action.MIRRORS))) {
            fx.links[fx.count++] = link.getId();
            if (fx.count == fx.links.length) break;
        }
    }

    private static boolean visible(Minecraft mc, Lucifer boss) {
        return boss.level() == mc.level && boss.isAlive() && !boss.paused();
    }

    private static boolean participant(Minecraft mc, Lucifer boss) {
        var p = mc.player;
        return p != null && p.isAlive() && !p.isCreative() && !p.isSpectator() && visible(mc, boss)
                && !boss.isAlliedTo(p) && !p.isAlliedTo(boss) && p.distanceToSqr(boss.altar().getCenter()) <= 48*48;
    }

    static boolean inCourtFight(Minecraft mc) {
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
            boolean cores = boss.action() == Action.CORES;
            if (!cores && boss.action() != Action.IMBALANCE && boss.action() != Action.JUDGMENT) continue;
            double left = countdown(boss, delta.getGameTimeDeltaPartialTick(false));
            double seconds = Math.ceil(left / 2) / 10;
            int cx = g.guiWidth()/2, y = Math.min(84, g.guiHeight()/2 - 49);
            int margin = HudStyle.packed() ? (int)Math.ceil(130 * Math.min(SinCrownConfig.HUD_SCALE.get(), g.guiWidth()/458.0)) : 10;
            int width = Math.min(g.guiWidth()-2*margin, cores ? 304 : 216);
            boolean safe = cores && boss.sheltered(p);
            var label = Component.translatable(!cores ? "firmament.sincrown.judgment_warning"
                    : safe ? "firmament.sincrown.sheltered" : "firmament.sincrown.uncovered", seconds);
            if (cores) label.append("  ·  ").append(Component.translatable("firmament.sincrown.interrupt",
                    (int)(100 * boss.interruptProgress())));
            GothicGui.draw(g, "hud_title", cx-width/2, y, width, 17);
            GothicGui.centered(g, mc.font, label, cx, y+4, width-20, safe ? IVORY : left <= 20 ? VIOLET : PEARL);
            int span = width-24, x = cx-span/2;
            g.fill(x, y+14, x+span, y+16, 0xFF381654);
            g.fill(x, y+14, x+(int)(span*left/(cores ? 120 : 80)), y+16, safe ? IVORY : RED);
            return;
        }
    }

    private static double countdown(Lucifer boss, float partial) {
        // Bound the first frame after a world-clock correction to the duration of this action.
        int duration = switch (boss.action()) {
            case MIRRORS, CORES -> 120;
            case SWEEP -> 60;
            case IMBALANCE -> 50;
            case JUDGMENT, SKYFALL -> 30;
            case STAGGER -> boss.phase() == 1 ? 80 : 100;
            default -> 0;
        };
        // One continuous clock: the imbalance is the first 50 ticks, not a separate warning.
        return (boss.action() == Action.IMBALANCE ? 30 : 0) + Math.clamp(boss.remaining() - partial, 0, duration);
    }

    static void render(Lines lines, Minecraft mc, float partial) {
        ACTIVE.forEach((boss, fx) -> {
            if (!visible(mc, boss) || boss.distanceToSqr(lines.camera()) > 72*72) return;
            double left = countdown(boss, partial);
            // The altar is raised one block above the surrounding court floor.
            double floor = boss.altar().getY() + .11;
            var center = ground(boss.getPosition(partial), floor);
            switch (boss.action()) {
                case MIRRORS, CORES -> {
                    fx.links(lines, boss, left, partial);
                    if (boss.action() == Action.CORES) pillars(lines, boss, left);
                    else {
                        var at = ground(boss.lineEnd(), floor);
                        lines.circle(at, 1.6, IVORY);
                        lines.segment(at, at.add(0,10,0), GOLD);
                    }
                }
                case SKYFALL -> skyfall(lines, boss.altar().getBottomCenter(), left);
                case SWEEP -> sweep(lines, boss, floor, left);
                // The gold line is fixed to the throne, independent of the last sweep.
                case IMBALANCE, JUDGMENT -> judgment(lines, ground(boss.altar().getCenter(), floor), left);
                case STAGGER -> {
                    double t = left / (boss.phase() == 1 ? 80 : 100);
                    lines.arc(center, new Vec3(0, 0, 1), Math.PI * t, 1.8, PEARL);
                    lines.circle(center, 1.65, IVORY);
                }
                default -> { }
            }
        });
    }

    private static Vec3 ground(Vec3 p, double y) { return new Vec3(p.x, y, p.z); }

    private void links(Lines lines, Lucifer boss, double left, float partial) {
        var heart = boss.getPosition(partial).add(0, boss.getBbHeight() * .69, 0);
        Vec3 first = null;
        for (int i = 0; i < count; i++) {
            if (!(boss.level().getEntity(links[i]) instanceof LuciferLink link) || !link.isAlive()
                    || link.ownerId() != boss.getId() || link.mirror() != (boss.action() == Action.MIRRORS)) continue;
            var base = link.getPosition(partial);
            var top = base.add(0, link.getBbHeight(), 0);
            if (link.mirror()) {
                var pin = top.add(0, -.35, 0);
                thread(lines, pin, heart, left);
                if (first != null) thread(lines, first, pin, left);
                first = pin;
            } else {
                // High marker and paired downward barbs remain readable over crowds and in Minimal.
                var beacon = top.add(0, 3 + .25*Math.sin(left*.3), 0);
                lines.segment(top, beacon, left <= 30 ? RED : VIOLET);
                for (int j = 0; j < 4; j++) {
                    var side = new Vec3(.48, 0, 0).yRot((float)(j*Math.PI/2 + left*.07));
                    lines.segment(beacon.add(side), beacon.add(0, -.7, 0), PEARL);
                    lines.segment(beacon.add(side), beacon.add(0, .55, 0), VIOLET);
                }
            }
            lines.circle(base.add(0, .1, 0), .85, left <= 30 ? RED : VIOLET);
            lines.arc(base.add(0, .16, 0), new Vec3(1, 0, 0), Math.PI*left/120, .73, IVORY);
        }
    }

    private static void thread(Lines lines, Vec3 start, Vec3 end, double left) {
        var last = start;
        for (int i = 1; i <= 36; i++) {
            double f = i/36.;
            double sag = Math.sin(Math.PI*f) * (.06*Math.sin(f*18+left*.4) - .65*left/120);
            var next = start.lerp(end, f).add(0, sag, 0);
            lines.segment(last, next, RED);
            if ((i + (int)left) % 12 < 3) lines.segment(last.add(0,.065,0), next.add(0,.065,0), PEARL);
            last = next;
        }
    }

    private static void pillars(Lines lines, Lucifer boss, double left) {
        // Mark cover candidates, not a guaranteed safe zone: the eye-height ray decides the HUD.
        for (int i = 0; i < 6; i++) {
            var pos = boss.pier(i);
            if (boss.lit(i)) {
                for (int y=1;y<=10;y++) lines.rectangle(pos.getBottomCenter().add(0,y,0),1.55,1.55,GOLD);
                continue;
            }
            var base = pos.getBottomCenter().add(0, .16, 0);
            lines.rectangle(base, 1.62, 1.62, IVORY);
            lines.rectangle(base.add(0, 1.8 + .2*Math.sin(left*.2), 0), 1.62, 1.62, IVORY);
            for (int j = 0; j < 4; j++) {
                var corner = base.add((j&1) == 0 ? 1.62 : -1.62, 0, j < 2 ? 1.62 : -1.62);
                lines.segment(corner, corner.add(0, 3.5, 0), 0xB0FFCCD9);
            }
        }
    }

    private static void skyfall(Lines lines, Vec3 stage, double left) {
        // Impact already happened on the last CORES tick. Fade out a fringe at the rim, no second wind-up.
        int tint = ((int)(left*6) << 24) | 0xEF528A;
        for (int i = 0; i < 48; i++) {
            double a = i*Math.TAU/48;
            var foot = stage.add(17*Math.cos(a), .1, 17*Math.sin(a));
            var tip = stage.lerp(foot, .91).add(0, left*(i%2 == 0 ? .22 : .12), 0);
            lines.segment(foot, tip, tint);
            lines.segment(tip, foot.add(-Math.sin(a), 0, Math.cos(a)), tint);
        }
    }

    private static void sweep(Lines lines, Lucifer boss, double floor, double left) {
        var start = ground(boss.lineOrigin(), floor);
        var end = ground(boss.lineEnd(), floor);
        var axis = end.subtract(start).normalize();
        double r = Lucifer.SWEEP_RADIUS;
        double elapsed = Math.clamp(60-left, 0, 60);
        int beat = Math.min(2, (int)(elapsed/20));
        double age = elapsed-20*beat; // 15 ticks of aim, then five ticks of release.
        int tint = age < 15 ? VIOLET : RED;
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
            lines.segment(tail.add(side.scale(.7)), tip, PEARL);
            lines.segment(tail.subtract(side.scale(.7)), tip, PEARL);
        }
    }

    private static void judgment(Lines lines, Vec3 center, double left) {
        double radius = Lucifer.JUDGMENT_RADIUS;
        double clock = left/80;
        lines.circle(center.add(0, .14, 0), radius*clock, RED);
        // A fixed hit boundary. Neither the contracting clock nor the inner teeth move the gold line.
        lines.circle(center, radius, GOLD);
        for (int i = 0; i < 16; i++) {
            var radial = new Vec3(1, 0, 0).yRot((float)(i*Math.TAU/16));
            var root = center.add(radial.scale(radius));
            var tip = root.subtract(radial.scale(.42)).add(0, .16 + .9*(1-clock), 0);
            lines.segment(root, tip, left <= 30 ? RED : VIOLET);
            lines.segment(tip, root.subtract(radial.scale(.24)), PEARL);
        }
    }
}
