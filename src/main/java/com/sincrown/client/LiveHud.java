package com.sincrown.client;

import com.sincrown.config.SinCrownConfig;
import com.sincrown.network.GuidancePayload;
import com.sincrown.network.PlayerStatsHudPayload;
import com.sincrown.network.PlayerStatsHudPayload.Field;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.SinType;
import net.minecraft.client.DeltaTracker;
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
    static float value(Field f) { return stats.getOrDefault(f, 0f); }
    private static Component text(String id, Object... args) { return Component.translatable("live.sincrown." + id, args); }
    private static Component label(Field f) { return text(f.name().toLowerCase(Locale.ROOT)); }
    static String num(float n) { return java.math.BigDecimal.valueOf(Math.round(n * 100), 2).stripTrailingZeros().toPlainString(); }
    private static String format(Field f, float n) {
        return num(n) + (f == GUARD || f == MOVE || f == DAMAGE ? "%" : "");
    }
    private static String signed(Field f, float n) { return (n > 0 ? "+" : "") + format(f, n); }

    static void clear() {
        stats.clear();
        changes.clear();
        toast = reminder = null;
        skill = null;
        chimeAt = 0;
        guide = null;
        CombatFx.clear();
        ProcOverlay.clear();
        SinHud.clear();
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
        chimeAt = now() + 60;
        var sound = Minecraft.getInstance().getSoundManager();
        sound.play(SimpleSoundInstance.forUI((milestone ? ModSounds.MILESTONE : ModSounds.STAT_RISE).get(), 1, .46f));
        sound.play(SimpleSoundInstance.forUI(SoundEvents.AMETHYST_BLOCK_CHIME, milestone ? .95f : 1.45f, .25f));
    }

    static Component effect(String effect) {
        return switch (effect) {
            case "inferno" -> Component.translatable("combo.sincrown.vortex");
            case "shatter", "slash", "trinity" -> Component.translatable("combo.sincrown." + effect);
            case "dual", "pair", "overload", "rush", "strip", "steal", "shell", "landing", "heal", "pierce", "damage_hit" -> text(effect);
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
        boolean recent = skill != null && now() - castAt <= 6;
        boolean activated = STATES.stream().anyMatch(f -> value(f) == 0 && msg.get(f) > 0);
        boolean surge = false, changed = false;
        for (var f : ROWS) {
            if (!msg.values().containsKey(f)) continue;
            float diff = msg.get(f) - value(f);
            if (Math.abs(diff) < .005f) continue;
            changes.put(f, new Change(diff, now()));
            if (f != MOVE && f != SPEED && f != WEALTH)
                surge |= diff >= 1 || diff >= .1f && value(f) > 0 && diff >= value(f) * .08f;
            changed |= f != MOVE || value(COMBAT) > 0;
        }
        stats.putAll(msg.values());
        if (activated || recent && surge) chime(false);
        if (!changed) return;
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
        SkillDetails.item(event);
    }

    static boolean bursting() {
        return toast != null && now()-toastAt < 40 && SinCrownConfig.HUD_BANNERS.get()
                && SinCrownConfig.STAT_PANEL_MODE.get() != SinCrownConfig.StatPanelMode.OFF;
    }

    static int bossBottom;
    static boolean tracking(Minecraft mc) {
        return guide != null && SinCrownConfig.GUIDANCE_TRACKER.get() && bossBottom == 0
                && !SanctumFx.inBelfryFight(mc) && !GardenBossFx.inTheaterFight(mc) && !LuciferFx.inCourtFight(mc);
    }

    static void render(GuiGraphics g, Minecraft mc, DeltaTracker delta) {
        int w = g.guiWidth(), h = g.guiHeight();
        ProcOverlay.draw(g, mc, delta.getGameTimeDeltaPartialTick(false));
        boolean bossBars = bossBottom > 0 || SanctumFx.inBelfryFight(mc) || GardenBossFx.inTheaterFight(mc) || LuciferFx.inCourtFight(mc);
        boolean track = tracking(mc);
        if (track) {
            HudStyle.pushScaleAround(g, 0, 0);
            try {
                int x = HudStyle.packed() ? 6 : 134;
                int guideWidth = HudStyle.packed() ? Math.min(218, (int)(w * .32f / HudStyle.scale()) - 8)
                        : Math.max(48, Math.min(222, (int)(w / HudStyle.scale()) - 142));
                draw(g, "guidance", x, 4, guideWidth, 36);
                var main = SinCrownClient.player().data().main().orElse(null);
                var head = Component.literal(guide.step() + "/8  ").append(text("stage" + guide.step())).append("  [")
                        .append(SinCrownClient.GUIDE.getTranslatedKeyMessage()).append("]");
                var task = text("task" + guide.step(), SinCrownClient.TREE.getTranslatedKeyMessage(), guide.count());
                if (main == SinType.SLOTH && guide.step() == 5) task = text("task5_sloth");
                if (main == SinType.LUST && guide.step() == 5) task = text("task5_lust");
                if (guide.realm().equals("sloth") && guide.step() == 7) task = text("task7_sloth");
                if (guide.realm().equals("pride") && guide.step() == 6) task = text("task6_pride", guide.count());
                if (guide.realm().equals("pride") && guide.step() == 7) task = text("task7_pride");
                if (guide.realm().equals("lust") && guide.step() == 6) task = text("task6_lust", guide.count());
                if (guide.realm().equals("lust") && guide.step() == 7) task = text("task7_lust");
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
            int top = bossBars ? Math.max(48, bossBottom) : HudStyle.packed() ? 54 : track ? (int)Math.ceil(41 * HudStyle.scale()) + 4 : 8;
            boolean compact = h/2 + 25 + 17 * HudStyle.scale() > h - ProcOverlay.reservedHeight(w);
            if (!bossBars && reminder != null && now()-reminderAt < 90 && !(compact && bursting()))
                banner(g, mc, reminder, w, top);
            if (bursting() && !(bossBars && compact))
                banner(g, mc, toast, w, compact ? Math.max(top, h/2 - (int)(64 * HudStyle.scale())) : h/2+25);
        }
    }

    private static void banner(GuiGraphics g, Minecraft mc, Component line, int w, int y) {
        float scale = HudStyle.scale();
        int available = Math.max(40, (int)(w / scale) - 260);
        int size = Math.min(available, mc.font.width(line) + 26);
        g.pose().pushPose();
        g.pose().translate(w / 2f, y, 0);
        g.pose().scale(scale, scale, 1);
        draw(g, "hud_title", -size / 2, 0, size, 17);
        centered(g, mc.font, line, 0, 5, Math.max(1, size - 19), PALE);
        g.pose().popPose();
    }

    private static void panel(GuiGraphics g, Minecraft mc, int w, int h) {
        int bottom = h - ProcOverlay.reservedHeight(w);
        int top = Math.round(41 * HudStyle.scale()) + 4;
        if (HudStyle.packed()) {
            top = HudStyle.mapBottom(h);
            if (mc.level.getScoreboard().getDisplayObjective(net.minecraft.world.scores.DisplaySlot.SIDEBAR) != null) return;
        }
        float scale = Math.min(HudStyle.scale(), Math.min((bottom-top)/140f, (w/2f-8-76*HudStyle.scale())/144f));
        if (HudStyle.packed() && scale < .55f) {
            // At large GUI scales retain a readable rotating readout instead of
            // shrinking nine rows into the coordinates or the vanilla hotbar.
            if (bottom - top < 17) return;
            var f = ROWS.get((int)((now()/40) % ROWS.size()));
            var line = label(f).copy().append("  " + format(f, value(f)));
            int width = Math.min(132, w/2 - 64);
            draw(g, "hud_title", w - width - 5, top, width, 17);
            centered(g, mc.font, line, w - width/2 - 5, top+4, width-16, GothicGui.GOLD);
            return;
        }
        if (scale <= 0) return;
        int y = Math.max(top, Math.min(Math.max(h/4, 108), bottom-(int)(140*scale)));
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
