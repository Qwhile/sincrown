package com.sincrown.client;

import com.sincrown.network.SlothBowHudPayload;
import com.sincrown.sloth.SlothArrow;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.joml.Vector3f;

/** Client-only trail particles and the read-only draw/cooldown HUD. */
final class SlothBowFx {
    private static SlothBowHudPayload state;
    private static long receivedAt;
    private static final DustParticleOptions POWDER = new DustParticleOptions(new Vector3f(.96f, .97f, .94f), .85f);

    private SlothBowFx() {}

    static void receive(SlothBowHudPayload msg) {
        state = msg;
        receivedAt = CombatFx.clock;
    }

    static void clear() { state = null; }

    static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        for (var arrow : mc.level.getEntitiesOfClass(SlothArrow.class, mc.player.getBoundingBox().inflate(110))) {
            Vec3 p = arrow.position(), v = arrow.getDeltaMovement();
            double x = p.x - v.x * 1.6 + (mc.level.random.nextDouble() - .5) * .12;
            double y = p.y - v.y * 1.6 + (mc.level.random.nextDouble() - .5) * .12;
            double z = p.z - v.z * 1.6 + (mc.level.random.nextDouble() - .5) * .12;
            mc.level.addParticle(POWDER, x, y, z, 0, .012, 0);
            if (arrow.tickCount % 2 == 0)
                mc.level.addParticle(ParticleTypes.SNOWFLAKE, x, y, z, 0, .006, 0);
        }
    }

    static void render(GuiGraphics g, DeltaTracker delta) {
        var mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || mc.screen != null || state == null) return;
        long elapsed = Math.max(0, CombatFx.clock - receivedAt);
        int cooldown = (int)Math.max(0, state.cooldownTicks() - elapsed);
        int draw = state.drawTicks();
        if (draw <= 0 && cooldown <= 0) return;
        int cx = g.guiWidth() / 2, y = g.guiHeight() / 2 + 30;
        if (draw > 0) {
            int arrows = state.arrows();
            int barX = cx - 60, barY = y + 8;
            g.fill(barX - 1, barY - 1, barX + 121, barY + 5, 0xA0141B24);
            int filled = Math.clamp(Math.round(120f * draw / 100f), 0, 120);
            if (filled > 0) g.fill(barX, barY, barX + filled, barY + 4, 0xFFE7F5FF);
            for (int i = 0; i < 6; i++) {
                int px = cx - 35 + i * 12;
                g.fill(px, y, px + 7, y + 5, i < arrows ? 0xFFF0FAFF : 0x66394A60);
            }
            g.drawCenteredString(mc.font, Component.translatable("hud.sincrown.sloth_bow_draw",
                    String.format("%.1f", draw / 20f), arrows), cx, y + 16, 0xFFF0FAFF);
            int locks = (state.targetA() >= 0 ? 1 : 0) + (state.targetB() >= 0 ? 1 : 0) + (state.targetC() >= 0 ? 1 : 0);
            if (locks > 0) g.drawCenteredString(mc.font, Component.translatable("hud.sincrown.sloth_bow_lock", locks),
                    cx, y + 27, 0xFFC8A0FF);
        } else {
            g.drawCenteredString(mc.font, Component.translatable("hud.sincrown.sloth_bow_cooldown",
                    String.format("%.1f", cooldown / 20f)), cx, y, 0xFF8EE0FF);
        }
    }
}
