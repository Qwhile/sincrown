package com.sincrown.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.sincrown.SinCrown;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.SinType;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;

final class GothicGui {
    static final int GOLD = 0xF0CC83, JADE = 0x6CF4C5, PALE = 0xD2E0E2, MUTED = 0x9AAFB7;
    private static final Map<String, ResourceLocation> ART = new HashMap<>();

    static ResourceLocation art(String name) {
        return ART.computeIfAbsent(name, k -> SinCrown.id("textures/gui/" + k + ".png"));
    }

    static void image(GuiGraphics g, ResourceLocation texture, int x, int y, int w, int h) {
        RenderSystem.enableBlend();
        g.blit(texture, x, y, 0f, 0f, w, h, w, h);
    }

    static void draw(GuiGraphics g, String texture, int x, int y, int w, int h) {
        image(g, art(texture), x, y, w, h);
    }

    static String themed(SinType path, String texture) {
        return path == SinType.ENVY ? texture : path.getSerializedName() + "_" + texture;
    }

    static void seal(GuiGraphics g, SinType path, int x, int y, int size) {
        draw(g, "seal/" + path.getSerializedName(), x - size / 2, y - size / 2, size, size);
    }

    static void centered(GuiGraphics g, Font font, Component text, int cx, int y, int maxWidth, int color) {
        float scale = Math.min(1f, maxWidth / (float)Math.max(1, font.width(text)));
        g.pose().pushPose();
        g.pose().translate(cx, y, 0);
        g.pose().scale(scale, scale, 1);
        g.drawCenteredString(font, text, 0, 0, color);
        g.pose().popPose();
    }

    static void click() {
        var audio = Minecraft.getInstance().getSoundManager();
        audio.play(SimpleSoundInstance.forUI(ModSounds.CLICK.get(), 1, .42f));
        audio.play(SimpleSoundInstance.forUI(SoundEvents.DEEPSLATE_HIT, .8f, .13f));
    }
}
