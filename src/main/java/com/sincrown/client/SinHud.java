package com.sincrown.client;

import static com.sincrown.client.GothicGui.*;

import com.sincrown.config.SinCrownConfig;
import com.sincrown.data.PathProgress;
import com.sincrown.network.EnvyHudPayload;
import com.sincrown.network.SyncSinDataS2CPayload;
import com.sincrown.network.SyncSinWorldS2CPayload;
import com.sincrown.sin.SinType;
import com.sincrown.skill.SkillNode;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;

final class SinHud {
    static void bar(GuiGraphics g, int x, int y, PathProgress p, boolean overload) {
        draw(g, "karma_frame", x, y, 120, 14);
        int filled = Math.min(p.karma(), 1100) * 98 / 1100;
        if (filled > 0) g.blit(art("karma_liquid"), x + 11, y + 5, 0, 0, filled, 4, 98, 4);
        if (overload) {
            HudStyle.tint(g, 1f, 1f, 1f, HudStyle.pulse(Minecraft.getInstance().level.getGameTime(), .68f, .3f, .4));
            draw(g, "overload", x, y, 120, 14);
            HudStyle.resetTint(g);
        }
    }

    static void render(GuiGraphics g, DeltaTracker delta) {
        var mc = Minecraft.getInstance();
        var snapshot = SinCrownClient.player();
        var world = SinCrownClient.world();
        if (mc.options.hideGui || mc.player == null || mc.level == null || mc.player.isSpectator()
                || mc.screen != null || snapshot == null || world == null) return;
        CombatFx.vignette(g, delta.getGameTimeDeltaPartialTick(false));
        HudStyle.begin(g);
        try {
            renderHud(g, mc, delta, snapshot, world);
        } finally {
            HudStyle.end(g);
        }
    }

    private static void renderHud(GuiGraphics g, Minecraft mc, DeltaTracker delta, SyncSinDataS2CPayload snapshot,
            SyncSinWorldS2CPayload world) {
        LiveHud.render(g, mc, delta);
        long now = mc.level.getGameTime();
        // Whipblade energy is a property of the held stack, even before choosing a path.
        if (SinCrownConfig.HUD_SKILL_BAR.get()) {
            HudStyle.pushScaleAround(g, 0, 0);
            try {
                LustHud.meter(g, mc, snapshot.data(), now);
            } finally {
                HudStyle.popScale(g);
            }
        }
        if (snapshot.data().main().isEmpty()) return;
        var sin = snapshot.data().main().get();
        var p = snapshot.data().paths().get(sin);
        boolean greed = sin == SinType.GREED;
        boolean wrath = sin == SinType.WRATH;
        var state = sin == SinType.ENVY ? SinCrownClient.combat : null;
        boolean overload = state != null && state.danger() > now;
        if (SinCrownConfig.HUD_SKILL_BAR.get()) {
            HudStyle.pushScaleAround(g, 0, 0);
            try {
                drawSlots(g, mc, snapshot, world, state, now, delta);
                SlothHud.drawMeter(g, mc, snapshot.data());
                if (sin == SinType.GLUTTONY) maw(g, mc, p, now, snapshot.data().rank(sin));
                else if (wrath) furnace(g, mc, p, now, snapshot.data().rank(sin));
                else if (greed) gold(g, mc, p, now, snapshot.data().rank(sin));
                else if (sin != SinType.SLOTH && sin != SinType.LUST)
                    envyMeter(g, mc, p, state, overload, now, snapshot.data().rank(sin));
            } finally {
                HudStyle.popScale(g);
            }
            HudStyle.pushScaleAround(g, g.guiWidth()/2f, g.guiHeight()/2f);
            try {
                windows(g, now);
            } finally {
                HudStyle.popScale(g);
            }
        }
        if (!SinCrownConfig.HUD_TARGET_PANEL.get() || mc.options.getCameraType().isMirrored()) return;
        LustHud.reticle(g, mc, now, delta.getGameTimeDeltaPartialTick(false));
        var appraisal = SinCrownClient.greed;
        if (appraisal != null && snapshot.data().hasSkill(SinType.GREED, "treasure_sense"))
            appraise(g, mc, appraisal, sin);
        if (wrath) wrathTarget(g, mc, now);
        else if (state != null) envyTarget(g, mc, p, state, now);
    }

    private static void drawSlots(GuiGraphics g, Minecraft mc, SyncSinDataS2CPayload snapshot,
            SyncSinWorldS2CPayload world, EnvyHudPayload state, long now, DeltaTracker delta) {
        for (int slot = 1; slot <= 4; slot++) {
            var binding = snapshot.data().binding(slot);
            if (binding == null) continue;
            var source = binding.source();
            var n = world.trees().getOrDefault(source, List.of()).stream()
                    .filter(node -> node.id().equals(binding.id())).findFirst().orElse(null);
            if (n == null) continue;
            int x = 10 + 29 * (slot - 1);
            long ticks = snapshot.data().paths().get(source).cooldowns().getOrDefault(n.id(), 0L) - now;
            var mirror = SinCrownClient.combat;
            if (mirror != null && mirror.swap() > now && n.id().equals("envy_phantom")) ticks = 0;
            if (source == SinType.LUST && slot == 4 && LustHud.canClose(now)) ticks = 0;
            boolean echo = state != null && n.id().equals("pilfer_boon") && state.stolenSkillUntil() > now;
            if (echo) ticks = 0;
            if (source == SinType.SLOTH && slot == 4 && SlothHud.radius() > 0) ticks = 0;
            boolean blood = echo && com.sincrown.wrath.WrathEcho.SKILLS.contains(state.stolenSkill());
            if (slot == 4) draw(g, "ultimate", x - 3, 27, 32, 32);
            boolean feast = source == SinType.GLUTTONY || echo && com.sincrown.gluttony.GluttonyEcho.SKILLS.contains(state.stolenSkill());
            boolean lust = source == SinType.LUST || echo && com.sincrown.lust.LustEcho.SKILLS.contains(state.stolenSkill());
            draw(g, source == SinType.SLOTH ? "sloth_learned" : lust ? "lust_learned" : source == SinType.WRATH || blood ? "wrath_learned" : source == SinType.GREED || echo || feast
                    ? "greed_learned" : "learned", x, 30, 26, 26);
            if (feast) g.renderOutline(x + 2, 32, 22, 22, 0xFFE88530);
            if (ticks > 0) HudStyle.tint(g, .37f, .44f, .47f, 1f);
            image(g, echo ? com.sincrown.SinCrown.id("textures/skill/" + state.stolenSkill() + ".png") : n.icon(),
                    x + 6, 36, 14, 14);
            HudStyle.resetTint(g);
            if (ticks > 0) {
                centered(g, mc.font, Component.literal(Long.toString((ticks + 19) / 20)), x + 13, 39, 20, 0xFFFFFF);
            }
            highlight(g, mc, n, source, slot, ticks, now, echo, blood, x, delta.getGameTimeDeltaPartialTick(false));
            draw(g, "keycap", x + 2, 53, 22, 13);
            centered(g, mc.font, SinCrownClient.SLOTS.get(slot - 1).getTranslatedKeyMessage(), x + 13, 56, 17, GOLD);
        }
    }

    private static void envyMeter(GuiGraphics g, Minecraft mc, PathProgress p, EnvyHudPayload state,
            boolean overload, long now, int rank) {
        draw(g, "hud_title", 11, 3, 110, 16);
        bar(g, 6, 15, p, overload);
        centered(g, mc.font, overload ? Component.translatable("hud.sincrown.overload", (state.danger() - now + 19) / 20,
                rank) : Component.translatable("hud.sincrown.karma", p.karma(), rank),
                66, 7, 94, overload ? 0xFF927F : JADE);
        if (state == null) return;
        if (p.unlocked().containsKey("envy_awakening")) {
            draw(g, "heat_frame", 8, 68, 116, 10);
            if (state.heat() > 0) {
                if (overload) HudStyle.tint(g, 1f, .58f, .7f, HudStyle.pulse(now, .78f, .2f, .5));
                g.blit(art("heat"), 16, 71, 0, 0, state.heat(), 4, 100, 4);
                HudStyle.resetTint(g);
            }
        }
        int line = 81;
        var essence = state.essence();
        if (essence.until() > now) {
            line = timer(g, state.ultimate() > now ? "ultimate" : "essence", essence.until() - now, line);
            centered(g, mc.font, Component.translatable("hud.sincrown.essence_attack",
                    amount(essence.attack()), amount(essence.armor())), 66, line, 110, JADE);
            centered(g, mc.font, Component.translatable("hud.sincrown.essence_guard",
                    amount(essence.toughness()), amount(essence.absorption())), 66, line + 11, 110, PALE);
            line += 22;
        }
        if (!state.greedPoints().isEmpty()) {
            centered(g, mc.font, Component.translatable("hud.sincrown.greed_points",
                    state.greedPoints().stream().map(SinHud::amount).toArray()), 66, line, 114, GOLD);
            line += 11;
        }
        if (state.stolenSkillUntil() > now) {
            centered(g, mc.font, Component.translatable("hud.sincrown.stolen_skill",
                    Component.translatable("skill.sincrown." + state.stolenSkill()),
                    (state.stolenSkillUntil() - now + 19) / 20), 66, line, 114, GOLD);
            line += 11;
        }
        line = timer(g, "bounty", state.bounty() - now, line);
        line = timer(g, "swap", state.swap() - now, line);
        timer(g, "edge", state.edge() - now, line);
    }

    private static void envyTarget(GuiGraphics g, Minecraft mc, PathProgress p, EnvyHudPayload state, long now) {
        if (!(mc.level.getEntity(state.target()) instanceof LivingEntity target && target.isAlive()
                && !target.isInvisibleTo(mc.player))) return;
        int difference = strength(target) - strength(mc.player);
        int x = g.guiWidth() / 2, y = g.guiHeight() / 2 + 12;
        HudStyle.pushScaleAround(g, g.guiWidth() / 2f, g.guiHeight() / 2f);
        try {
            if (state.stacks() > 0) centered(g, mc.font, Component.translatable("hud.sincrown.stacks",
                    state.stacks()), x, y - 34, 100, JADE);
            if (LiveHud.bursting() || !p.unlocked().containsKey("peering_eye")) return;
            draw(g, "hud_title", x - 72, y, 144, 16);
            centered(g, mc.font, Component.translatable("hud.sincrown.vitals", (int)Math.ceil(target.getHealth()),
                    (int)target.getMaxHealth(), target.getArmorValue(), (difference > 0 ? "+" : "") + difference),
                    x, y + 4, 126, difference > 0 ? 0xFFB18F : JADE);
            var buffs = Component.empty();
            for (String key : state.effects()) {
                if (!buffs.getSiblings().isEmpty()) buffs.append(" · ");
                buffs.append(Component.translatable(key));
            }
            if (state.masked()) buffs.append(Component.translatable("hud.sincrown.guard", (int)target.getAbsorptionAmount()));
            centered(g, mc.font, buffs, x, y + 18, 160, JADE);
        } finally {
            HudStyle.popScale(g);
        }
    }

    private static void maw(GuiGraphics g, Minecraft mc, PathProgress p, long now, int rank) {
        draw(g, "gluttony_title", 11, 3, 110, 16);
        centered(g, mc.font, Component.translatable("hud.sincrown.karma", p.karma(), rank), 66, 7, 94, 0xFFDE99);
        var s = SinCrownClient.maw;
        if (s == null) return;
        draw(g, "gluttony_plate", 8, 68, 116, 32);
        int fill = Math.clamp(Math.round(98*s.mass()/s.cap()), 0, 98);
        if (fill > 0) g.blit(art("gluttony_flow"), 17, 82, 0, 0, fill, 4, 98, 4);
        centered(g, mc.font, Component.translatable("hud.sincrown.mass", Math.round(s.mass()), s.cap(), s.variety()), 66, 72, 96, 0xFFF0B5);
        centered(g, mc.font, Component.translatable("hud.sincrown.maw_scale", amount(s.target()), amount(s.applied())), 66, 88, 96, 0xFFDE99);
        int line = timer(g, "eclipse", s.eclipse()-now, 102);
        line = timer(g, "feast", s.feast()-now, line);
        if (s.variety() > 0) timer(g, "variety", s.fresh()-now, line);
    }

    static void fireBar(GuiGraphics g, int x, int y, PathProgress p) {
        draw(g, "wrath_karma", x, y, 120, 14);
        int fill = Math.min(1100, p.karma()) * 98 / 1100;
        if (fill > 0) g.blit(art("wrath_flow"), x + 11, y + 5, 0, 0, fill, 4, 98, 4);
    }

    private static void furnace(GuiGraphics g, Minecraft mc, PathProgress p, long now, int rank) {
        draw(g, "wrath_title", 11, 3, 110, 16);
        centered(g, mc.font, Component.translatable("hud.sincrown.karma", p.karma(), rank), 66, 7, 94, 0xFFC7B2);
        fireBar(g, 6, 15, p);
        var s = SinCrownClient.wrath;
        if (s == null) return;
        draw(g, "wrath_plate", 8, 68, 116, 32);
        if (s.boiling() > now || s.incarnate() > now) HudStyle.tint(g, 1f, .84f, .8f, HudStyle.pulse(now, .8f, .2f, .5));
        draw(g, "wrath_heart", 10, 70, 28, 28);
        HudStyle.resetTint(g);
        centered(g, mc.font, Component.translatable("hud.sincrown.furnace", s.attack(), s.guard()), 79, 74, 79, 0xFFF2CC);
        centered(g, mc.font, Component.translatable("hud.sincrown.blood_shield", amount(s.shield()), s.fury()),
                79, 85, 79, 0xFFC7B2);
        int line = timer(g, "incarnate", s.incarnate() - now, 102);
        line = timer(g, "boiling", s.boiling() - now, line);
        line = timer(g, "counter", s.counter() - now, line);
        line = timer(g, "surge", s.surge() - now, line);
        timer(g, "undying", s.undying() - now, line);
    }

    private static void wrathTarget(GuiGraphics g, Minecraft mc, long now) {
        var s = SinCrownClient.wrath;
        if (s == null || s.embers() <= 0 || !(mc.level.getEntity(s.target()) instanceof LivingEntity e
                && e.isAlive() && !e.isInvisibleTo(mc.player))) return;
        HudStyle.pushScaleAround(g, g.guiWidth() / 2f, g.guiHeight() / 2f);
        try {
            centered(g, mc.font, Component.translatable("hud.sincrown.embers", s.embers(), s.braced() ? 5 : 3),
                    g.guiWidth() / 2, g.guiHeight() / 2 - 22, 105, 0xFFC7B2);
        } finally {
            HudStyle.popScale(g);
        }
    }

    private static void gold(GuiGraphics g, Minecraft mc, PathProgress p, long now, int rank) {
        draw(g, "greed_title", 11, 3, 110, 16);
        centered(g, mc.font, Component.translatable("hud.sincrown.karma", p.karma(), rank), 66, 7, 94, 0xFFF6B0);
        draw(g, "greed_karma", 6, 15, 120, 14);
        int fill = Math.min(1100, p.karma()) * 98 / 1100;
        if (fill > 0) g.blit(art("greed_fever"), 17, 20, 0, 0, fill, 4, 100, 4);
        var s = SinCrownClient.greed;
        if (s == null) return;
        if (!SinCrownClient.canOpenVault()) {
            if (p.hasGift("golden_sovereignty")) timer(g, "crown", s.crown() - now, 70);
            return;
        }
        draw(g, "greed_fever_frame", 8, 68, 116, 10);
        if (s.rush() > now) HudStyle.tint(g, 1f, .46f, .4f, HudStyle.pulse(now, .78f, .2f, .5));
        if (s.fever() > 0) g.blit(art("greed_fever"), 16, 71, 0, 0, s.fever(), 4, 100, 4);
        HudStyle.resetTint(g);
        centered(g, mc.font, Component.translatable("hud.sincrown.wealth", s.total(), s.fever()), 66, 81, 112, GOLD);
        int line = 92;
        if (s.budget() != s.used()) {
            centered(g, mc.font, Component.translatable(s.budget() > s.used() ? "hud.sincrown.spend" : "hud.sincrown.limited",
                    Math.abs(s.budget() - s.used()), SinCrownClient.VAULT.getTranslatedKeyMessage()), 66, line, 112,
                    s.budget() > s.used() ? 0xFFF6B0 : 0xFF9580);
            line += 11;
        }
        line = timer(g, "rush", s.rush() - now, line);
        line = timer(g, "crown", s.crown() - now, line);
        line = timer(g, "vault_target", s.bounty() - now, line);
        if (s.shieldUntil() > now && s.shield() > 0)
            centered(g, mc.font, Component.translatable("hud.sincrown.gold_shield", amount(s.shield())),
                    66, line, 110, GOLD);
    }

    private static void appraise(GuiGraphics g, Minecraft mc, com.sincrown.network.GreedHudPayload s, SinType main) {
        if (!(mc.level.getEntity(s.target()) instanceof LivingEntity target && target.isAlive()
                && !target.isInvisibleTo(mc.player))) return;
        HudStyle.pushScaleAround(g, g.guiWidth() / 2f, g.guiHeight() / 2f);
        try {
            int x = g.guiWidth()/2, y = g.guiHeight()/2 + (LiveHud.bursting() || main == SinType.ENVY ? -43 : 16);
            draw(g, "greed_title", x - 72, y, 144, 16);
            centered(g, mc.font, Component.translatable("hud.sincrown.appraisal", "★".repeat(s.rating()),
                    (int)Math.ceil(target.getHealth()), (int)target.getMaxHealth(), target.getArmorValue()),
                    x, y + 4, 127, GOLD);
        } finally {
            HudStyle.popScale(g);
        }
    }

    private static final long[] readyAt = new long[4], pulseUntil = new long[4];
    private static final String[] equipped = new String[4];
    static void clear() {
        java.util.Arrays.fill(readyAt, 0);
        java.util.Arrays.fill(pulseUntil, 0);
        java.util.Arrays.fill(equipped, null);
    }

    private static void highlight(GuiGraphics g, Minecraft mc, SkillNode n, SinType source, int slot, long ticks,
                                  long now, boolean echo, boolean blood, int x, float partial) {
        int i = slot - 1;
        if (n.id().equals(equipped[i]) && readyAt[i] > 0 && ticks <= 0 && now - readyAt[i] < 9) {
            pulseUntil[i] = now + 9;
            mc.player.playSound(net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME, .18f, 1.6f);
        }
        equipped[i] = n.id();
        readyAt[i] = ticks > 0 ? now + ticks : 0;
        var mirror = SinCrownClient.combat;
        var wrath = SinCrownClient.wrath;
        var gold = SinCrownClient.greed;
        boolean special = echo || switch (n.id()) {
            case "chain_shatter" -> mirror != null && mirror.stacks() > 0;
            case "envy_phantom" -> mirror != null && mirror.swap() > now;
            case "blood_cleave" -> wrath != null && wrath.embers() > 0;
            case "plunder_hand" -> gold != null && gold.bounty() > now;
            case "crimson_theater" -> LustHud.canClose(now);
            default -> source == SinType.SLOTH && SlothHud.highlight(slot)
                    || source == SinType.GREED && gold != null && gold.rush() > now
                    || source == SinType.ENVY && mirror != null && mirror.danger() > now;
        };
        if (ticks <= 0 && (special || now < pulseUntil[i])) {
            float glow = now < pulseUntil[i] ? (pulseUntil[i]-now-partial)/9f : HudStyle.pulse(now+partial, .58f, .28f, .3);
            HudStyle.tint(g, 1, 1, 1, glow);
            draw(g, source == SinType.SLOTH ? "sloth_focus" : "focus", x-3, 27, 32, 32);
            HudStyle.resetTint(g);
        }
        int costSlot = blood ? com.sincrown.wrath.WrathEcho.SKILLS.indexOf(mirror.stolenSkill()) : n.slot()-1;
        if ((source == SinType.WRATH || blood) && LiveHud.value(com.sincrown.network.PlayerStatsHudPayload.Field.HEALTH)
                <= 1 + LiveHud.value(com.sincrown.network.PlayerStatsHudPayload.Field.COSTS[costSlot]) * (blood ? .5f : 1)) {
            g.renderOutline(x+3, 33, 20, 20, 0xFFE73742);
            for (int j = 0; j < 15; j++) g.fill(x+5+j, 49-j, x+7+j, 52-j, 0xED8C0617);
        }
    }

    private static void windows(GuiGraphics g, long now) {
        int x = g.guiWidth()/2 - 23, y = g.guiHeight()/2 + 5;
        var e = SinCrownClient.combat;
        var w = SinCrownClient.wrath;
        var v = SinCrownClient.greed;
        if (w != null && w.embers() > 0) y = window(g, x, y, w.emberUntil()-now, 160, 0xFF6045);
        if (e != null) y = window(g, x, y, e.essence().until()-now, e.ultimate()>now ? 240 : 200, JADE);
        if (v != null && v.shield() > 0) y = window(g, x, y, v.shieldUntil()-now, 120, GOLD);
        long end = Math.max(e == null ? 0 : e.ultimate(), Math.max(w == null ? 0 : w.incarnate(), v == null ? 0 : v.crown()));
        window(g, x, y, end-now, 240, 0xCE90FF);
    }

    private static int window(GuiGraphics g, int x, int y, long ticks, int duration, int rgb) {
        if (ticks <= 0) return y;
        g.fill(x, y, x+46, y+1, 0xBB151623);
        g.fill(x, y, x+Math.clamp(46*ticks/duration, 1, 46), y+1, 0xEE000000 | rgb);
        return y+2;
    }

    private static String amount(double value) {
        int tenths = (int)Math.round(value * 10);
        return tenths % 10 == 0 ? Integer.toString(tenths / 10) : Double.toString(tenths / 10.0);
    }

    private static int timer(GuiGraphics g, String label, long ticks, int line) {
        if (ticks <= 0) return line;
        centered(g, Minecraft.getInstance().font, Component.translatable("hud.sincrown." + label, (ticks + 19) / 20),
                66, line, 110, GOLD);
        return line + 11;
    }

    private static int strength(LivingEntity entity) {
        return Math.round(entity.getMaxHealth()) + 2 * entity.getArmorValue();
    }
}
