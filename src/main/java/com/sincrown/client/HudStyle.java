package com.sincrown.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.sincrown.config.SinCrownConfig;
import net.minecraft.client.gui.GuiGraphics;

/** Shared scale, opacity and pulse state for SinCrown HUD layers. */
final class HudStyle {
    private static float scale = 1f, opacity = 1f;
    private static boolean pulseAnimations = true;
    private static int skillTop;
    static boolean packed() { return SinCrownConfig.PACK_HUD.get(); }

    // Xaero's automatic size follows the screen height; allow for the two effect
    // rows, toast lane, map frame and the coordinates printed under the map.
    static int mapBottom(int height) { return 82 + (int)Math.ceil(height * .33); }

    static void skills(GuiGraphics g) {
        pushScaleAround(g, 0, 0);
        g.pose().translate(0, skillTop, 0);
    }

    static void begin(GuiGraphics g) {
        // Keep a lane between the tracker and the crosshair for a banner and appraisal.
        float fit = Math.min(g.guiWidth() / 360f, g.guiHeight() / 240f);
        skillTop = 0;
        if (packed()) {
            var data = SinCrownClient.player().data();
            skillTop = LiveHud.tracking(net.minecraft.client.Minecraft.getInstance()) ? 42 : 0;
            // Reserve the main meter, then only the extra rows actually in use.
            int height = skillTop + 164 + SlothHud.extraHeight(data) + LustHud.extraHeight(data);
            fit = Math.min(g.guiWidth() / 458f, (g.guiHeight() - 60f) / height);
            if (LiveHud.bossBottom > 0) fit = Math.min(fit, (g.guiWidth()/2f - 94) / 128);
        }
        scale = Math.min(SinCrownConfig.HUD_SCALE.get().floatValue(), Math.max(.5f, fit));
        opacity = SinCrownConfig.HUD_OPACITY.get().floatValue();
        pulseAnimations = SinCrownConfig.HUD_PULSE_ANIMATIONS.get();
        g.flush();
        RenderSystem.setShaderColor(1f, 1f, 1f, opacity);
    }

    static void end(GuiGraphics g) {
        g.flush();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        scale = 1f;
        opacity = 1f;
        pulseAnimations = true;
    }

    static float scale() { return scale; }

    /** Tints a HUD art layer without discarding the configured opacity. */
    static void tint(GuiGraphics g, float red, float green, float blue, float alpha) {
        g.setColor(red, green, blue, alpha * opacity);
    }

    static void resetTint(GuiGraphics g) {
        g.setColor(1f, 1f, 1f, opacity);
    }

    static float pulse(double now, float base, float amplitude, double speed) {
        return pulseAnimations ? base + amplitude * (float)Math.sin(now * speed) : base + amplitude * .5f;
    }

    static void pushScaleAround(GuiGraphics g, float anchorX, float anchorY) {
        g.pose().pushPose();
        g.pose().translate(anchorX, anchorY, 0);
        g.pose().scale(scale, scale, 1);
        g.pose().translate(-anchorX, -anchorY, 0);
    }

    static void popScale(GuiGraphics g) {
        g.pose().popPose();
    }

    private HudStyle() {}
}
