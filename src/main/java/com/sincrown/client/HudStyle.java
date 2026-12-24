package com.sincrown.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.sincrown.config.SinCrownConfig;
import net.minecraft.client.gui.GuiGraphics;

/** Shared scale, opacity and pulse state for SinCrown HUD layers. */
final class HudStyle {
    private static float scale = 1f, opacity = 1f;
    private static boolean pulseAnimations = true;

    static void begin(GuiGraphics g) {
        // Keep a lane between the tracker and the crosshair for a banner and appraisal.
        float fit = Math.min(g.guiWidth() / 360f, g.guiHeight() / 240f);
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
