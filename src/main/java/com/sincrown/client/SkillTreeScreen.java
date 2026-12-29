package com.sincrown.client;

import com.sincrown.data.SinData;
import com.sincrown.network.EquipSkillC2SPayload;
import static com.sincrown.client.GothicGui.*;

import com.mojang.math.Axis;
import com.sincrown.data.PathProgress;
import com.sincrown.sin.SinPath;
import com.sincrown.sin.SinType;
import com.sincrown.skill.SkillNode;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

public final class SkillTreeScreen extends Screen {
    private double zoom = 1, panX, panY, anchorX, anchorY, pressedX, pressedY;
    private boolean dragging, moved;
    private static final int HEAD = 46, FOOT = 40, SIDE = 86;

    private static final List<SinType> TABS = List.of(SinType.ENVY, SinType.GREED, SinType.WRATH, SinType.GLUTTONY, SinType.SLOTH, SinType.LUST, SinType.PRIDE);
    private SinType viewed;
    private SkillNode pointed;
    private SinData data() { return SinCrownClient.player().data(); }
    private boolean visiting() { return path() != data().main().orElse(null); }
    private java.util.Map<String, SkillNode> tree() {
        return nodes().stream().collect(java.util.stream.Collectors.toMap(SkillNode::id, n -> n));
    }
    private int equipped(SkillNode n) {
        for (int slot = 1; slot <= 4; slot++) {
            var binding = data().binding(slot);
            if (binding != null && path() == binding.source() && n.id().equals(binding.id())) return slot;
        }
        return 0;
    }
    public SkillTreeScreen() { super(text("title")); }
    @Override public boolean isPauseScreen() { return false; }

    private static Component text(String key, Object... args) {
        return Component.translatable("tree.sincrown." + key, args);
    }

    private SinType path() { return viewed == null ? data().main().orElse(null) : viewed; }
    private boolean ready(PathProgress p, SkillNode n) {
        if (n.requiredRealms() > SinCrownClient.world().cleared().size()) return false;
        return visiting() ? data().canBuy(path(), n, tree()) : data().eligible(path(), n) && p.canUnlock(n);
    }
    private List<SkillNode> nodes() {
        return path() == null ? List.of() : SinCrownClient.world().trees().getOrDefault(path(), List.of());
    }
    private static Component name(String id) { return Component.translatable("skill.sincrown." + id); }
    private int right() { return width - SIDE; }
    private int bottom() { return height - FOOT; }
    private int cx() { return right() / 2; }
    private int cy() { return (HEAD + bottom()) / 2; }
    private boolean canvas(double x, double y) { return x > 4 && y >= HEAD && x < right() && y < bottom(); }
    private int x(SkillNode n) { return cx() + (int)Math.round(panX + (n.x() - anchorX) * zoom * 2); }
    private int y(SkillNode n) { return cy() + (int)Math.round(panY + (n.y() - anchorY) * zoom * 2); }
    private int size(SkillNode n) { return (int)Math.round((n.rank() == 4 ? 44 : 34) * zoom); }

    @Override protected void init() {
        var nodes = nodes();
        var xs = nodes.stream().mapToInt(SkillNode::x).summaryStatistics();
        var ys = nodes.stream().mapToInt(SkillNode::y).summaryStatistics();
        if (!nodes.isEmpty()) {
            anchorX = (xs.getMin() + (double)xs.getMax()) / 2;
            anchorY = (ys.getMin() + (double)ys.getMax()) / 2;
            zoom = Mth.clamp(Math.min((right() - 16) / (2.0 * xs.getMax() - 2.0 * xs.getMin() + 55),
                    (bottom() - HEAD - 6) / (2.0 * ys.getMax() - 2.0 * ys.getMin() + 55)), .55, 1.5);
        }
        panX = panY = 0;
    }

    private SkillNode hit(double mx, double my) {
        if (canvas(mx, my)) for (var n : nodes()) {
            if (Math.hypot(mx - x(n), my - y(n)) < size(n) / 2.0) return n;
        }
        return null;
    }

    private void connect(GuiGraphics g, SkillNode a, SkillNode b, boolean active) {
        int dx = x(b) - x(a), dy = y(b) - y(a), length = (int)Math.hypot(dx, dy);
        g.pose().pushPose();
        g.pose().translate(x(a), y(a), 0);
        g.pose().mulPose(Axis.ZP.rotation((float)Math.atan2(dy, dx)));
        draw(g, active ? "link_lit" : "link", 0, -3, length, 7);
        g.pose().popPose();
    }

    private void node(GuiGraphics g, SkillNode n, PathProgress progress, boolean hover) {
        int cx = x(n), cy = y(n), side = size(n), icon = (int)Math.round(16 * zoom);
        boolean known = data().hasSkill(path(), n.id());
        boolean ready = ready(progress, n);
        if (n.rank() == 4) draw(g, "ultimate", cx - side/2, cy - side/2, side, side);
        int frame = (int)Math.round(34 * zoom);
        String learned = switch (path()) {
            case WRATH -> "wrath_learned";
            case GLUTTONY -> "greed_learned";
            case SLOTH -> "sloth_learned";
            case LUST -> "lust_learned";
            default -> "learned";
        };
        draw(g, known ? learned : ready ? "available" : "locked", cx - frame/2, cy - frame/2, frame, frame);
        if (!known && !ready) g.setColor(.46f, .54f, .59f, 1);
        image(g, n.icon(), cx - icon/2, cy - icon/2, icon, icon);
        g.setColor(1, 1, 1, 1);
        if (hover) draw(g, path() == SinType.SLOTH ? "sloth_focus" : "focus", cx - side/2 - 3, cy - side/2 - 3, side + 6, side + 6);
        if (known && equipped(n) > 0) {
            int keyX = cx + side/2 + 11;
            draw(g, "keycap", keyX-11, cy-6, 22, 13);
            centered(g, font, SinCrownClient.SLOTS.get(equipped(n)-1).getTranslatedKeyMessage(), keyX, cy-3, 17, GOLD);
        }
    }

    private void tooltip(GuiGraphics g, SkillNode n, PathProgress p, int mx, int my) {
        var lines = new ArrayList<Component>();
        lines.add(name(n.id()).copy().withStyle(ChatFormatting.AQUA));
        var description = Component.translatable("skill.sincrown." + n.id() + ".description");
        font.getSplitter().splitLines(description, Math.min(width - 26, 210), description.getStyle())
                .forEach(line -> lines.add(Component.literal(line.getString())));
        boolean learned = data().hasSkill(path(), n.id());
        boolean giftOnly = PathProgress.giftOnly(n.id());
        boolean exclusive = path() == SinType.PRIDE || !SinData.branch(n.id()) || n.branch().equals("trunk");
        if (visiting()) {
            var state = exclusive ? "exclusive" : !data().mastered() ? "sealed" : learned ? "restored"
                    : ready(p,n) ? "buy" : "locked";
            lines.add(text(state).copy().withStyle(learned ? ChatFormatting.GREEN : ChatFormatting.GOLD));
            if (!exclusive) {
                lines.add(text("threshold", SinData.threshold(n, tree())));
                lines.add(text("scale", Math.round(100 * (n.slot() == 0 ? com.sincrown.config.SinCrownConfig.CROSS_PASSIVE
                        : com.sincrown.config.SinCrownConfig.CROSS_ACTIVE).get())));
            }
        } else {
            lines.add(giftOnly ? (learned ? text("gift") : boss())
                    : p.hasGift(n.id()) ? text("gift") : PathProgress.INCARNATE.equals(n.id()) ? text("wrath_gift")
                    : text("cost", n.karma(), n.rank(), n.cost()));
            if (path() != SinType.PRIDE && n.rank() == 4 && !giftOnly) lines.add(boss().copy().withStyle(data().cleared(path()) ? ChatFormatting.GREEN : ChatFormatting.RED));
            lines.add(text(learned ? "learned" : ready(p,n) ? "unlock" : "locked").copy().withStyle(ChatFormatting.GOLD));
        }
        if (!giftOnly && !p.hasGift(n.id()) && !PathProgress.INCARNATE.equals(n.id())) for (var id : n.prerequisites()) {
            if (visiting() && (exclusive || !SinData.branch(id))) continue;
            lines.add(text("requires", name(id)).copy().withStyle(data().hasSkill(path(), id) ? ChatFormatting.GREEN : ChatFormatting.RED));
        }
        int slot = equipped(n);
        if (n.slot() > 0) lines.add(text("cooldown", p.cooldown(n, path() == SinType.SLOTH && !visiting()) / 20.0,
                slot == 0 ? "—" : SinCrownClient.SLOTS.get(slot-1).getTranslatedKeyMessage()));
        if (learned && n.slot() > 0 && n.slot() < 4) lines.add(text("equip", SinCrownClient.SLOTS.get(0).getTranslatedKeyMessage(),
                SinCrownClient.SLOTS.get(1).getTranslatedKeyMessage(), SinCrownClient.SLOTS.get(2).getTranslatedKeyMessage()).copy().withStyle(ChatFormatting.AQUA));
        var live = path() != SinType.PRIDE && visiting() && !learned ? null : SkillDetails.live(path(), n);
        if (live != null) live = SkillDetails.core(data(), path(), n, live);
        if (live != null) font.getSplitter().splitLines(live, Math.min(width - 26, 235), live.getStyle())
                .forEach(line -> lines.add(Component.literal(line.getString()).withStyle(ChatFormatting.GREEN)));
        SkillDetails.expand(lines, n.id(), Screen.hasShiftDown(), Math.min(width-30, 235));
        g.renderComponentTooltip(font, lines, mx, my);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float time) {
        if (SinCrownClient.player() == null || SinCrownClient.world() == null) return;
        var data = SinCrownClient.player().data();
        var p = path() == null ? PathProgress.NEW : data.paths().get(path());
        for (int y = 0; y < height; y += 64) for (int x = 0; x < width; x += 64) draw(g, "slate", x, y, 64, 64);
        g.enableScissor(4, HEAD, right(), bottom());
        int disc = Math.min(right(), bottom() - HEAD) + 36;
        draw(g, "tracery", cx() - disc/2, cy() - disc/2, disc, disc);
        var hovered = hit(mx, my);
        for (var n : nodes()) for (var id : n.prerequisites()) {
            nodes().stream().filter(a -> a.id().equals(id)).findFirst().ifPresent(a ->
                    connect(g, a, n, data.hasSkill(path(), id) || n == hovered || a == hovered));
        }
        for (var n : nodes()) node(g, n, p, hovered == n);
        if (path() == null) centered(g, font, text("empty"), cx(), cy() - 4, right()-20, PALE);
        g.disableScissor();
        draw(g, "tree_header", 0, 0, width, HEAD);
        pointed = hovered;
        int tab = right()/TABS.size();
        for (int i = 0; i < TABS.size(); i++) {
            var type = TABS.get(i);
            int x = i * tab;
            draw(g, type == path() ? "confirm" : "inactive", x+2, 3, tab-4, 21);
            var caption = Component.translatable(SinPath.get(type).translationKey());
            if (type == data.main().orElse(null)) caption.append(" · ").append(Component.translatable("track.sincrown.main"));
            centered(g, font, caption, x+tab/2, 10, tab-12, type == path() ? SinPath.get(type).highlight() : PALE);
        }
        var status = Component.translatable(data.isMastered(path()) ? "track.sincrown.mastered" : "track.sincrown.incomplete");
        status.append("  ·  ").append(Component.translatable("track.sincrown.pool", data.chaoticKarma(), data.chaoticPoints()));
        if (!data.mastered()) status.append(" · ").append(Component.translatable("track.sincrown.sealed"));
        centered(g, font, status, cx(), 29, right()-16, GOLD);
        draw(g, "greed_button", right()+8, 7, 70, 18);
        centered(g, font, Component.translatable("live.sincrown.book"), right()+43, 12, 61, GOLD);
        draw(g, "marks", right(), HEAD, SIDE, bottom()-HEAD);
        centered(g, font, text("marks"), right()+43, HEAD+13, 67, GOLD);
        if (data.marks().isEmpty()) centered(g, font, text("none"), right()+43, HEAD+42, 68, MUTED);
        int spacing = Math.min(35, (bottom() - HEAD - (SinCrownClient.canOpenVault() ? 59 : 40)) / 4);
        SinType markHover = null;
        for (int i = 0; i < data.marks().size(); i++) {
            var mark = data.marks().get(i);
            int sx = right()+26+i%2*33, sy = HEAD+32+spacing/2+i/2*spacing;
            seal(g, mark, sx, sy, Math.min(32, spacing));
            if (Math.hypot(mx-sx, my-sy) < spacing*.5) markHover = mark;
        }
        draw(g, "tree_footer", 0, bottom(), width, FOOT);
        if (path() != null) {
            centered(g, font, text("progress", p.karma(), p.points()), width/4, bottom()+9, width/2-22, JADE);
            if (path() == SinType.WRATH) SinHud.fireBar(g, width/4 - 60, bottom()+20, p);
            else SinHud.bar(g, width/4 - 60, bottom()+20, p, false);
            int rank = data.rank(path());
            centered(g, font, text("rank", rank), width*3/4, bottom()+9, width/2-22, GOLD);
            centered(g, font, rank < p.rank() ? boss() : rank < 4 ? text("next", rank*100) : text("max"),
                    width*3/4, bottom()+22, width/2-22, MUTED);
        } else centered(g, font, text("guide"), width/2, bottom()+15, width-42, GOLD);
        if (SinCrownClient.canOpenVault()) {
            draw(g, "greed_button", right()+8, bottom()-25, 70, 18);
            centered(g, font, text("vault", SinCrownClient.VAULT.getTranslatedKeyMessage()),
                    right()+43, bottom()-20, 64, vaultHit(mx, my) ? 0xFFF6B0 : GOLD);
        }
        if (hovered != null && !dragging) tooltip(g, hovered, p, mx, my);
        if (markHover != null) g.renderTooltip(font, Component.translatable(SinPath.get(markHover).translationKey()), mx, my);
    }

    private Component boss() {
        if (path() == SinType.PRIDE) return Component.translatable("pride.sincrown.gift");
        if (path() == SinType.LUST) return text("lust_gift");
        return path() == SinType.SLOTH ? text("sloth_gift") : text("boss", Component.translatable(SinPath.get(path()).translationKey()));
    }
    private boolean vaultHit(double x, double y) {
        return x >= right()+8 && x < right()+78 && y >= bottom()-25 && y < bottom()-7;
    }

    @Override public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (!canvas(mx, my)) return false;
        double next = Mth.clamp(zoom * Math.pow(1.13, vertical), .55, 2.4);
        panX = mx - cx() - (mx - cx() - panX) * next / zoom;
        panY = my - cy() - (my - cy() - panY) * next / zoom;
        zoom = next;
        return true;
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button == 0 && y >= 3 && y < 24 && x >= 0 && x < right()/TABS.size()*TABS.size()) {
            viewed = TABS.get((int)x / (right()/TABS.size()));
            pointed = null;
            init();
            click();
            return true;
        }
        if (button == 0 && x >= right()+8 && x < right()+78 && y >= 7 && y < 25) {
            SinCrownClient.openGuide();
            return true;
        }
        if (button == 0 && SinCrownClient.canOpenVault() && vaultHit(x, y)) {
            SinCrownClient.openVault();
            return true;
        }
        if (!canvas(x, y)) return false;
        if (button == 1) { init(); return true; }
        pressedX = x;
        pressedY = y;
        moved = false;
        dragging = button == 0;
        return dragging;
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (!dragging || button != 0) return false;
        if (!moved && Math.hypot(x - pressedX, y - pressedY) < 2) return true;
        moved = true;
        panX += dx;
        panY += dy;
        return true;
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (button != 0 || !dragging) return false;
        dragging = false;
        var n = hit(x, y);
        if (!moved && n != null && n == hit(pressedX, pressedY)) {
            click();
            if (ready(SinCrownClient.player().data().paths().get(path()), n)) SinCrownClient.unlock(path(), n.id());
        }
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (pointed != null && pointed.slot() > 0 && pointed.slot() < 4 && data().hasSkill(path(), pointed.id())) {
            for (int i = 0; i < 3; i++) if (SinCrownClient.SLOTS.get(i).matches(key, scan)) {
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(new EquipSkillC2SPayload(i+1, path(), pointed.id()));
                click();
                return true;
            }
        }
        if (SinCrownClient.VAULT.matches(key, scan) && SinCrownClient.canOpenVault()) {
            SinCrownClient.openVault();
            return true;
        }
        if (!SinCrownClient.TREE.matches(key, scan)) return super.keyPressed(key, scan, mods);
        onClose();
        return true;
    }
}
