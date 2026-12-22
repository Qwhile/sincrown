package com.sincrown.client;

import com.sincrown.config.SinCrownConfig;
import com.sincrown.data.PathProgress;
import com.sincrown.network.GuidancePayload;
import com.sincrown.network.PlayerStatsHudPayload;
import com.sincrown.network.PlayerStatsHudPayload.Field;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.SinType;
import com.sincrown.skill.SkillNode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import java.util.*;
import static com.sincrown.client.GothicGui.*;
import static com.sincrown.network.PlayerStatsHudPayload.Field.*;

final class LiveHud {
    private static final List<Field> ROWS = List.of(ATTACK, SPEED, ARMOR, TOUGHNESS, GUARD, SHIELD, MOVE, DAMAGE, WEALTH);
    private static final List<Field> STATES = List.of(TRINITY, DUAL, PAIR, TEMPER, ANVIL, INCARNATE,
            MIMICRY, CROWN, VORTEX, OVERLOAD, RUSH, ESSENCE);
    private static final EnumMap<Field, Float> stats = new EnumMap<>(Field.class);
    private static final EnumMap<Field, Change> changes = new EnumMap<>(Field.class);
    private record Change(float amount, long at) {}
    private static GuidancePayload guide;
    private static long toastAt, castAt, reminderAt, chimeAt;
    private static String skill;
    private static Component toast, reminder;

    private static long now() { return CombatFx.clock; }
    private static float value(Field f) { return stats.getOrDefault(f, 0f); }
    private static Component text(String id, Object... args) { return Component.translatable("live.sincrown." + id, args); }
    private static Component label(Field f) { return text(f.name().toLowerCase(Locale.ROOT)); }
    static String num(float n) { return java.math.BigDecimal.valueOf(Math.round(n * 100), 2).stripTrailingZeros().toPlainString(); }
    private static String format(Field f, float n) {
        return (f == WEALTH ? "×" : "") + num(n) + (f == GUARD || f == MOVE || f == DAMAGE ? "%" : "");
    }
    private static String signed(Field f, float n) { return (n > 0 ? "+" : "") + format(f, n); }

    static void clear() {
        stats.clear();
        changes.clear();
        toast = reminder = null;
        skill = null;
        guide = null;
        CombatFx.clear();
    }

    static void guide(GuidancePayload next) {
        boolean milestone = next.reminders() != 0 || guide != null && guide.step() < next.step();
        guide = next;
        if (milestone) chime(true);
        if (next.reminders() != 0) {
            var message = Component.empty();
            if ((next.reminders() & 1) != 0) message.append(text("karma_hint", SinCrownClient.TREE.getTranslatedKeyMessage()));
            if ((next.reminders() & 2) != 0) message.append("  ").append(text("mark_hint"));
            reminder = message;
            reminderAt = now();
        }
    }

    private static void chime(boolean milestone) {
        if (!milestone && now() < chimeAt) return;
        chimeAt = now() + 12;
        var sound = Minecraft.getInstance().getSoundManager();
        sound.play(SimpleSoundInstance.forUI((milestone ? ModSounds.MILESTONE : ModSounds.STAT_RISE).get(), 1, .46f));
        sound.play(SimpleSoundInstance.forUI(SoundEvents.AMETHYST_BLOCK_CHIME, milestone ? .95f : 1.45f, .25f));
    }

    static Component effect(String effect) {
        return switch (effect) {
            case "inferno" -> Component.translatable("combo.sincrown.vortex");
            case "shatter", "slash", "trinity" -> Component.translatable("combo.sincrown." + effect);
            case "dual", "pair", "overload", "rush", "strip", "steal", "shell", "landing" -> text(effect);
            default -> Component.translatable("skill.sincrown." + effect);
        };
    }

    static void cast(String id) {
        if ("trinity".equals(skill) && now() - castAt < 40 && !id.equals("trinity")) return;
        skill = id;
        castAt = toastAt = now();
        toast = effect(id);
        if (id.equals("trinity")) toast = toast.copy().append(" · ").append(text("eclipse"));
    }

    static void update(PlayerStatsHudPayload msg) {
        if (msg.reset()) {
            clear();
            stats.putAll(msg.values());
            return;
        }
        boolean up = false, changed = false;
        for (var f : ROWS) {
            if (!msg.values().containsKey(f)) continue;
            float diff = msg.get(f) - value(f);
            if (Math.abs(diff) < .005f) continue;
            changes.put(f, new Change(diff, now()));
            up |= diff > 0;
            changed |= f != MOVE || value(COMBAT) > 0;
        }
        stats.putAll(msg.values());
        if (!changed) return;
        boolean recent = skill != null && now() - castAt <= 6;
        if (up && (recent || value(COMBAT) > 0)) chime(false);
        if ("trinity".equals(skill) && now() - castAt < 40) return;
        var line = (recent ? effect(skill) : text("stats")).copy();
        int shown = 0;
        for (var f : List.of(ATTACK, ARMOR, SHIELD, GUARD, DAMAGE, WEALTH, SPEED, MOVE, TOUGHNESS)) {
            var c = changes.get(f);
            if (c == null || c.at < (recent ? castAt : now())) continue;
            line.append(" · ").append(label(f)).append(" " + signed(f, c.amount));
            if (++shown == 3) break;
        }
        toast = line;
        toastAt = now();
    }

    static void equipment(net.neoforged.neoforge.event.entity.player.ItemTooltipEvent event) {
        if (event.getEntity() == null || !event.getEntity().level().isClientSide || stats.isEmpty()) return;
        var item = event.getItemStack();
        Component line;
        if (item.is(com.sincrown.registry.EnvyItems.BLADE.get()) || item.is(com.sincrown.registry.EnvyItems.MASK.get()))
            line = text("limit", num(value(CAP)));
        else if (item.is(com.sincrown.registry.GreedItems.REAPER.get()) || item.is(com.sincrown.registry.GreedItems.MONOCLE.get()))
            line = text("funding", num(value(FREE)), num(value(BUDGET)));
        else if (item.is(com.sincrown.registry.WrathItems.AXE.get()) || item.is(com.sincrown.registry.WrathItems.VAMBRACE.get()))
            line = text("furnace", num(value(FURNACE)), num(value(GUARD)));
        else return;
        event.getToolTip().add(line.copy().withStyle(net.minecraft.ChatFormatting.GREEN));
    }

    static boolean bursting() {
        return toast != null && now()-toastAt < 40 && SinCrownConfig.HUD_BANNERS.get()
                && SinCrownConfig.STAT_PANEL_MODE.get() != SinCrownConfig.StatPanelMode.OFF;
    }

    static Component tooltip(SinType path, SkillNode node, PathProgress build) {
        if (stats.isEmpty()) return null;
        var data = SinCrownClient.player().data();
        boolean cross = data.skillMode(path, node.id()) == com.sincrown.data.SinData.SkillMode.CROSS;
        if (cross && (path != SinType.WRATH || node.slot() == 0))
            return Component.translatable("track.sincrown." + path.getSerializedName());
        return switch (path) {
            case ENVY -> text("limit", num(value(node.slot() == 4 ? ULT_CAP : CAP)));
            case GREED -> text("funding", num(value(FREE)), num(value(BUDGET)));
            case WRATH -> {
                if (node.slot() == 0) yield text("furnace", num(value(FURNACE)), num(value(GUARD)));
                float cost = value(Field.COSTS[node.slot()-1]);
                boolean ready = value(HEALTH) >= cost + 1 && (cross ? build.cooldowns().getOrDefault(node.id(), 0L)
                        <= Minecraft.getInstance().level.getGameTime() : build.canCast(node, node.slot(), Minecraft.getInstance().level.getGameTime()));
                yield text("price", num(cost), num(value(HEALTH)), text(ready ? "ready" : "blocked"));
            }
            default -> null;
        };
    }
    static void render(GuiGraphics g, Minecraft mc) {
        int w = g.guiWidth(), h = g.guiHeight();
        boolean track = guide != null && SinCrownConfig.GUIDANCE_TRACKER.get();
        if (track) {
            HudStyle.pushScaleAround(g, 0, 0);
            try {
                int x = 134;
                int guideWidth = Math.max(48, Math.min(222, (int)(w / HudStyle.scale()) - 142));
                draw(g, "guidance", x, 4, guideWidth, 36);
                var main = SinCrownClient.player().data().main().orElse(null);
                var head = Component.literal(guide.step() + "/8  ").append(text("stage" + guide.step())).append("  [")
                        .append(SinCrownClient.GUIDE.getTranslatedKeyMessage()).append("]");
                var task = text("task" + guide.step(), SinCrownClient.TREE.getTranslatedKeyMessage(), guide.count());
                if (guide.step() == 3) {
                    task = guide.nextKarma() == 0 ? text("task3", SinCrownClient.TREE.getTranslatedKeyMessage())
                            : text("earn_" + (main == null ? "envy" : main.getSerializedName()), guide.nextKarma(),
                                    SinCrownClient.TREE.getTranslatedKeyMessage());
                    if (main == SinType.GREED) task = task.copy().append(text("vault", SinCrownClient.VAULT.getTranslatedKeyMessage()));
                }
                if (!guide.realm().isEmpty() && guide.step() < 8) head.append(" · ").append(text("seal_" + guide.realm()));
                centered(g, mc.font, head, x + guideWidth / 2, 11, guideWidth - 18, GothicGui.GOLD);
                centered(g, mc.font, task, x + guideWidth / 2, 23, guideWidth - 18, PALE);
            } finally {
                HudStyle.popScale(g);
            }
        }
        var mode = SinCrownConfig.STAT_PANEL_MODE.get();
        if (!stats.isEmpty() && (mode == SinCrownConfig.StatPanelMode.ALWAYS || mode == SinCrownConfig.StatPanelMode.COMBAT_ONLY
                && (value(COMBAT) > 0 || STATES.stream().anyMatch(f -> value(f) > 0)))) panel(g, mc, w, h);
        if (SinCrownConfig.HUD_BANNERS.get()) {
            if (reminder != null && now()-reminderAt < 90) banner(g, mc, reminder, w, 45);
            if (bursting()) banner(g, mc, toast, w, Math.min(h/2+25, h-88));
        }
    }

    private static void banner(GuiGraphics g, Minecraft mc, Component line, int w, int y) {
        float scale = HudStyle.scale();
        int available = Math.max(40, (int)((w - 24) / scale));
        int size = Math.min(available, mc.font.width(line) + 26);
        g.pose().pushPose();
        g.pose().translate(w / 2f, y, 0);
        g.pose().scale(scale, scale, 1);
        draw(g, "hud_title", -size / 2, 0, size, 17);
        centered(g, mc.font, line, 0, 5, Math.max(1, size - 19), PALE);
        g.pose().popPose();
    }

    private static void panel(GuiGraphics g, Minecraft mc, int w, int h) {
        float fit = Math.min(1, Math.min((h - 105)/140f, (w/2f-23)/144f));
        float scale = Math.max(.1f, Math.min(fit * HudStyle.scale(),
                Math.min((h - 16) / 140f, (w - 14) / 144f)));
        int y = Math.max(8, Math.min(Math.max(h/4, 108), h - 12 - (int)(140*scale)));
        g.pose().pushPose();
        g.pose().translate(w-7-144*scale, y, 0);
        g.pose().scale(scale, scale, 1);
        draw(g, "live_stats", 0, 0, 144, 140);
        centered(g, mc.font, text("stats").copy().append("  [").append(SinCrownClient.STATS.getTranslatedKeyMessage())
                .append("]"), 72, 7, 117, GothicGui.GOLD);
        int row = 21;
        for (var f : ROWS) {
            var c = changes.get(f);
            boolean lit = c != null && now()-c.at < 50;
            int color = lit ? c.amount > 0 ? 0x70FFD0 : 0xFF9782 : PALE;
            if (lit) {
                double age = now() - c.at;
                int alpha = (int)((48 + 24*Math.cos(age*.42)) * (1-age/50));
                g.fill(6, row-1, 138, row+9, color | alpha << 24);
                draw(g, c.amount > 0 ? "stat_up" : "stat_down", 129, row, 8, 8);
                centered(g, mc.font, Component.literal(signed(f, c.amount)), 111, row, 34, color);
            }
            g.drawString(mc.font, label(f), 10, row, color);
            centered(g, mc.font, Component.literal(format(f, value(f))), 72, row, 40, GothicGui.GOLD);
            row += 11;
        }
        var states = STATES.stream().filter(f -> value(f) > 0).toList();
        var footer = Component.empty();
        if (states.isEmpty()) footer.append(value(CROSS) > 0 ? Component.translatable("track.sincrown.active", (int)value(CROSS)) : text("idle"));
        else for (int i = 0; i < Math.min(2, states.size()); i++) {
            var f = states.get((int)((now()/40*2 + i) % states.size()));
            if (i > 0) footer.append(" · ");
            footer.append(label(f)).append(" " + (int)value(f) + "s");
        }
        centered(g, mc.font, footer, 72, 125, 124, JADE);
        g.pose().popPose();
    }
}
